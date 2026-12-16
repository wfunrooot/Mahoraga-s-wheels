package com.example.mahoragaswheels.boss;

import com.example.mahoragaswheels.MahoragasWheels;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.FlyingMoveControl;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.ai.navigation.FlyingPathNavigation;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** A temporary manifestation. Ownership and the victory gate live in CompanionShadows. */
public final class MahoragaCompanion extends PathfinderMob implements GrappleHold.Holder {
    private static final double NEAR_OWNER = 8.0;
    private static final double THROW_RANGE = 16.0;
    private static final double DEFENSE_RANGE = 14.0;
    private static final float PLAYER_THREAT_DAMAGE = 10.0f;
    private static final float RETALIATION_PRECISION = 0.0001f;
    private static final int PLAYER_THREAT_TICKS = 20 * 10;
    private static final EntityDataAccessor<Integer> PINNED = SynchedEntityData.defineId(MahoragaCompanion.class, EntityDataSerializers.INT);
    void pin(LivingEntity target) {
        entityData.set(PINNED, target == null ? -1 : target.getId());
        if (target instanceof GrappleHold grip) grip.mahoragaHold(this);
    }

    public boolean holds(net.minecraft.world.entity.player.Player player) {
        return isAlive() && !isRemoved() && player.isAlive() && !player.isSpectator() && player.level() == level()
                && entityData.get(PINNED) == player.getId() && distanceToSqr(player) <= 25;
    }

    boolean guardTarget(LivingEntity victim) {
        if (!(level() instanceof ServerLevel world) || isRemoved() || !isAlive() || hidingUntil != 0) return false;
        ServerPlayer player = findOwner(world);
        return player != null && player.level() == world && player.isAlive() && canDefendAgainst(world, player, victim);
    }

    @Override
    public float maxUpStep() {
        return Math.max(1.25f, super.maxUpStep());
    }

