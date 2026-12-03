package com.example.mahoragaswheels.boss;

import com.example.mahoragaswheels.MahoragasWheels;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.block.BlockState;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityDimensions;
import net.minecraft.entity.EntityPose;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.control.FlightMoveControl;
import net.minecraft.entity.ai.control.MoveControl;
import net.minecraft.entity.ai.pathing.BirdNavigation;
import net.minecraft.entity.ai.pathing.EntityNavigation;
import net.minecraft.entity.ai.pathing.MobNavigation;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.damage.DamageTypes;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.entity.passive.TameableEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameRules;
import net.minecraft.world.World;

/** A temporary manifestation. Ownership and the victory gate live in CompanionShadows. */
public final class MahoragaCompanion extends PathAwareEntity {
    private static final double NEAR_OWNER = 8.0;
    private static final double THROW_RANGE = 16.0;
    private static final double DEFENSE_RANGE = 14.0;
    private static final float PLAYER_THREAT_DAMAGE = 10.0f;
    private static final float RETALIATION_PRECISION = 0.0001f;
    private static final int PLAYER_THREAT_TICKS = 20 * 10;
    private static final int MELEE_COOLDOWN_TICKS = 18;
    private static final int FOLLOW_SAMPLE_INTERVAL = 10;
    private static final int TRAP_SAMPLE_INTERVAL = 5;
    private static final double MIN_ESCAPE_DISTANCE = 3.0;
    private static final double COLLISION_EPSILON = 1.0e-5;
    private static final int TICKET_RADIUS = 2;
    private static final ChunkTicketType<UUID> FOLLOW_TICKET = ChunkTicketType.create(
            "mahoragas_wheels_companion_flight", Comparator.<UUID>naturalOrder(), 40);
    private static final TrackedData<Integer> BODY_HEIGHT = DataTracker.registerData(
            MahoragaCompanion.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Integer> WHEEL_TURNS = DataTracker.registerData(
            MahoragaCompanion.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Boolean> SLASH_WINDUP = DataTracker.registerData(
            MahoragaCompanion.class, TrackedDataHandlerRegistry.BOOLEAN);
    private static final TrackedData<Boolean> SLASH_RELEASE = DataTracker.registerData(
            MahoragaCompanion.class, TrackedDataHandlerRegistry.BOOLEAN);
    private final MahoragaVisualState visuals = new MahoragaVisualState();
    private Vec3d slashAim;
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
    private final EntityNavigation flyingNavigation;
    private final MoveControl flyingControl;
    private EntityNavigation walkingNavigation;
    private MoveControl walkingControl;
    private CompanionAdaptation adaptation;
    private UUID owner;
    private int appliedHeight = CompanionAdaptation.MIN_HEIGHT;
    private ChunkPos flightTicket;
    private Vec3d previousPosition;
    private int stalledSamples;
    private boolean trapped;
    private Vec3d escapeTarget;
    private int escapeUntil;
    private int nextMeleeAge;
    private int alertUntil;

    public MahoragaCompanion(EntityType<? extends MahoragaCompanion> type, World world) {
        super(type, world);
        flyingNavigation = getNavigation();
        flyingControl = new FlightMoveControl(this, 55, true);
        moveControl = flyingControl;
        setNoGravity(true);
        setPersistent();
    }

    static DefaultAttributeContainer.Builder createAttributes() {
        return createMobAttributes()
                .add(EntityAttributes.GENERIC_MAX_HEALTH, 80.0)
                .add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.34)
                .add(EntityAttributes.GENERIC_FLYING_SPEED, 0.66)
                .add(EntityAttributes.GENERIC_ATTACK_DAMAGE, 8.0)
                .add(EntityAttributes.GENERIC_FOLLOW_RANGE, 32.0);
    }

    @Override
    protected EntityNavigation createNavigation(World world) {
        BirdNavigation navigation = new BirdNavigation(this, world);
        navigation.setCanEnterOpenDoors(true);
        return navigation;
    }

    @Override
    protected void initDataTracker() {
        super.initDataTracker();
        dataTracker.startTracking(BODY_HEIGHT, CompanionAdaptation.MIN_HEIGHT);
        dataTracker.startTracking(WHEEL_TURNS, 0);
        dataTracker.startTracking(SLASH_WINDUP, false);
        dataTracker.startTracking(SLASH_RELEASE, false);
    }

    @Override
    public void onTrackedDataSet(TrackedData<?> key) {
        super.onTrackedDataSet(key);
        if (BODY_HEIGHT.equals(key)) {
            appliedHeight = dataTracker.get(BODY_HEIGHT);
            calculateDimensions();
        } else if (getWorld().isClient) {
            if (WHEEL_TURNS.equals(key)) {
                visuals.updateTurn(dataTracker.get(WHEEL_TURNS), age);
            } else if ((SLASH_WINDUP.equals(key) && dataTracker.get(SLASH_WINDUP))
                    || (SLASH_RELEASE.equals(key) && dataTracker.get(SLASH_RELEASE))) {
                slashPoseAge = age;
            }
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (getWorld().isClient) {
            visuals.tickWings(hasNoGravity() && !isOnGround() && isAlive());
        }
    }

    public float getWheelAngle(float animationAge) {
        return visuals.wheelAngle(animationAge);
    }

    public float getWingOpen(float tickDelta) {
        return visuals.wingOpen(tickDelta);
    }

    public float getSlashWindup(float animationAge) {
        return dataTracker.get(SLASH_WINDUP)
                ? MathHelper.clamp((animationAge - slashPoseAge) / 7.0f, 0.0f, 1.0f) : 0.0f;
    }

    public float getSlashRelease(float animationAge) {
        return dataTracker.get(SLASH_RELEASE)
                ? MathHelper.clamp((animationAge - slashPoseAge) / WorldSlash.RECOVERY_TICKS, 0.0f, 1.0f) : -1.0f;
    }

    @Override
    public EntityDimensions getDimensions(EntityPose pose) {
        return super.getDimensions(pose).scaled(bodyScale());
    }

    public float bodyScale() {
        return Math.max(CompanionAdaptation.MIN_HEIGHT, appliedHeight) / (float) CompanionAdaptation.MIN_HEIGHT;
    }

    void bind(UUID owner, CompanionAdaptation adaptation) {
        this.owner = owner;
        this.adaptation = adaptation;
        dataTracker.set(BODY_HEIGHT, adaptation.height());
        dataTracker.set(WHEEL_TURNS, adaptation.wheelTurns());
    }

    boolean trySetHeight(int height) {
        float scale = height / (float) CompanionAdaptation.MIN_HEIGHT;
        Box resized = super.getDimensions(getPose()).scaled(scale).getBoxAt(getPos());
        if (height > appliedHeight && (!getWorld().getWorldBorder().contains(resized)
                || resized.maxY >= getWorld().getTopY() || !getWorld().isSpaceEmpty(this, resized))) {
            return false;
        }
        dataTracker.set(BODY_HEIGHT, height);
        return true;
    }

    @Override
    public boolean damage(DamageSource source, float amount) {
        if (adaptation == null || !(getWorld() instanceof ServerWorld world) || !isAlive() || amount <= 0.0f) {
            return super.damage(source, amount);
        }
        CompanionAdaptation.Branch branch = CompanionAdaptation.classify(source);
        float reduced = branch == null ? amount : amount * (1.0f - adaptation.resistance(branch, MahoragasWheels.CONFIG));
        float before = getHealth();
        boolean damaged = reduced > 0.0f && super.damage(source, reduced);
        float lost = before - getHealth();
        if (damaged || reduced <= 0.0f) {
            recordDirectThreat(world, source, lost > 0.0f ? lost : reduced <= 0.0f ? amount : 0.0f);
        }
        if (damaged && branch != null && adaptation.gain(branch, lost, MahoragasWheels.CONFIG)) {
            dataTracker.set(WHEEL_TURNS, adaptation.wheelTurns());
            CompanionShadows.get(world).adaptationChanged(findOwner(world));
        }
        return damaged;
    }

    private void recordDirectThreat(ServerWorld world, DamageSource source, float lost) {
        if (source.isOf(DamageTypes.THORNS)
                || !(source.getAttacker() instanceof LivingEntity attacker) || !canHitCommandThrow(attacker)) {
            return;
        }
        if (attacker instanceof ServerPlayerEntity player) {
            if (lost <= 0 || !Float.isFinite(lost)) {
                return;
            }
            playerThreats.compute(player.getUuid(),
                    (uuid, previous) -> PlayerThreat.addDirectDamage(previous, lost, world.getTime()));
        }
        directAttacker = attacker;
        directThreatUntil = world.getTime() + PLAYER_THREAT_TICKS;
    }

    void useWalking(boolean walking) {
        if (walking == (navigation != flyingNavigation)) {
            return;
        }
        navigation.stop();
        if (walking && walkingNavigation == null) {
            var walkingPaths = new MobNavigation(this, getWorld());
            walkingPaths.setCanEnterOpenDoors(true);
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
    protected void mobTick() {
        super.mobTick();
        if (!(getWorld() instanceof ServerWorld world) || !isAlive()) {
            return;
        }
        ServerPlayerEntity player = findOwner(world);
        if (player == null || player.getWorld() != world || !player.isAlive() || player.isSpectator()) {
            goToShadow();
            return;
        }
        blockThrow.expire(player, world.getTime());
        keepFlightChunkLoaded(world);
        if (tickWorldSlash(world, player)) {
            return;
        }
        double ownerDistance = distanceTo(player);
        if (continueEscape(world)) {
            return;
        }
        Vec3d toOwner = player.getPos().add(0.0, 0.7, 0.0).subtract(getPos());
        boolean waitingAtEntrance = behavior.waitAtEntrance(this, world, player, toOwner);
        if (waitingAtEntrance) {
            trapped = false;
            stalledSamples = 0;
        } else if (age % TRAP_SAMPLE_INTERVAL == 0) {
            checkForTrap(world, player);
            if (continueEscape(world)) {
                return;
            }
        }
        if (!trapped && ownerDistance <= NEAR_OWNER && projectileGuard.guard(this, world, player)) {
            alertUntil = age + 50;
            behavior.interrupt(this, world);
            useWalking(false);
            return;
        }
        if (defendOwner(world, player, ownerDistance)) {
            alertUntil = age + 50;
            behavior.interrupt(this, world);
            return;
        }
        boolean alert = age < alertUntil || player.getRecentDamageSource() != null;
        if (waitingAtEntrance && alert) {
            behavior.interrupt(this, world);
            useWalking(true);
            getNavigation().stop();
            getLookControl().lookAt(player, 55.0f, 45.0f);
            return;
        }
        if (!alert) {
            behavior.explore(this, world, player, waitingAtEntrance);
            return;
        }
        behavior.interrupt(this, world);
        flyTowards(world, player, toOwner, flightStep(toOwner));
    }

    void beginWorldSlash(Vec3d aim) {
        slashAim = aim;
        slashReleaseAge = age + WorldSlash.WINDUP_TICKS;
        dataTracker.set(SLASH_WINDUP, true);
    }

    private boolean tickWorldSlash(ServerWorld world, ServerPlayerEntity player) {
        if (slashAim == null) {
            if (dataTracker.get(SLASH_RELEASE) && age >= slashReleaseAge + WorldSlash.RECOVERY_TICKS) {
                dataTracker.set(SLASH_RELEASE, false);
            }
            return false;
        }
        behavior.interrupt(this, world);
        getNavigation().stop();
        setVelocity(0.0, getVelocity().y, 0.0);
        getLookControl().lookAt(slashAim.x, slashAim.y, slashAim.z, 90.0f, 70.0f);
        if (age >= slashReleaseAge) {
            Vec3d aim = slashAim;
            slashAim = null;
            dataTracker.set(SLASH_WINDUP, false);
            dataTracker.set(SLASH_RELEASE, true);
            WorldSlash.cast(world, player, this, aim);
        }
        return true;
    }

    private ServerPlayerEntity findOwner(ServerWorld world) {
        return owner == null ? null : world.getServer().getPlayerManager().getPlayer(owner);
    }

    CompanionBlockThrow blockThrow() {
        return blockThrow;
    }

    boolean canHitCommandThrow(Entity entity) {
        if (entity == this || !(entity instanceof LivingEntity living) || !living.isAlive()
                || !(getWorld() instanceof ServerWorld world)) {
            return false;
        }
        ServerPlayerEntity playerOwner = findOwner(world);
        if (playerOwner == null || playerOwner == entity || playerOwner.getWorld() != world
                || playerOwner.isTeammate(entity)) {
            return false;
        }
        if (entity instanceof ServerPlayerEntity player) {
            return canThrowAt(playerOwner, player);
        }
        return !(entity instanceof TameableEntity tameable && tameable.isOwner(playerOwner));
    }

    private void flyTowards(ServerWorld world, LivingEntity target, Vec3d offset, Vec3d flight) {
        useWalking(false);
        if (flight.lengthSquared() == 0.0) {
            getNavigation().stop();
            setVelocity(Vec3d.ZERO);
            return;
        }
        if (world.isSpaceEmpty(this, getBoundingBox().stretch(flight))) {
            getNavigation().stop();
            getLookControl().lookAt(target, 55.0f, 35.0f);
            setVelocity(flight);
            return;
        }
        if (age % FOLLOW_SAMPLE_INTERVAL == 0) {
            Vec3d waypoint = getPos().add(offset.normalize().multiply(Math.min(offset.length(), 14.0)));
            getNavigation().startMovingTo(waypoint.x, waypoint.y, waypoint.z, 1.0);
        }
        if (getNavigation().isIdle() && world.isSpaceEmpty(this, getBoundingBox().stretch(0.0, 0.65, 0.0))) {
            setVelocity(0.0, 0.65, 0.0);
        }
    }

    private static Vec3d flightStep(Vec3d toOwner) {
        return flightStep(toOwner, 3.0, 2.05);
    }

    private static Vec3d flightStep(Vec3d offset, double stopDistance, double speedLimit) {
        double distance = offset.length();
        if (distance <= stopDistance) {
            return Vec3d.ZERO;
        }
        return offset.multiply(Math.min((distance - stopDistance) * 0.22, speedLimit) / distance);
    }

    void recordPlayerThreat(ServerPlayerEntity playerOwner, ServerPlayerEntity attacker, float lost) {
        if (!isAlive() || attacker.getWorld() != getWorld() || !canThrowAt(playerOwner, attacker)) {
            return;
        }
        long now = getWorld().getTime();
        playerThreats.compute(attacker.getUuid(), (uuid, previous) -> PlayerThreat.addDamage(previous, lost, now));
    }

    public float limitRetaliation(ServerPlayerEntity target, float healthDamage) {
        PlayerThreat threat = playerThreats.get(target.getUuid());
        return isAlive() && threat != null && threat.retaliating ? Math.min(healthDamage, threat.remaining) : 0.0f;
    }

    public void recordRetaliation(ServerPlayerEntity target, float lost) {
        playerThreats.computeIfPresent(target.getUuid(),
                (uuid, threat) -> threat.retaliating ? threat.subtractDamage(lost) : threat);
        if (!playerThreats.containsKey(target.getUuid()) && getTarget() == target) {
            setTarget(null);
        }
    }

    void forgetPlayer(UUID uuid) {
        playerThreats.remove(uuid);
    }

    private boolean defendOwner(ServerWorld world, ServerPlayerEntity player, double ownerDistance) {
        LivingEntity enemy = getTarget();
        if (trapped) {
            setTarget(null);
            return false;
        }
        boolean directThreat = world.getTime() < directThreatUntil && directAttacker != null
                && canDefendAgainst(world, player, directAttacker);
        if (directThreat) {
            enemy = directAttacker;
        } else if (ownerDistance > DEFENSE_RANGE) {
            setTarget(null);
            return false;
        }
        if (age % TRAP_SAMPLE_INTERVAL == 0) {
            playerThreats.values().removeIf(threat -> threat.isExpired(world.getTime()));
            if (!canDefendAgainst(world, player, enemy)) {
                enemy = findThreat(world, player);
            }
        }
        if (!canDefendAgainst(world, player, enemy)) {
            setTarget(null);
            return false;
        }
        setTarget(enemy);
        useWalking(false);
        getLookControl().lookAt(enemy, 55.0f, 45.0f);
        if (getBoundingBox().expand(1.7, 0.35, 1.7).intersects(enemy.getBoundingBox()) && canSee(enemy)) {
            getNavigation().stop();
            setVelocity(Vec3d.ZERO);
            if (age >= nextMeleeAge) {
                nextMeleeAge = age + MELEE_COOLDOWN_TICKS;
                swingHand(Hand.MAIN_HAND);
                tryAttack(enemy);
            }
        } else {
            Vec3d offset = enemy.getPos().subtract(getPos());
            flyTowards(world, enemy, offset, flightStep(offset, 1.0, 0.9));
        }
        return true;
    }

    private boolean canDefendAgainst(ServerWorld world, ServerPlayerEntity player, LivingEntity enemy) {
        boolean direct = enemy != null && enemy == directAttacker && world.getTime() < directThreatUntil
                && squaredDistanceTo(enemy) <= DEFENSE_RANGE * DEFENSE_RANGE && canHitCommandThrow(enemy);
        if (enemy == null || !enemy.isAlive() || enemy.getWorld() != world
                || (!direct && player.squaredDistanceTo(enemy) > DEFENSE_RANGE * DEFENSE_RANGE) || isTeammate(enemy)) {
            return false;
        }
        if (enemy instanceof ServerPlayerEntity attacker) {
            PlayerThreat threat = playerThreats.get(attacker.getUuid());
            return threat != null && threat.retaliating && canThrowAt(player, attacker);
        }
        return direct || enemy instanceof MobEntity mob && (mob.getTarget() == player || getTarget() == mob);
    }

    private LivingEntity findThreat(ServerWorld world, ServerPlayerEntity player) {
        LivingEntity nearest = null;
        double closest = Double.POSITIVE_INFINITY;
        for (MobEntity mob : world.getEntitiesByClass(MobEntity.class, player.getBoundingBox().expand(DEFENSE_RANGE),
                candidate -> candidate != this && candidate.getTarget() == player
                        && canDefendAgainst(world, player, candidate)
                        && (candidate.squaredDistanceTo(player) <= 16.0
                            || candidate.getVelocity().dotProduct(player.getPos().subtract(candidate.getPos())) > 0.01))) {
            double distance = squaredDistanceTo(mob);
            if (distance < closest) {
                nearest = mob;
                closest = distance;
            }
        }
        for (UUID uuid : playerThreats.keySet()) {
            if (world.getPlayerByUuid(uuid) instanceof ServerPlayerEntity attacker
                    && canDefendAgainst(world, player, attacker) && squaredDistanceTo(attacker) < closest) {
                nearest = attacker;
                closest = squaredDistanceTo(attacker);
            }
        }
        return nearest;
    }

    private void keepFlightChunkLoaded(ServerWorld world) {
        ChunkPos current = getChunkPos();
        if (current.equals(flightTicket) && age % 15 != 0) {
            return;
        }
        world.getChunkManager().addTicket(FOLLOW_TICKET, current, TICKET_RADIUS, getUuid());
        if (flightTicket != null && !current.equals(flightTicket)) {
            world.getChunkManager().removeTicket(FOLLOW_TICKET, flightTicket, TICKET_RADIUS, getUuid());
        }
        flightTicket = current;
    }

    private void checkForTrap(ServerWorld world, ServerPlayerEntity player) {
        Vec3d position = getPos();
        boolean stalled = previousPosition != null && position.squaredDistanceTo(previousPosition) < 0.12;
        previousPosition = position;
        stalledSamples = stalled ? stalledSamples + 1 : 0;
        if (stalledSamples < 2) {
            return;
        }
        if (!trapped) {
            trapped = isBoxedIn(world) && !hasWalkableSideExit(world)
                    && (squaredDistanceTo(player) < 3.75 * 3.75 || !behavior.recheckEntrance(this, world, player));
        }
        if (!trapped) {
            return;
        }

        Vec3d towardsOwner = player.getPos().subtract(position).normalize();
        List<Direction> directions = new ArrayList<>(List.of(Direction.values()));
        directions.sort(Comparator.comparingDouble(side -> -Vec3d.of(side.getVector()).dotProduct(towardsOwner)));
        // A clear exit wins even if it is on the other side of the enclosure.
        for (Direction side : directions) {
            Vec3d travel = Vec3d.of(side.getVector()).multiply(MIN_ESCAPE_DISTANCE);
            if (canStandAtEnd(world, travel)
                    && !world.getBlockCollisions(this, sweptBox(getBoundingBox(), travel)).iterator().hasNext()) {
                startEscape(travel);
                return;
            }
        }
        if (!world.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING)) {
            return;
        }
        for (Direction side : directions) {
            Vec3d exit = Vec3d.of(side.getVector());
            double limit = escapeDistanceLimit(side == Direction.DOWN || side == Direction.UP, getHeight(), getWidth());
            for (double distance = MIN_ESCAPE_DISTANCE; distance <= limit; distance += 0.5) {
                Vec3d travel = exit.multiply(distance);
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

    private boolean hasWalkableSideExit(ServerWorld world) {
        for (Direction side : Direction.Type.HORIZONTAL) {
            Vec3d travel = Vec3d.of(side.getVector()).multiply(4.5);
            if (canStandAtEnd(world, travel)
                    && CompanionBehavior.ownerCanWalkTo(world, getBlockPos(), getBoundingBox().offset(travel))) {
                return true;
            }
        }
        return false;
    }

    private boolean isBoxedIn(ServerWorld world) {
        Box standardBody = getType().getDimensions().getBoxAt(getPos());
        int blockedSides = 0;
        for (Direction side : Direction.Type.HORIZONTAL) {
            if (blockedDirection(world, standardBody, side)) {
                blockedSides++;
            }
        }
        return blockedSides == 4 || (blockedSides >= 3 && blockedDirection(world, standardBody, Direction.UP));
    }

    private boolean blockedDirection(ServerWorld world, Box body, Direction side) {
        double distance = 2.5 + (getWidth() - getType().getDimensions().width) * 0.5;
        Box sample = sweptBox(body, Vec3d.of(side.getVector()).multiply(distance));
        return world.getBlockCollisions(this, sample).iterator().hasNext();
    }

    private static Box sweptBox(Box body, Vec3d travel) {
        return body.contract(COLLISION_EPSILON).stretch(travel);
    }

    private boolean canStandAtEnd(ServerWorld world, Vec3d travel) {
        Box end = getBoundingBox().offset(travel);
        return end.minY >= world.getBottomY() && end.maxY < world.getTopY()
                && world.getWorldBorder().contains(end)
                && !world.getBlockCollisions(this, end.contract(COLLISION_EPSILON)).iterator().hasNext();
    }

    private void startEscape(Vec3d travel) {
        escapeTarget = getPos().add(travel);
        escapeUntil = age + 15 + MathHelper.ceil(travel.length() * 3.0);
    }

    private boolean continueEscape(ServerWorld world) {
        if (escapeTarget == null) {
            return false;
        }
        Vec3d offset = escapeTarget.subtract(getPos());
        double remaining = offset.length();
        if (remaining <= 0.20 || age >= escapeUntil) {
            escapeTarget = null;
            if (remaining <= 0.20) {
                trapped = false;
                stalledSamples = 0;
            }
            return false;
        }
        Vec3d step = offset.multiply(Math.min(remaining, 0.95) / remaining);
        if (world.getBlockCollisions(this, sweptBox(getBoundingBox(), step)).iterator().hasNext()) {
            escapeTarget = null;
            return false;
        }
        getNavigation().stop();
        useWalking(false);
        behavior.interrupt(this, world);
        setVelocity(step);
        return true;
    }

    private boolean breakExitBlocks(ServerWorld world, ServerPlayerEntity player, Vec3d travel) {
        Box corridor = sweptBox(getBoundingBox(), travel);
        List<BlockPos> obstructions = MahoragaTerrain.obstructions(world, this, corridor);
        if (obstructions.stream().anyMatch(pos -> !canBreakExitBlock(world, player, pos, world.getBlockState(pos)))) {
            return false;
        }
        obstructions.sort(Comparator.comparingInt(BlockPos::getY).reversed());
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

    private boolean canBreakExitBlock(ServerWorld world, ServerPlayerEntity player, BlockPos pos, BlockState state) {
        return state.getBlock().asItem() != Items.AIR && MahoragaTerrain.canBreak(world, player, pos, state);
    }

    boolean canThrowAt(ServerPlayerEntity player) {
        if (!(getWorld() instanceof ServerWorld world)) {
            return false;
        }
        ServerPlayerEntity playerOwner = findOwner(world);
        return playerOwner != null && canThrowAt(playerOwner, player);
    }

    static boolean canThrowAt(ServerPlayerEntity playerOwner, ServerPlayerEntity player) {
        return player != playerOwner && player.isAlive() && !player.isSpectator() && !player.isCreative()
                && playerOwner.shouldDamagePlayer(player);
    }

    private void releaseBlocks(ServerWorld world, ServerPlayerEntity playerOwner, List<ItemStack> blocks, Vec3d exit) {
        ServerPlayerEntity target = null;
        double closest = THROW_RANGE * THROW_RANGE;
        for (ServerPlayerEntity player : world.getPlayers()) {
            double distance = squaredDistanceTo(player);
            if (distance <= closest && canThrowAt(playerOwner, player)) {
                target = player;
                closest = distance;
            }
        }
        Vec3d origin = new Vec3d(getX(), getBodyY(0.52), getZ());
        for (ItemStack block : blocks) {
            if (target == null) {
                dropBlock(world, origin, block, exit);
                continue;
            }
            MahoragaThrownBlock projectile = MahoragaRitual.THROWN_BLOCK.create(world);
            if (projectile != null) {
                double dx = target.getX() - origin.x;
                double dz = target.getZ() - origin.z;
                double dy = target.getBodyY(0.52) - origin.y + Math.hypot(dx, dz) * 0.15;
                projectile.setOwner(this);
                projectile.setItem(block);
                projectile.setPosition(origin);
                projectile.setVelocity(dx, dy, dz, 1.55f, 1.0f);
                if (world.spawnEntity(projectile)) {
                    continue;
                }
            }
            dropBlock(world, origin, block, exit);
        }
    }

    private void dropBlock(ServerWorld world, Vec3d origin, ItemStack block, Vec3d exit) {
        ItemEntity dropped = new ItemEntity(world, origin.x, origin.y, origin.z, block,
                exit.x * 0.20, 0.16, exit.z * 0.20);
        dropped.setToDefaultPickupDelay();
        world.spawnEntity(dropped);
    }

    boolean positionNear(ServerWorld world, ServerPlayerEntity player) {
        Direction side = player.getHorizontalFacing().getOpposite();
        for (int i = 0; i < 4; i++, side = side.rotateYClockwise()) {
            BlockPos base = player.getBlockPos().offset(side, 3);
            for (int dy = 0; dy <= 2; dy++) {
                BlockPos feet = base.add(0, dy == 2 ? -1 : dy, 0);
                BlockPos floor = feet.down();
                if (!world.isInBuildLimit(feet) || !world.getWorldBorder().contains(feet)
                        || !world.getBlockState(floor).isSideSolidFullSquare(world, floor, Direction.UP)) {
                    continue;
                }
                Vec3d position = Vec3d.ofBottomCenter(feet);
                var box = getBoundingBox().offset(position.subtract(getPos()));
                if (box.maxY < world.getTopY() && world.getWorldBorder().contains(box)
                        && world.isSpaceEmpty(this, box) && world.getOtherEntities(this, box,
                        entity -> entity.isAlive() && entity.isCollidable()).isEmpty()) {
                    refreshPositionAndAngles(position.x, position.y, position.z, player.getYaw(), 0.0f);
                    return true;
                }
            }
        }
        return false;
    }

    void showSummon() {
        if (getWorld() instanceof ServerWorld world) {
            world.spawnParticles(ParticleTypes.SOUL, getX(), getY() + 0.65, getZ(),
                    30, 0.50, 0.65, 0.50, 0.04);
            world.playSound(null, getX(), getY(), getZ(), SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME,
                    SoundCategory.NEUTRAL, 1.0f, 0.75f);
        }
    }

    void goToShadow() {
        if (!isRemoved() && getWorld() instanceof ServerWorld world) {
            world.spawnParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 0.65, getZ(),
                    26, 0.50, 0.65, 0.50, 0.04);
            discard();
        }
    }

    @Override
    public boolean canUsePortals() {
        return false;
    }

    @Override
    public boolean handleFallDamage(float fallDistance, float damageMultiplier, DamageSource source) {
        return false;
    }

    @Override
    public void remove(RemovalReason reason) {
        if (owner != null && getWorld() instanceof ServerWorld world) {
            blockThrow.cancelIfActive(findOwner(world));
            behavior.interrupt(this, world);
            behavior.dropCarriedItems(this, world);
            if (flightTicket != null) {
                world.getChunkManager().removeTicket(FOLLOW_TICKET, flightTicket, TICKET_RADIUS, getUuid());
                flightTicket = null;
            }
            CompanionShadows.get(world).clearActive(owner, this);
        }
        super.remove(reason);
    }
}