    private static final int FOLLOW_SAMPLE_INTERVAL = 10;
    private static final int TRAP_SAMPLE_INTERVAL = 5;
    private static final double MIN_ESCAPE_DISTANCE = 3.0;
    private static final double COLLISION_EPSILON = 1.0e-5;
    private static final int TICKET_RADIUS = 2;
    private static final EntityDataAccessor<Integer> BODY_HEIGHT = SynchedEntityData.defineId(
            MahoragaCompanion.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> WHEEL_TURNS = SynchedEntityData.defineId(
            MahoragaCompanion.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> SLASH_WINDUP = SynchedEntityData.defineId(
            MahoragaCompanion.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> SLASH_RELEASE = SynchedEntityData.defineId(
            MahoragaCompanion.class, EntityDataSerializers.BOOLEAN);
    private final MahoragaVisualState visuals = new MahoragaVisualState();
    private static final EntityDataAccessor<Long> GESTURE = SynchedEntityData.defineId(MahoragaCompanion.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Integer> ACTIVITY = SynchedEntityData.defineId(MahoragaCompanion.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> ESCORT = SynchedEntityData.defineId(MahoragaCompanion.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<ItemStack> INSPECTED = SynchedEntityData.defineId(MahoragaCompanion.class, EntityDataSerializers.ITEM_STACK);
    private static final EntityDataAccessor<ItemStack> COMBAT_ITEM = SynchedEntityData.defineId(MahoragaCompanion.class, EntityDataSerializers.ITEM_STACK);
    private static final EntityDataAccessor<Boolean> GOLD_NECKLACE = SynchedEntityData.defineId(MahoragaCompanion.class, EntityDataSerializers.BOOLEAN);
    void combatItem(ItemStack stack) { entityData.set(COMBAT_ITEM, stack); }
    ItemStack combatItem() { return entityData.get(COMBAT_ITEM); }

    private int hidingUntil;
    public long gesture() { return entityData.get(GESTURE); }
    public MahoragaBossEntity.Motion activity() { return MahoragaBossEntity.Motion.of(entityData.get(ACTIVITY)); }
    public boolean escorting() { return entityData.get(ESCORT); }
    public ItemStack inspectedItem() { return combatItem().isEmpty() ? entityData.get(INSPECTED) : combatItem(); }

    void gesture(MahoragaBossEntity.Motion motion, int ticks) {
        entityData.set(GESTURE, level().getGameTime() << 16 | (long)ticks << 8 | motion.ordinal());
    }

    WorldSlash.Selection slashSelection;
    private SlashShape slashAim;
    private int slashReleaseAge;
    private int slashPoseAge;
    private LivingEntity directAttacker;
    private long directThreatUntil;
    private record PlayerThreat(float remaining, long expires, boolean retaliating) {
        static PlayerThreat addDamage(PlayerThreat previous, float lost, long now) {
            float total = lost + (previous != null && !previous.isExpired(now) ? previous.remaining : 0.0f);
            return new PlayerThreat(total, now + PLAYER_THREAT_TICKS,
                    total > PLAYER_THREAT_DAMAGE || (previous != null && previous.retaliating));
        }

        static PlayerThreat addDirectDamage(PlayerThreat previous, float lost, long now) {
            PlayerThreat threat = addDamage(previous, lost, now);
            return new PlayerThreat(threat.remaining(), threat.expires(), true);
        }

        boolean isExpired(long now) {
            return !retaliating && expires <= now;
        }

        PlayerThreat subtractDamage(float lost) {
            float remainder = remaining - lost;
            return remainder > RETALIATION_PRECISION ? new PlayerThreat(remainder, expires, true) : null;
        }
    }

    private final Map<UUID, PlayerThreat> playerThreats = new HashMap<>();
    private final CompanionProjectileGuard projectileGuard = new CompanionProjectileGuard();
    private final CompanionBlockThrow blockThrow = new CompanionBlockThrow();
    private final CompanionBehavior behavior = new CompanionBehavior();
    private final PathNavigation flyingNavigation;
    private final MoveControl flyingControl;
    private PathNavigation walkingNavigation;
    private MoveControl walkingControl;
    private CompanionAdaptation adaptation;
    private UUID owner;
    private int appliedHeight = CompanionAdaptation.MIN_HEIGHT;
    private ChunkPos flightTicket;
    private Vec3 previousPosition;
    private int stalledSamples;
    private boolean trapped;
    private Vec3 escapeTarget;
    private int escapeUntil;
    private final CompanionCombat combat = new CompanionCombat();
    private final OwnerDeparture departure = new OwnerDeparture();
    private boolean following;
    private int nextGroundPath, jumpUntil, nextJump;
    private Vec3 jumpDirection = Vec3.ZERO;
    private int alertUntil;
    private Vec3 lastOwnerPosition;

    public MahoragaCompanion(EntityType<? extends MahoragaCompanion> type, Level world) {
        super(type, world);
        flyingNavigation = getNavigation();
        flyingControl = new FlyingMoveControl(this, 55, true);
        moveControl = flyingControl;
        useWalking(true);
        setPersistenceRequired();
    }

    static AttributeSupplier.Builder createAttributes() {
        return createMobAttributes()
                .add(Attributes.MAX_HEALTH, 80.0)
                .add(Attributes.MOVEMENT_SPEED, 0.34)
                .add(Attributes.FLYING_SPEED, 0.66)
                .add(Attributes.STEP_HEIGHT, 1.15)
                .add(Attributes.ATTACK_DAMAGE, 32.0)
                .add(Attributes.FOLLOW_RANGE, 32.0);
    }

    @Override
    protected PathNavigation createNavigation(Level world) {
        FlyingPathNavigation navigation = new FlyingPathNavigation(this, world);
        return navigation;
    }

    @Override
    protected void defineSynchedData(net.minecraft.network.syncher.SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(COMBAT_ITEM, ItemStack.EMPTY);
        builder.define(PINNED, -1);
        builder.define(GESTURE, 0L);
        builder.define(ACTIVITY, 0);
        builder.define(ESCORT, false);
        builder.define(INSPECTED, ItemStack.EMPTY);
        builder.define(BODY_HEIGHT, CompanionAdaptation.MIN_HEIGHT);
        builder.define(WHEEL_TURNS, 0);
        builder.define(GOLD_NECKLACE, false);
        builder.define(SLASH_WINDUP, false);
        builder.define(SLASH_RELEASE, false);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (BODY_HEIGHT.equals(key)) {
            appliedHeight = entityData.get(BODY_HEIGHT);
            refreshDimensions();
        } else if (level().isClientSide()) {
            if (WHEEL_TURNS.equals(key)) {
                visuals.updateTurn(entityData.get(WHEEL_TURNS), tickCount);
            } else if ((SLASH_WINDUP.equals(key) && entityData.get(SLASH_WINDUP))
                    || (SLASH_RELEASE.equals(key) && entityData.get(SLASH_RELEASE))) {
                slashPoseAge = tickCount;
            }
        }
    }

    @Override
    public void tick() {
        Vec3 previous = position();
        super.tick();
        if (level().isClientSide() && entityData.get(PINNED) >= 0 && level().getEntity(entityData.get(PINNED)) instanceof GrappleHold grip) grip.mahoragaHold(this);
        if (escorting()) {
            Vec3 travel = position().subtract(previous);
            if (travel.lengthSqr() > 0.0025) {
                if (travel.horizontalDistanceSqr() > 0.001) {
                    float yaw = (float)Math.toDegrees(Math.atan2(-travel.x, travel.z));
                    setYRot(Mth.rotLerp(0.72f, getYRot(), yaw));
                    setYBodyRot(getYRot());
                    setYHeadRot(getYRot());
                }
                setXRot((float)-Math.toDegrees(Math.atan2(travel.y, travel.horizontalDistance())));
            }
        }
        if (!level().isClientSide()) {
            entityData.set(ACTIVITY, behavior.currentMotion().ordinal());
            if (!ItemStack.matches(entityData.get(INSPECTED), behavior.heldItem())) entityData.set(INSPECTED, behavior.heldItem().copy());
        } else {
            visuals.tickWings(isNoGravity() && !onGround() && isAlive());
        }
    }

    public float getWheelAngle(float animationAge) {
        return visuals.wheelAngle(animationAge);
    }

    public boolean hasGoldNecklace() {
        return entityData.get(GOLD_NECKLACE);
    }

    public float getWingOpen(float tickDelta) {
        return visuals.wingOpen(tickDelta);
    }

    public float getSlashWindup(float animationAge) {
        return entityData.get(SLASH_WINDUP)
                ? Math.clamp((animationAge - slashPoseAge) / 7.0f, 0.0f, 1.0f) : 0.0f;
    }

    public float getSlashRelease(float animationAge) {
        return entityData.get(SLASH_RELEASE)
                ? Math.clamp((animationAge - slashPoseAge) / WorldSlash.RECOVERY_TICKS, 0.0f, 1.0f) : -1.0f;
    }

    @Override
    protected EntityDimensions getDefaultDimensions(Pose pose) {
        return super.getDefaultDimensions(pose).scale(bodyScale());
    }

    public float bodyScale() {
        return Math.max(CompanionAdaptation.MIN_HEIGHT, appliedHeight) / (float) CompanionAdaptation.MIN_HEIGHT;
    }

    void bind(UUID owner, CompanionAdaptation adaptation) {
        this.owner = owner;
        this.adaptation = adaptation;
        entityData.set(BODY_HEIGHT, adaptation.height());
        syncAdaptationAppearance();
    }

    private void syncAdaptationAppearance() {
        entityData.set(WHEEL_TURNS, adaptation.wheelTurns());
        entityData.set(GOLD_NECKLACE, adaptation.hasGoldNecklace());
    }

    boolean trySetHeight(int height) {
        float scale = height / (float) CompanionAdaptation.MIN_HEIGHT;
        AABB resized = super.getDimensions(getPose()).scale(scale).makeBoundingBox(position());
        if (height > appliedHeight && (!level().getWorldBorder().isWithinBounds(resized)
                || resized.maxY >= level().getMaxY() || !level().noCollision(this, resized))) {
            return false;
        }
        entityData.set(BODY_HEIGHT, height);
        return true;
    }

    @Override
    public boolean hurtServer(ServerLevel damageLevel, DamageSource source, float amount) {
        if (source.is(WorldSlash.DAMAGE_TYPE) || adaptation == null || !(level() instanceof ServerLevel world) || !isAlive() || amount <= 0.0f) {
            return super.hurtServer(damageLevel, source, amount);
        }
        if (source.is(net.minecraft.tags.DamageTypeTags.IS_PROJECTILE) && onGround()
                && !isInvulnerableTo(world, source) && random.nextFloat() < 0.15f && combat.dodge(this, world, source)) {
            return false;
        }
        CompanionAdaptation.Branch branch = CompanionAdaptation.classify(source);
        float reduced = branch == null ? amount : amount * (1.0f - adaptation.resistance(branch, MahoragasWheels.CONFIG));
        if (reduced <= 0 && !source.is(DamageTypes.THORNS)) gesture(MahoragaBossEntity.Motion.GUARD, 8);
        float before = getHealth();
        boolean damaged = reduced > 0.0f && super.hurtServer(damageLevel, source, reduced);
        float lost = before - getHealth();
        if (damaged || reduced <= 0.0f) {
            recordDirectThreat(world, source, lost > 0.0f ? lost : reduced <= 0.0f ? amount : 0.0f);
        }
        if (damaged && branch != null && adaptation.gain(branch, lost, MahoragasWheels.CONFIG)) {
            syncAdaptationAppearance();
            CompanionShadows.get(world).adaptationChanged(findOwner(world));
        }
        return damaged;
    }

    private void recordDirectThreat(ServerLevel world, DamageSource source, float lost) {
        if (source.is(DamageTypes.THORNS)
                || !(source.getEntity() instanceof LivingEntity attacker) || !canHitCommandThrow(attacker)) {
            return;
        }
        if (attacker instanceof ServerPlayer player) {
            if (lost <= 0 || !Float.isFinite(lost)) {
                return;
            }
            playerThreats.compute(player.getUUID(),
                    (uuid, previous) -> PlayerThreat.addDirectDamage(previous, lost, world.getGameTime()));
        }
        directAttacker = attacker;
        directThreatUntil = world.getGameTime() + PLAYER_THREAT_TICKS;
    }

    void useWalking(boolean walking) {
        if (walking == (navigation != flyingNavigation)) {
            return;
        }
        navigation.stop();
        if (walking && walkingNavigation == null) {
            var walkingPaths = new GroundPathNavigation(this, level());
            walkingNavigation = walkingPaths;
            walkingControl = new MoveControl(this);
        }
        navigation = walking ? walkingNavigation : flyingNavigation;
        moveControl = walking ? walkingControl : flyingControl;
        setNoGravity(!walking);
    }

    boolean isWalking() {
        return navigation != flyingNavigation;
    }

    @Override
    protected void customServerAiStep(ServerLevel aiLevel) {
        super.customServerAiStep(aiLevel);
        if (!(level() instanceof ServerLevel world) || !isAlive()) {
            return;
        }
        if (hidingUntil != 0) {
            setDeltaMovement(Vec3.ZERO);
            if (tickCount >= hidingUntil) goToShadow();
            return;
        }
        ServerPlayer player = findOwner(world);
        if (player == null || player.level() != world || !player.isAlive() || player.isSpectator()) {
            goToShadow();
            return;
        }
        boolean highEscort = player.isFallFlying() && needsWings(world, player);
        entityData.set(ESCORT, highEscort && slashAim == null);
        setSprinting(false);
        Vec3 ownerPosition = player.position();
        Vec3 movement = lastOwnerPosition == null ? Vec3.ZERO : ownerPosition.subtract(lastOwnerPosition);
        lastOwnerPosition = ownerPosition;
        boolean departed = departure.update(ownerPosition, movement, !player.isFallFlying() && !player.isPassenger()
                && !player.getAbilities().flying && !player.isSwimming());
        double gap = position().subtract(ownerPosition).horizontalDistance();
        if (departed && gap > 7 || movement.lengthSqr() > 25 && gap > 20) following = true;
        if (following && gap <= 5 && Math.abs(getY() - player.getY()) < 2) {
            following = false;
            if (isWalking()) getNavigation().stop();
        }
        combat.checkImpact(this, world, player);
        blockThrow.expire(player, world.getGameTime());
        keepFlightChunkLoaded(world);
        if (tickWorldSlash(world, player)) {
            combat.cancel(this);
            return;
        }
        double ownerDistance = distanceTo(player);
        if (continueEscape(world)) {
            return;
        }
        Vec3 toOwner = player.position().add(0.0, 0.7, 0.0).subtract(position());
        boolean waitingAtEntrance = !highEscort && behavior.waitAtEntrance(this, world, player, toOwner);
        if (waitingAtEntrance) {
            trapped = false;
            stalledSamples = 0;
        } else if (tickCount % TRAP_SAMPLE_INTERVAL == 0) {
            checkForTrap(world, player);
            if (continueEscape(world)) {
                return;
            }
        }
        if (!trapped && ownerDistance <= NEAR_OWNER && projectileGuard.guard(this, world, player)) {
            alertUntil = tickCount + 50;
            behavior.interrupt(this, world);
            combat.cancel(this);
            useWalking(true);
            return;
        }
        if (highEscort) {
            combat.cancel(this);
            following = true;
            behavior.interrupt(this, world);
            setTarget(null);
            Vec3 velocity = movement.lengthSqr() <= 16.0 ? movement : Vec3.ZERO;
            Vec3 behind = velocity.multiply(1, 0, 1).normalize().scale(-2.8);
            Vec3 offset = ownerPosition.add(behind).add(0, 1.65, 0).subtract(position());
            Vec3 flight = escortVelocity(offset, velocity, onGround());
            flyTowards(world, player, offset, flight);
            return;
        }
        if (defendOwner(world, player, ownerDistance)) {
            alertUntil = tickCount + 50;
            behavior.interrupt(this, world);
            return;
        }
        combat.cancel(this);
        boolean alert = tickCount < alertUntil || player.getLastDamageSource() != null;
        if (waitingAtEntrance && alert) {
            behavior.interrupt(this, world);
            useWalking(true);
            getNavigation().stop();
            getLookControl().setLookAt(player, 55.0f, 45.0f);
            return;
        }
        if (!waitingAtEntrance && (following || highDestination(world, player)
                || player.isFallFlying() && ownerDistance > 8 || alert && ownerDistance > 8)) {
            behavior.interrupt(this, world);
            approach(world, player, 5, true);
            return;
        }
        if (!alert) {
            behavior.explore(this, world, player, waitingAtEntrance);
            return;
        }
        behavior.interrupt(this, world);
        useWalking(true);
        getNavigation().stop();
    }

    void beginWorldSlash(SlashShape aim) {
        slashAim = aim;
        slashReleaseAge = tickCount + WorldSlash.WINDUP_TICKS;
        entityData.set(SLASH_WINDUP, true);
    }

    private boolean tickWorldSlash(ServerLevel world, ServerPlayer player) {
        if (slashAim == null) {
            if (entityData.get(SLASH_RELEASE) && tickCount >= slashReleaseAge + WorldSlash.RECOVERY_TICKS) {
                entityData.set(SLASH_RELEASE, false);
            }
            return false;
        }
        behavior.interrupt(this, world);
        getNavigation().stop();
        setDeltaMovement(0.0, getDeltaMovement().y, 0.0);
        Vec3 target = slashAim.point(0.5, 0, 12);
        getLookControl().setLookAt(target.x, target.y, target.z, 90.0f, 70.0f);
        if (tickCount >= slashReleaseAge) {
            SlashShape aim = slashAim;
            slashAim = null;
            entityData.set(SLASH_WINDUP, false);
            entityData.set(SLASH_RELEASE, true);
            SlashWave.cast(world, player, this, aim);
        }
        return true;
    }

    private ServerPlayer findOwner(ServerLevel world) {
        return owner == null ? null : world.getServer().getPlayerList().getPlayer(owner);
    }

    CompanionBlockThrow blockThrow() {
        return blockThrow;
    }

    boolean canHitCommandThrow(Entity entity) {
        if (entity == this || !(entity instanceof LivingEntity living) || !living.isAlive()
                || !(level() instanceof ServerLevel world)) {
            return false;
        }
        ServerPlayer playerOwner = findOwner(world);
        if (playerOwner == null || playerOwner == entity || playerOwner.level() != world
                || playerOwner.isAlliedTo(entity)) {
            return false;
        }
        if (entity instanceof ServerPlayer player) {
            return canThrowAt(playerOwner, player);
        }
        return !(entity instanceof TamableAnimal tameable && tameable.isOwnedBy(playerOwner));
    }

    private void flyTowards(ServerLevel world, LivingEntity target, Vec3 offset, Vec3 flight) {
        useWalking(false);
        if (flight.lengthSqr() == 0.0) {
            getNavigation().stop();
            setDeltaMovement(Vec3.ZERO);
            return;
        }
        if (world.noCollision(this, getBoundingBox().expandTowards(flight))) {
            getNavigation().stop();
            if (escorting()) {
                Vec3 ahead = getEyePosition().add(flight.scale(5));
                getLookControl().setLookAt(ahead.x, ahead.y, ahead.z, 80, 80);
            } else getLookControl().setLookAt(target, 55.0f, 35.0f);
            setDeltaMovement(flight);
            return;
        }
        if (tickCount % FOLLOW_SAMPLE_INTERVAL == 0) {
            Vec3 waypoint = position().add(offset.normalize().scale(Math.min(offset.length(), 14.0)));
            getNavigation().moveTo(waypoint.x, waypoint.y, waypoint.z, 1.0);
        }
        if (getNavigation().isDone() && world.noCollision(this, getBoundingBox().expandTowards(0.0, 0.65, 0.0))) {
            setDeltaMovement(0.0, 0.65, 0.0);
        }
    }

    static Vec3 escortVelocity(Vec3 offset, Vec3 ownerMotion, boolean grounded) {
        Vec3 step = ownerMotion.add(offset.scale(0.25));
        if (step.lengthSqr() > 3.6 * 3.6) {
            step = step.normalize().scale(3.6);
        }
        return grounded && step.y < 0.42 ? new Vec3(step.x, 0.42, step.z) : step;
    }

    private boolean highDestination(ServerLevel world, LivingEntity target) {
        // A small hill in the owner's short walk is still inside the roaming area.
        return (target.getY() - getY() >= 3.75 && position().subtract(target.position()).horizontalDistance() < 10)
                || (!isWalking() && needsWings(world, target));
    }

    private boolean needsWings(ServerLevel world, LivingEntity target) {
        if (target.getY() - getY() > 5.05) return true;
        if (!target.isFallFlying() && (isWalking() || onGround())) return false;
        if (!target.isFallFlying() && target.onGround()) {
            AABB feet = getBoundingBox().deflate(0.03);
            return target.getY() >= getY() - 0.8 && !world.getBlockCollisions(this,
                    new AABB(feet.minX, getY() - 1.25, feet.minZ, feet.maxX, getY(), feet.maxZ)).iterator().hasNext();
        }
        AABB below = target.getBoundingBox().deflate(0.06);
        return !world.getBlockCollisions(target, new AABB(below.minX, below.minY - 5, below.minZ,
                below.maxX, below.minY, below.maxZ)).iterator().hasNext();
    }

    void approach(ServerLevel world, LivingEntity target, double stop, boolean run) {
        Vec3 offset = target.position().subtract(position());
        if (needsWings(world, target)) {
            double landingGap = target.onGround() || Math.abs(offset.y) > 1 ? 0.6 : stop;
            flyTowards(world, target, offset, flightStep(offset, landingGap, 1.75));
            return;
        }
        useWalking(true);
        Vec3 dir = offset.multiply(1, 0, 1).normalize();
        double distance = offset.horizontalDistance();
        if (tickCount < jumpUntil && !onGround()) {
            double carry = distance <= stop && offset.y <= 1 ? 0.05 : 0.48;
            setDeltaMovement(jumpDirection.x * carry, getDeltaMovement().y, jumpDirection.z * carry);
            return;
        }
        if (onGround() && tickCount >= nextJump && distance <= 8 && distance > 0.4) {
            double ahead = Math.min(distance, getBbWidth() * 0.5 + 1.4);
            Vec3 probe = position().add(dir.scale(ahead));
            var hit = world.clip(new net.minecraft.world.level.ClipContext(probe.add(0, 5.15, 0), probe.add(0, 0.2, 0),
                    net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, this));
            double rise = hit.getLocation().y - getY();
            if (hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK && rise > 1.1 && rise <= 5.05
                    && hit.getDirection() == Direction.UP && world.noCollision(this, getBoundingBox().deflate(0.01).expandTowards(0, rise + 0.6, 0))
                    && world.noCollision(this, getBoundingBox().move(dir.scale(ahead)).move(0, rise + 0.02, 0))) {
                getNavigation().stop();
                jumpDirection = dir;
                jumpUntil = tickCount + 20;
                nextJump = tickCount + 24;
                setDeltaMovement(dir.x * 0.44, 0.48 + 0.12 * rise, dir.z * 0.44);
                gesture(MahoragaBossEntity.Motion.LEAP, 11);
                return;
            }
        }
        if (distance <= stop && Math.abs(offset.y) <= 1.25) {
            getNavigation().stop();
            return;
        }
        setSprinting(run && onGround());
        if (tickCount >= nextGroundPath) {
            nextGroundPath = tickCount + 5;
            if (!getNavigation().moveTo(target, run ? 1.38 : 1.0) && distance > 0.8) {
                // Reach the foot of a ledge the ordinary walker cannot put into its path.
                if (offset.y > 1.1 && world.noCollision(this, getBoundingBox().deflate(0.01).expandTowards(dir.scale(0.25))))
                    setDeltaMovement(dir.x * 0.32, getDeltaMovement().y, dir.z * 0.32);
            }
        }
    }

    private static Vec3 flightStep(Vec3 offset, double stopDistance, double speedLimit) {
        double distance = offset.length();
        if (distance <= stopDistance) {
            return Vec3.ZERO;
        }
        return offset.scale(Math.min((distance - stopDistance) * 0.22, speedLimit) / distance);
    }

    void recordPlayerThreat(ServerPlayer playerOwner, ServerPlayer attacker, float lost) {
        if (!isAlive() || attacker.level() != level() || !canThrowAt(playerOwner, attacker)) {
            return;
        }
        long now = level().getGameTime();
        playerThreats.compute(attacker.getUUID(), (uuid, previous) -> PlayerThreat.addDamage(previous, lost, now));
    }

    public float limitRetaliation(ServerPlayer target, float healthDamage) {
        PlayerThreat threat = playerThreats.get(target.getUUID());
        return isAlive() && threat != null && threat.retaliating ? Math.min(healthDamage, threat.remaining) : 0.0f;
    }

    public void recordRetaliation(ServerPlayer target, float lost) {
        playerThreats.computeIfPresent(target.getUUID(),
                (uuid, threat) -> threat.retaliating ? threat.subtractDamage(lost) : threat);
        if (!playerThreats.containsKey(target.getUUID()) && getTarget() == target) {
            setTarget(null);
        }
    }

    void forgetPlayer(UUID uuid) {
        playerThreats.remove(uuid);
    }

    private boolean defendOwner(ServerLevel world, ServerPlayer player, double ownerDistance) {
        LivingEntity enemy = getTarget();
        if (trapped) {
            setTarget(null);
            return false;
        }
        boolean directThreat = world.getGameTime() < directThreatUntil && directAttacker != null
                && canDefendAgainst(world, player, directAttacker);
        if (directThreat) {
            enemy = directAttacker;
        } else if (ownerDistance > DEFENSE_RANGE) {
            setTarget(null);
            return false;
        }
        if (tickCount % TRAP_SAMPLE_INTERVAL == 0) {
            playerThreats.values().removeIf(threat -> threat.isExpired(world.getGameTime()));
            if (!canDefendAgainst(world, player, enemy)) {
                enemy = findThreat(world, player);
            }
        }
        if (!canDefendAgainst(world, player, enemy)) {
            setTarget(null);
            return false;
        }
        setTarget(enemy);
        combat.fight(this, world, player, enemy);
        return true;
    }

    boolean canDefendAgainst(ServerLevel world, ServerPlayer player, LivingEntity enemy) {
        boolean direct = enemy != null && enemy == directAttacker && world.getGameTime() < directThreatUntil
                && distanceToSqr(enemy) <= DEFENSE_RANGE * DEFENSE_RANGE;
        if (enemy == null || !canHitCommandThrow(enemy) || !enemy.isAlive() || enemy.level() != world
                || (!direct && player.distanceToSqr(enemy) > DEFENSE_RANGE * DEFENSE_RANGE) || isAlliedTo(enemy)) {
            return false;
        }
        if (enemy instanceof ServerPlayer attacker) {
            PlayerThreat threat = playerThreats.get(attacker.getUUID());
            return threat != null && threat.retaliating && canThrowAt(player, attacker);
        }
        return direct || enemy instanceof Mob mob && (mob.getTarget() == player || mob.getTarget() == this || getTarget() == mob);
    }

    private LivingEntity findThreat(ServerLevel world, ServerPlayer player) {
        LivingEntity nearest = null;
        double closest = Double.POSITIVE_INFINITY;
        for (Mob mob : world.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(DEFENSE_RANGE),
                candidate -> candidate != this && (candidate.getTarget() == player || candidate.getTarget() == this)
                        && canDefendAgainst(world, player, candidate)
                        && (candidate.getTarget() == this || candidate.distanceToSqr(player) <= 16.0
                            || candidate.getDeltaMovement().dot(player.position().subtract(candidate.position())) > 0.01))) {
            double distance = distanceToSqr(mob);
            if (distance < closest) {
                nearest = mob;
                closest = distance;
            }
        }
        for (UUID uuid : playerThreats.keySet()) {
            if (world.getPlayerByUUID(uuid) instanceof ServerPlayer attacker
                    && canDefendAgainst(world, player, attacker) && distanceToSqr(attacker) < closest) {
                nearest = attacker;
                closest = distanceToSqr(attacker);
            }
        }
        return nearest;
    }

    private void keepFlightChunkLoaded(ServerLevel world) {
        ChunkPos current = chunkPosition();
        if (current.equals(flightTicket) && tickCount % 15 != 0) {
            return;
        }
        world.getChunkSource().addTicketWithRadius(MahoragaRitual.FOLLOW_TICKET, current, TICKET_RADIUS);
        flightTicket = current;
    }

    private void checkForTrap(ServerLevel world, ServerPlayer player) {
        Vec3 position = position();
        boolean stalled = previousPosition != null && position.distanceToSqr(previousPosition) < 0.12;
        previousPosition = position;
        stalledSamples = stalled ? stalledSamples + 1 : 0;
        if (stalledSamples < 2) {
            return;
        }
        if (!trapped) {
            trapped = isBoxedIn(world) && !hasWalkableSideExit(world)
                    && (distanceToSqr(player) < 3.75 * 3.75 || !behavior.recheckEntrance(this, world, player));
        }
        if (!trapped) {
            return;
        }

        Vec3 towardsOwner = player.position().subtract(position).normalize();
        List<Direction> directions = new ArrayList<>(List.of(Direction.values()));
        directions.sort(Comparator.comparingDouble(side -> -Vec3.atLowerCornerOf(side.getUnitVec3i()).dot(towardsOwner)));
        // A clear exit wins even if it is on the other side of the enclosure.
        for (Direction side : directions) {
            Vec3 travel = Vec3.atLowerCornerOf(side.getUnitVec3i()).scale(MIN_ESCAPE_DISTANCE);
            if (canStandAtEnd(world, travel)
                    && !world.getBlockCollisions(this, sweptBox(getBoundingBox(), travel)).iterator().hasNext()) {
                startEscape(travel);
                return;
            }
        }
        if (!world.getGameRules().get(GameRules.MOB_GRIEFING)) {
            return;
        }
        for (Direction side : directions) {
            Vec3 exit = Vec3.atLowerCornerOf(side.getUnitVec3i());
            double limit = escapeDistanceLimit(side == Direction.DOWN || side == Direction.UP, getBbHeight(), getBbWidth());
            for (double distance = MIN_ESCAPE_DISTANCE; distance <= limit; distance += 0.5) {
                Vec3 travel = exit.scale(distance);
                if (canStandAtEnd(world, travel) && breakExitBlocks(world, player, travel)) {
                    startEscape(travel);
                    return;
                }
            }
        }
    }

    private static double escapeDistanceLimit(boolean vertical, float height, float width) {
        return Math.max(5.0, Math.ceil((vertical ? height : width) + 2.0));
    }

    private boolean hasWalkableSideExit(ServerLevel world) {
        for (Direction side : Direction.Plane.HORIZONTAL) {
            Vec3 travel = Vec3.atLowerCornerOf(side.getUnitVec3i()).scale(4.5);
            if (canStandAtEnd(world, travel)
                    && CompanionBehavior.ownerCanWalkTo(world, blockPosition(), getBoundingBox().move(travel))) {
                return true;
            }
        }
        return false;
    }

    private boolean isBoxedIn(ServerLevel world) {
        AABB standardBody = getType().getDimensions().makeBoundingBox(position());
        int blockedSides = 0;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (blockedDirection(world, standardBody, side)) {
                blockedSides++;
            }
        }
        return blockedSides == 4 || (blockedSides >= 3 && blockedDirection(world, standardBody, Direction.UP));
    }

    private boolean blockedDirection(ServerLevel world, AABB body, Direction side) {
        double distance = 2.5 + (getBbWidth() - getType().getDimensions().width()) * 0.5;
        AABB sample = sweptBox(body, Vec3.atLowerCornerOf(side.getUnitVec3i()).scale(distance));
        return world.getBlockCollisions(this, sample).iterator().hasNext();
    }

    private static AABB sweptBox(AABB body, Vec3 travel) {
        return body.deflate(COLLISION_EPSILON).expandTowards(travel);
    }

    private boolean canStandAtEnd(ServerLevel world, Vec3 travel) {
        AABB end = getBoundingBox().move(travel);
        return end.minY >= world.getMinY() && end.maxY < world.getMaxY()
                && world.getWorldBorder().isWithinBounds(end)
                && !world.getBlockCollisions(this, end.deflate(COLLISION_EPSILON)).iterator().hasNext();
    }

    private void startEscape(Vec3 travel) {
        escapeTarget = position().add(travel);
        escapeUntil = tickCount + 15 + Mth.ceil(travel.length() * 3.0);
    }

    private boolean continueEscape(ServerLevel world) {
        if (escapeTarget == null) {
            return false;
        }
        Vec3 offset = escapeTarget.subtract(position());
        double remaining = offset.length();
        if (remaining <= 0.20 || tickCount >= escapeUntil) {
            escapeTarget = null;
            if (remaining <= 0.20) {
                trapped = false;
                stalledSamples = 0;
            }
            return false;
        }
        Vec3 step = offset.scale(Math.min(remaining, 0.95) / remaining);
        if (world.getBlockCollisions(this, sweptBox(getBoundingBox(), step)).iterator().hasNext()) {
            escapeTarget = null;
            return false;
        }
        getNavigation().stop();
        useWalking(offset.y <= 5.05);
        behavior.interrupt(this, world);
        setDeltaMovement(step);
        return true;
    }

    private boolean breakExitBlocks(ServerLevel world, ServerPlayer player, Vec3 travel) {
        AABB corridor = sweptBox(getBoundingBox(), travel);
        List<BlockPos> obstructions = MahoragaTerrain.obstructions(world, this, corridor);
        if (obstructions.stream().anyMatch(pos -> !canBreakExitBlock(world, player, pos, world.getBlockState(pos)))) {
            return false;
        }
        obstructions.sort(Comparator.comparingInt((BlockPos pos) -> pos.getY()).reversed());
        List<ItemStack> removed = new ArrayList<>();
        for (BlockPos pos : obstructions) {
            BlockState state = world.getBlockState(pos);
            if (canBreakExitBlock(world, player, pos, state) && MahoragaTerrain.breakBlock(world, player, pos, false)) {
                removed.add(new ItemStack(state.getBlock()));
            }
        }
        if (!removed.isEmpty()) {
            releaseBlocks(world, player, removed, travel.normalize());
        }
        return !world.getBlockCollisions(this, corridor).iterator().hasNext();
    }

    private boolean canBreakExitBlock(ServerLevel world, ServerPlayer player, BlockPos pos, BlockState state) {
        return state.getBlock().asItem() != Items.AIR && MahoragaTerrain.canBreak(world, player, pos, state);
    }

    boolean canThrowAt(ServerPlayer player) {
        if (!(level() instanceof ServerLevel world)) {
            return false;
        }
        ServerPlayer playerOwner = findOwner(world);
        return playerOwner != null && canThrowAt(playerOwner, player);
    }

    static boolean canThrowAt(ServerPlayer playerOwner, ServerPlayer player) {
        return player != playerOwner && player.isAlive() && !player.isSpectator() && !player.isCreative()
                && playerOwner.canHarmPlayer(player);
    }

    private void releaseBlocks(ServerLevel world, ServerPlayer playerOwner, List<ItemStack> blocks, Vec3 exit) {
        ServerPlayer target = null;
        double closest = THROW_RANGE * THROW_RANGE;
        for (ServerPlayer player : world.players()) {
            double distance = distanceToSqr(player);
            if (distance <= closest && canThrowAt(playerOwner, player)) {
                target = player;
                closest = distance;
            }
        }
        gesture(target == null ? MahoragaBossEntity.Motion.DIG : MahoragaBossEntity.Motion.THROW, 9);
        Vec3 origin = new Vec3(getX(), getY(0.52), getZ());
        for (ItemStack block : blocks) {
            if (target == null) {
                dropBlock(world, origin, block, exit);
                continue;
            }
            MahoragaThrownBlock projectile = MahoragaRitual.THROWN_BLOCK.create(world, net.minecraft.world.entity.EntitySpawnReason.TRIGGERED);
            if (projectile != null) {
                double dx = target.getX() - origin.x;
                double dz = target.getZ() - origin.z;
                double dy = target.getY(0.52) - origin.y + Math.hypot(dx, dz) * 0.15;
                projectile.setOwner(this);
                projectile.setItem(block);
                projectile.setPos(origin);
                projectile.shoot(dx, dy, dz, 1.55f, 1.0f);
                if (world.addFreshEntity(projectile)) {
                    continue;
                }
            }
            dropBlock(world, origin, block, exit);
        }
    }

    private void dropBlock(ServerLevel world, Vec3 origin, ItemStack block, Vec3 exit) {
        ItemEntity dropped = new ItemEntity(world, origin.x, origin.y, origin.z, block,
                exit.x * 0.20, 0.16, exit.z * 0.20);
        dropped.setDefaultPickUpDelay();
        world.addFreshEntity(dropped);
    }

    boolean positionNear(ServerLevel world, ServerPlayer player) {
        Direction side = player.getDirection().getOpposite();
        for (int i = 0; i < 4; i++, side = side.getClockWise()) {
            BlockPos base = player.blockPosition().relative(side, 3);
            for (int dy = 0; dy <= 2; dy++) {
                BlockPos feet = base.offset(0, dy == 2 ? -1 : dy, 0);
                BlockPos floor = feet.below();
                if (!world.isInWorldBounds(feet) || !world.getWorldBorder().isWithinBounds(feet)
                        || !world.getBlockState(floor).isFaceSturdy(world, floor, Direction.UP)) {
                    continue;
                }
                Vec3 position = Vec3.atBottomCenterOf(feet);
                var box = getBoundingBox().move(position.subtract(position()));
                if (box.maxY < world.getMaxY() && world.getWorldBorder().isWithinBounds(box)
                        && world.noCollision(this, box) && world.getEntities(this, box,
                        entity -> entity.isAlive() && entity.canBeCollidedWith(this)).isEmpty()) {
                    snapTo(position.x, position.y, position.z, player.getYRot(), 0.0f);
                    return true;
                }
            }
        }
        return false;
    }

    void showSummon() {
        gesture(MahoragaBossEntity.Motion.EMERGE, 13);
        if (level() instanceof ServerLevel world) {
            world.sendParticles(ParticleTypes.SOUL, getX(), getY() + 0.65, getZ(),
                    30, 0.50, 0.65, 0.50, 0.04);
            world.playSound(null, getX(), getY(), getZ(), SoundEvents.AMETHYST_BLOCK_CHIME,
                    SoundSource.NEUTRAL, 1.0f, 0.75f);
        }
    }

    void hide() {
        combat.cancel(this);
        hidingUntil = tickCount + 12;
        getNavigation().stop();
        gesture(MahoragaBossEntity.Motion.HIDE, 12);
    }

    void goToShadow() {
        if (!isRemoved() && level() instanceof ServerLevel world) {
            world.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 0.65, getZ(),
                    26, 0.50, 0.65, 0.50, 0.04);
            discard();
        }
    }

    @Override
    public boolean canTeleport(Level from, Level to) {
        return false;
    }

    @Override
    public boolean causeFallDamage(double fallDistance, float damageMultiplier, DamageSource source) {
        return false;
    }

    @Override
    public void remove(RemovalReason reason) {
        if (owner != null && level() instanceof ServerLevel world) {
            blockThrow.cancelIfActive(findOwner(world));
            behavior.interrupt(this, world);
            behavior.dropCarriedItems(this, world);
            flightTicket = null;
            CompanionShadows.get(world).clearActive(owner, this);
        }
        super.remove(reason);
    }
}
