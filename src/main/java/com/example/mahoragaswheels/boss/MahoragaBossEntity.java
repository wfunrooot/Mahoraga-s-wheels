package com.example.mahoragaswheels.boss;

import com.example.mahoragaswheels.MahoragasWheels;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class MahoragaBossEntity extends Monster implements GrappleHold.Holder {
    private static final float PHASE_TWO_HEALTH = 0.70f;
    private static final float PHASE_THREE_HEALTH = 0.35f;
    private static final int MAX_PROJECTILE_ADAPTATION = 4;
    private static final int PROJECTILE_RESISTANCE_STEP = 15;
    private static final double NAVIGATION_RANGE = 64.0;
    private static final int RETURN_WINDOW_TICKS = 30 * 20;
    private static final double SKY_LEAP_MIN_RISE = 8.0;
    private static final double SKY_LEAP_START_RANGE = 42.0;
    private static final double SKY_LEAP_SPEED = 3.2;
    private static final int SKY_LEAP_WINDUP_TICKS = 10;
    private static final float SKY_FLIGHT_DAMAGE = 30.0f;
    private static final float SKY_GROUND_DAMAGE = 28.0f;
    private static final double WALK_SPEED = 0.35;
    private static final double CHASE_SPEED = 1.65;
    private static final double PURSUIT_JUMP_VELOCITY = 1.20;
    private static final float PROJECTILE_DODGE_CHANCE = 0.15f;
    private static final EntityDataAccessor<Long> DEFEAT_START = SynchedEntityData.defineId(MahoragaBossEntity.class, EntityDataSerializers.LONG);
    public float defeatAge(float delta) {
        long start = entityData.get(DEFEAT_START);
        return start < 0 ? deathTime + delta : Math.max(0, level().getGameTime() - start + delta);
    }
    public static final int SUBMERGED = 58;
    public static final int TROPHY_DROP_TICK = SUBMERGED + 10;
    public static final net.minecraft.resources.ResourceKey<net.minecraft.world.damagesource.DamageType> RAM_IMPACT =
            net.minecraft.resources.ResourceKey.create(Registries.DAMAGE_TYPE, Identifier.fromNamespaceAndPath(MahoragasWheels.MOD_ID, "ram_impact"));
    private static final int SKY_COOLDOWN = 4 * 20;
    private static final double HOSTILE_RADIUS = 18;
    private Vec3 rushPrevious;
    private static final double SLASH_RANGE = 3.6;
    private static final double WIDE_SWEEP_RANGE = 6.5;
    private static final int WIDE_SWEEP_WINDUP = 12;
    private static final double RETALIATION_RANGE = 48.0;
    private static final float WIDE_SWEEP_DAMAGE = 14.0f;
    private static final float MOB_STRIKE_DAMAGE = 48.0f;
    private static final double CROWD_RADIUS = 8.0;
    private static final int CROWD_MINIMUM = 3;
    private long nextCrowdSweep;
    private static final double THRUST_RANGE = 5.2;
    private static final double THROW_RANGE = 20.0;
    private static final double SLAM_RADIUS = 40.0;
    private static final double SLAM_ASCENT_HEIGHT = 20.0;
    private static final double SLAM_ASCENT_SPEED = 1.65;
    private static final double SLAM_TARGET_RANGE = 18.0;
    private static final float SLAM_DIRECT_DAMAGE = 24.0f;
    private static final float SLAM_WAVE_DAMAGE = 18.0f;
    private static final int BLOCK_THROW_WINDUP_TICKS = 9;
    private static final int SLAM_WINDUP_TICKS = 12;
    private static final int SLAM_CHARGE_TICKS = 12;
    private static final double SLAM_DIVE_SPEED = 2.45;
    private static final double RUSH_RANGE = 12.0;
    private static final double RUSH_HIT_RANGE = 2.6;
    private static final double RUSH_SPEED = 1.25;
    private static final int SLASH_WINDUP_TICKS = 7;
    private static final int RUSH_WINDUP_TICKS = 10;
    private static final int THRUST_WINDUP_TICKS = 9;
    private static final int WALL_BREAK_INTERVAL = 4;
    private static final int WALL_BREAK_LIMIT = 16;
    private static final double TARGET_SWITCH_RANGE = 32.0;
    private static final int RUSH_TICKS = 10;
    private static final int SLASH_RECOVERY_TICKS = 20;
    private static final int RUSH_RECOVERY_TICKS = 34;
    private static final String PHASE_TITLE = "boss.mahoragas_wheels.phase";
    private static final EntityDataAccessor<Long> MOTION = SynchedEntityData.defineId(
            MahoragaBossEntity.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<ItemStack> THROW_ITEM = SynchedEntityData.defineId(
            MahoragaBossEntity.class, EntityDataSerializers.ITEM_STACK);
    private static final EntityDataAccessor<Integer> WHEEL_TURNS = SynchedEntityData.defineId(
            MahoragaBossEntity.class, EntityDataSerializers.INT);
    private final MahoragaVisualState visuals = new MahoragaVisualState();
    private static final TagKey<Block> SLAM_BREAKABLE = TagKey.create(
            Registries.BLOCK, Identifier.fromNamespaceAndPath(MahoragasWheels.MOD_ID, "slam_breakable"));

    private static final com.mojang.serialization.Codec<java.util.List<UUID>> ROSTER = net.minecraft.core.UUIDUtil.CODEC.fieldOf("Player").codec().listOf();
    private final ServerBossEvent bossBar = new ServerBossEvent(UUID.randomUUID(),
            Component.translatable(PHASE_TITLE, getDisplayName(), 1), BossEvent.BossBarColor.YELLOW, BossEvent.BossBarOverlay.PROGRESS);
    private final Set<UUID> participants = new HashSet<>();
    private final Set<UUID> fallenParticipants = new HashSet<>();
    private final Set<UUID> contributors = new HashSet<>();
    private long returnUntil;
    private int displayedReturnSeconds;
    private BlockPos altar;
    private long nextAttackTick;
    private long nextThrustTick;
    private long nextThrowTick;
    private long nextSlamTick;
    private long nextWideSweepTick;
    private long nextComboTick;
    private long nextWallBreak;
    private long nextTargetSwitch;
    private UUID focusedPlayer;
    private Mob retaliatingAgainst;
    private long reachAggressorUntil;
    private long clientMotion;
    private long previousMotion;
    private int phase = 1;
    private int projectileAdaptation;
    private Attack attack = Attack.NONE;
    private Attack lastStartedAttack = Attack.NONE;
    private Attack[] comboAttacks;
    private int comboIndex;
    private UUID attackTarget;
    private int attackTicks;
    private Vec3 rushDirection = Vec3.ZERO;
    private Vec3 thrustDirection = Vec3.ZERO;
    private Vec3 sweepDirection = Vec3.ZERO;
    private double slamStartY;
    private Vec3 slamAim;
    private Vec3 lastDivePos;
    private UUID directDiveHit;
    private UUID pursuitTarget;
    private Vec3 lastTargetPosition;
    private long sprintUntil;
    private long nextPursuitJumpTick;
    private boolean pursuitLeap;
    private boolean pendingCrossbar;
    private long nextRam, nextGrab, grabOpportunityUntil, impactUntil;
    private UUID grabOpportunity, ramVictim;
    private Vec3 ramDirection = Vec3.ZERO, ramStart, impactDirection, impactPrevious, pinPosition;
    private static final EntityDataAccessor<Integer> HELD_PLAYER = SynchedEntityData.defineId(
            MahoragaBossEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Long> REACTION = SynchedEntityData.defineId(
            MahoragaBossEntity.class, EntityDataSerializers.LONG);
    private long nextSkyLeapTick;
    private Vec3 lastSkyPosition;

    public enum Motion {
        IDLE, CUT, PIERCE, ARC, THROW, BRACE, RUSH, RISE, CHARGE, DIVE, LEAP, IMPACT, RAM_LOAD, RAM_HIT, REACH, PIN, TOSS,
        STEP_LEFT, STEP_RIGHT, GUARD, PHASE_TWO, PHASE_THREE, STUDY, WATCH, CHEST, HOLD, EAT, PICKUP, EMERGE, HIDE, DIG, CIRCLE;

        private static final Motion[] ALL = values();
        public static Motion of(long stamp) {
            return ALL[(int) (stamp & 255)];
        }

        public static int duration(long stamp) {
            return (int) (stamp >>> 8 & 255);
        }
    }

    private enum Attack {
        NONE, SLASH, WIDE_SWEEP, CROWD_SWEEP, COMBO, RUSH_WINDUP, RUSH, THRUST, BLOCK_THROW,
        SLAM_WINDUP, SLAM_ASCENT, SLAM_CHARGE, SLAM_DIVE, SKY_WINDUP, SKY_LEAP, RAM_WINDUP, RAM, GRAB_CHASE, GRAB_REACH, GRAB_PIN;

        boolean isSlam() {
            return this == SLAM_WINDUP || this == SLAM_ASCENT || this == SLAM_CHARGE || this == SLAM_DIVE;
        }

        boolean isSkyLeap() {
            return this == SKY_WINDUP || this == SKY_LEAP;
        }
    }

    public MahoragaBossEntity(EntityType<? extends MahoragaBossEntity> type, Level world) {
        super(type, world);
        setPersistenceRequired();
    }

    public static AttributeSupplier.Builder createAttributes() {
        return createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 180.0)
                .add(Attributes.ATTACK_DAMAGE, 12.0)
                .add(Attributes.MOVEMENT_SPEED, WALK_SPEED)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.85)
                .add(Attributes.FOLLOW_RANGE, NAVIGATION_RANGE);
    }

    @Override
    protected void defineSynchedData(net.minecraft.network.syncher.SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DEFEAT_START, -1L);
        builder.define(HELD_PLAYER, -1);
        builder.define(REACTION, 0L);
        builder.define(MOTION, 0L);
        builder.define(THROW_ITEM, ItemStack.EMPTY);
        builder.define(WHEEL_TURNS, 0);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> data) {
        super.onSyncedDataUpdated(data);
        if (MOTION.equals(data) && level().isClientSide()) {
            previousMotion = clientMotion;
            clientMotion = motion();
        } else if (WHEEL_TURNS.equals(data) && level().isClientSide()) {
            visuals.updateTurn(getEntityData().get(WHEEL_TURNS), tickCount);
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide()) {
            int held = entityData.get(HELD_PLAYER);
            if (held >= 0 && level().getEntity(held) instanceof GrappleHold grip) grip.mahoragaHold(this);
            Motion pose = Motion.of(motion());
            boolean tuck = pose == Motion.DIVE || pose == Motion.CHARGE && motionElapsed(motion(), 0) >= SLAM_CHARGE_TICKS - 5;
            visuals.tickWings(isNoGravity() && !onGround() && isAlive() && !tuck);
        }
    }

    public float getWheelAngle(float animationAge) {
        return visuals.wheelAngle(animationAge);
    }

    public boolean hasGoldNecklace() {
        // The server publishes one wheel turn for each phase transition.
        return getEntityData().get(WHEEL_TURNS) >= 2;
    }

    public float getWingOpen(float tickDelta) {
        return visuals.wingOpen(tickDelta);
    }

    // One tracked value keeps the pose, its duration and its server start tick atomic for late viewers.
    private void playMotion(Motion pose, int ticks) {
        long stamp = level().getGameTime() << 16 | (long) ticks << 8 | pose.ordinal();
        getEntityData().set(MOTION, stamp);
    }

    public long reaction() { return getEntityData().get(REACTION); }

    private void react(Motion pose, int ticks) {
        getEntityData().set(REACTION, level().getGameTime() << 16 | (long) ticks << 8 | pose.ordinal());
    }

    public long motion() {
        return getEntityData().get(MOTION);
    }

    public long previousMotion() {
        return previousMotion;
    }

    public float motionElapsed(long stamp, float tickDelta) {
        return Math.max(0, (int) level().getGameTime() - (int) (stamp >>> 16) + tickDelta);
    }

    public ItemStack throwItem() {
        return getEntityData().get(THROW_ITEM);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
    }

    void beginBattle(BlockPos altar, List<ServerPlayer> players) {
        this.altar = altar.immutable();
        players.forEach(player -> participants.add(player.getUUID()));
    }

    Set<UUID> remainingParticipants() {
        return Set.copyOf(participants);
    }

    void defeatParticipant(ServerPlayer player) {
        UUID uuid = player.getUUID();
        if (participants.remove(uuid)) {
            fallenParticipants.add(uuid);
            if (altar != null && participants.isEmpty() && level() instanceof ServerLevel world) {
                returnUntil = world.getGameTime() + RETURN_WINDOW_TICKS;
                RitualBattles.get(world).track(world, altar, getUUID(), chunkPosition(), participants, fallenParticipants,
                        returnUntil, true);
                refreshReturnBar(world.getGameTime());
            }
        }
    }

    private void engage(ServerPlayer player) {
        if (!isEligible(player)) {
            return;
        }
        UUID uuid = player.getUUID();
        if (altar == null) {
            participants.add(uuid);
        } else if (canResume(!participants.isEmpty(), returnUntil, level().getGameTime())
                && !RitualBattles.insideReturnRadius(altar, position())
                && fallenParticipants.remove(uuid)) {
            participants.add(uuid);
            clearReturnWindow();
        }
    }

    private void restoreReturningParticipants(ServerLevel world) {
        if (altar == null || !canResume(!participants.isEmpty(), returnUntil, world.getGameTime())) {
            return;
        }
        fallenParticipants.removeIf(uuid -> {
            if (world.getPlayerByUUID(uuid) instanceof ServerPlayer player && isEligible(player)
                    && RitualBattles.insideReturnRadius(altar, player.position())) {
                participants.add(uuid);
                return true;
            }
            return false;
        });
        if (!participants.isEmpty()) {
            clearReturnWindow();
        }
    }

    private static boolean canResume(boolean hasParticipants, long deadline, long now) {
        return hasParticipants || deadline > now;
    }

    private void clearReturnWindow() {
        if (returnUntil != 0L || displayedReturnSeconds != 0) {
            returnUntil = 0L;
            displayedReturnSeconds = 0;
            refreshPhaseBar();
        }
    }

    @Override
    public boolean hurtServer(ServerLevel damageLevel, DamageSource source, float amount) {
        boolean projectile = source.is(DamageTypeTags.IS_PROJECTILE);
        if (projectile && phase < 3 && amount > 0.0f && isAlive() && !isInvulnerableTo(damageLevel, source)
                && level() instanceof ServerLevel world && (onGround() || isInWater())
                && getRandom().nextFloat() < PROJECTILE_DODGE_CHANCE && dodgeProjectile(world, source)) {
            if (source.getEntity() instanceof ServerPlayer player) {
                engage(player);
                noteFlank(player);
            } else {
                rememberAggressor(source);
            }
            return false;
        }
        boolean adapt = projectile && phase == 3 && source.getEntity() instanceof ServerPlayer;
        float before = getHealth();
        if (adapt) {
            if (projectileAdaptation > 0) react(Motion.GUARD, 9);
            amount *= 1.0f - projectileResistance(projectileAdaptation) / 100.0f;
        }
        boolean damaged = super.hurtServer(damageLevel, source, amount);
        if (damaged && source.getEntity() instanceof ServerPlayer player) {
            engage(player);
            noteFlank(player);
            if (getHealth() < before && participants.contains(player.getUUID())) {
                contributors.add(player.getUUID());
            }
        }
        if (damaged) rememberAggressor(source);
        if (adapt && damaged && getHealth() < before && isAlive() && projectileAdaptation < MAX_PROJECTILE_ADAPTATION) {
            projectileAdaptation++;
            refreshPhaseBar();
            playSound(SoundEvents.AMETHYST_BLOCK_RESONATE, 1.0f, 1.1f);
        }
        return damaged;
    }

    private void rememberAggressor(DamageSource source) {
        if (isAlive() && !level().isClientSide() && source.getEntity() instanceof Mob mob
                && mob != this && !isAlliedTo(mob)) {
            retaliatingAgainst = mob;
            reachAggressorUntil = level().getGameTime() + 240;
        }
    }

    private boolean dodgeProjectile(ServerLevel world, DamageSource source) {
        if (source.getDirectEntity() == null) {
            return false;
        }
        Vec3 shot = source.getDirectEntity().getDeltaMovement().multiply(1.0, 0.0, 1.0).normalize();
        if (shot.lengthSqr() < 0.01) {
            shot = getViewVector(1.0f).multiply(1.0, 0.0, 1.0).normalize();
        }
        Vec3 step = new Vec3(-shot.z, 0.0, shot.x).scale(getRandom().nextBoolean() ? 1.35 : -1.35);
        if (step.lengthSqr() < 0.01) {
            return false;
        }
        if (!world.noCollision(this, getBoundingBox().move(step))) {
            step = step.reverse();
            if (!world.noCollision(this, getBoundingBox().move(step))) {
                return false;
            }
        }
        Vec3 before = position();
        move(MoverType.SELF, step);
        if (position().distanceToSqr(before) < 0.25) {
            return false;
        }
        if (attack != Attack.NONE) {
            finishAttack(world.getGameTime(), 10);
        }
        Vec3 forward = Vec3.directionFromRotation(0, getYRot());
        react(step.dot(new Vec3(forward.z, 0, -forward.x)) > 0 ? Motion.STEP_LEFT : Motion.STEP_RIGHT, 9);
        world.sendParticles(ParticleTypes.CLOUD, before.x, before.y + 0.6, before.z,
                16, 0.35, 0.45, 0.35, 0.06);
        playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 0.8f, 1.6f);
        return true;
    }

    private static int projectileResistance(int steps) {
        return Math.clamp(steps, 0, MAX_PROJECTILE_ADAPTATION) * PROJECTILE_RESISTANCE_STEP;
    }

    @Override
    public boolean canTeleport(Level from, Level to) {
        return false;
    }

    @Override
    public boolean causeFallDamage(double fallDistance, float damageMultiplier, DamageSource source) {
        return !pursuitLeap && attack != Attack.SLAM_DIVE && super.causeFallDamage(fallDistance, damageMultiplier, source);
    }

    @Override
    public boolean canBreatheUnderwater() {
        return true;
    }

    @Override
    protected void customServerAiStep(ServerLevel aiLevel) {
        super.customServerAiStep(aiLevel);
        if (!(level() instanceof ServerLevel world) || !isAlive()) {
            return;
        }
        long now = world.getGameTime();
        if (altar != null && !canResume(!participants.isEmpty(), returnUntil, now)) {
            retreatToShadow(world);
            return;
        }
        if (tickCount % 8 == 0) drawHostiles(world);
        checkRamImpact(world, now);
        updatePhase(world, now);
        restoreReturningParticipants(world);
        ServerPlayer target = selectParticipant(world, now);
        if (altar != null) {
            RitualBattles.get(world).track(world, altar, getUUID(), chunkPosition(), participants,
                    fallenParticipants, returnUntil, target != null || returnUntil > now);
        }
        refreshReturnBar(now);
        trackPursuit(target, now);
        if (pursuitLeap && onGround() && getDeltaMovement().y <= 0.0) {
            pursuitLeap = false;
        }
        if (altar != null && participants.isEmpty()) {
            if (attack != Attack.NONE) {
                finishAttack(now, 15);
            }
            setTarget(null);
            retaliatingAgainst = null;
            getNavigation().stop();
            return;
        }
        if (!validAggressor(retaliatingAgainst) || now >= reachAggressorUntil) {
            retaliatingAgainst = null;
        }
        if (attack == Attack.CROWD_SWEEP) {
            if (--attackTicks <= 0) {
                playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 2.2f, 0.55f);
                swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT);
                showSweepArc(world, true);
                for (Mob mob : nearbyAttackers(world, CROWD_RADIUS)) hitMob(mob, WIDE_SWEEP_DAMAGE);
                finishAttack(now, 30);
            }
            return;
        }
        if (attack == Attack.NONE && now >= nextAttackTick) {
            List<Mob> nearby = nearbyAttackers(world, CROWD_RADIUS);
            if (!nearby.isEmpty()) {
                var nearest = nearby.stream().min(Comparator.comparingDouble(this::distanceToSqr)).orElseThrow();
                retaliatingAgainst = nearest;
                reachAggressorUntil = now + 240;
                if (now >= nextCrowdSweep && nearby.size() >= CROWD_MINIMUM) {
                    setTarget(nearest);
                    startAttack(world, nearest, Attack.CROWD_SWEEP, WIDE_SWEEP_WINDUP);
                    nextCrowdSweep = now + 50;
                    return;
                }
            }
        }
        // Keep a committed swing even if another attacker deals damage during its windup.
        if ((attack == Attack.SLASH || attack == Attack.WIDE_SWEEP) && world.getEntity(attackTarget) instanceof Mob locked) {
            setTarget(locked);
            tickAttack(world, now);
            return;
        }
        if (retaliatingAgainst != null && attack == Attack.NONE) {
            setTarget(retaliatingAgainst);
            retaliate(world, retaliatingAgainst, now);
            return;
        }
        if (attack == Attack.NONE && grabOpportunity != null && now >= nextGrab) {
            if (now <= grabOpportunityUntil && world.getPlayerByUUID(grabOpportunity) instanceof ServerPlayer flanker
                    && isActiveParticipant(flanker) && distanceToSqr(flanker) <= 32 * 32 && hasLineOfSight(flanker)) {
                target = flanker;
                focusedPlayer = flanker.getUUID();
                nextTargetSwitch = now + 80;
                nextGrab = now + 250;
                startAttack(world, target, Attack.GRAB_CHASE, 55);
            }
            grabOpportunity = null;
        }
        setTarget(target);
        if (attack.isSlam()) {
            tickSlam(world, now);
            return;
        }
        if (attack.isSkyLeap()) {
            tickSkyLeap(world, now);
            return;
        }
        if (target == null) {
            if (attack != Attack.NONE) {
                finishAttack(now, 15);
            }
            getNavigation().stop();
            return;
        }
        if (attack != Attack.NONE) {
            tickAttack(world, now);
            return;
        }

        getLookControl().setLookAt(target, 35.0f, 35.0f);
        double distance = distanceToSqr(target);
        boolean visible = hasLineOfSight(target);
        if (!visible && distance <= 18.0 * 18.0 && breakPursuitWall(world, target, now)) {
            return;
        }
        if (now >= nextAttackTick && beginSkyLeap(world, target, now)) {
            return;
        }
        if (now >= nextAttackTick && visible) {
            if (onGround() && now >= nextRam && distance >= 49 && distance <= 18 * 18
                    && Math.abs(getY() - target.getY()) < 2.5 && random.nextFloat() < 0.32f) {
                ramDirection = facingTarget(target);
                startAttack(world, target, Attack.RAM_WINDUP, 12);
                nextRam = now + 140;
                return;
            }
            if (prioritizeWideSweep(distance, target.getY() - getY(), now >= nextWideSweepTick)) {
                startAttack(world, target, Attack.WIDE_SWEEP, WIDE_SWEEP_WINDUP);
                nextWideSweepTick = now + 20 * 5;
                return;
            }
            if (phase >= 2 && chooseAdvancedAttack(world, target, distance, now)) {
                return;
            }
            if (phase == 1 && distance <= SLASH_RANGE * SLASH_RANGE) {
                startAttack(world, target, Attack.SLASH, SLASH_WINDUP_TICKS);
                return;
            }
            if (phase == 1 && distance <= RUSH_RANGE * RUSH_RANGE && onGround()) {
                startAttack(world, target, Attack.RUSH_WINDUP, RUSH_WINDUP_TICKS);
                return;
            }
        }
        if (pursueFast(world, target, now)) {
            return;
        }
        if (visible && distance <= SLASH_RANGE * SLASH_RANGE) {
            getNavigation().stop();
        } else if (now % 8 == 0) {
            if (distance <= NAVIGATION_RANGE * NAVIGATION_RANGE) {
                if (!getNavigation().moveTo(target, 1.0) && !visible
                        && Math.abs(target.getY() - getY()) < 4.0) {
                    Vec3 step = facingTarget(target).scale(0.38);
                    setDeltaMovement(step.x, getDeltaMovement().y, step.z);
                }
            } else {
                Vec3 waypoint = position().add(facingTarget(target).scale(12.0));
                getNavigation().moveTo(waypoint.x, waypoint.y, waypoint.z, 1.0);
            }
        }
    }

    private void drawHostiles(ServerLevel world) {
        for (Mob mob : world.getEntitiesOfClass(Mob.class, getBoundingBox().inflate(HOSTILE_RADIUS),
                m -> m instanceof net.minecraft.world.entity.monster.Enemy && !(m instanceof MahoragaBossEntity)
                        && m.isAlive() && !m.isNoAi() && !m.isAlliedTo(this) && distanceToSqr(m) <= HOSTILE_RADIUS * HOSTILE_RADIUS
                        && m.canAttack(this) && m.hasLineOfSight(this))) {
            if (mob.getTarget() != this) mob.setTarget(this);
            var memory = net.minecraft.world.entity.ai.memory.MemoryModuleType.ATTACK_TARGET;
            if (mob.getBrain().checkMemory(memory, net.minecraft.world.entity.ai.memory.MemoryStatus.REGISTERED))
                mob.getBrain().setMemoryWithExpiry(memory, this, 40);
        }
    }

    private boolean validAggressor(Mob mob) {
        return mob != null && mob.isAlive() && mob.level() == level() && !isAlliedTo(mob)
                && distanceToSqr(mob) <= RETALIATION_RANGE * RETALIATION_RANGE;
    }

    private List<Mob> nearbyAttackers(ServerLevel world, double radius) {
        return world.getEntitiesOfClass(Mob.class, getBoundingBox().inflate(radius, 2.5, radius), mob ->
                mob != this && validAggressor(mob) && inSweepRing(mob.position().subtract(position()), radius)
                && fightsBoss(mob) && hasLineOfSight(mob));
    }

    private boolean fightsBoss(Mob mob) {
        return mob == retaliatingAgainst || mob.getTarget() == this || mob.getBrain().isMemoryValue(
                net.minecraft.world.entity.ai.memory.MemoryModuleType.ATTACK_TARGET, this);
    }

    private static boolean inSweepRing(Vec3 offset, double radius) {
        return Math.abs(offset.y) <= 2.5 && offset.horizontalDistanceSqr() <= radius * radius;
    }

    private static float mobStrikeDamage(float maxHealth, float usualDamage) {
        return maxHealth <= 40.0f ? Math.max(MOB_STRIKE_DAMAGE, usualDamage) : usualDamage;
    }

    private void hitMob(Mob mob, float usualDamage) {
        if (mob.hurtOrSimulate(damageSources().mobAttack(this), mobStrikeDamage(mob.getMaxHealth(), usualDamage))) setLastHurtMob(mob);
    }

    private void retaliate(ServerLevel world, Mob mob, long now) {
        getLookControl().setLookAt(mob, 50, 45);
        double distance = distanceToSqr(mob);
        if (hasLineOfSight(mob) && distance <= SLASH_RANGE * SLASH_RANGE) {
            reachAggressorUntil = now + 240;
            getNavigation().stop();
            if (now >= nextAttackTick) startAttack(world, mob, Attack.SLASH, SLASH_WINDUP_TICKS);
        } else if (hasLineOfSight(mob) && now >= nextAttackTick && now >= nextWideSweepTick
                && insideWideSweep(facingTarget(mob), mob.position().subtract(position()))) {
            startAttack(world, mob, Attack.WIDE_SWEEP, WIDE_SWEEP_WINDUP);
            nextWideSweepTick = now + 40;
        } else if (world.getGameTime() % 6 == 0) {
            getNavigation().moveTo(mob, 1.15);
        }
    }

    private boolean breakPursuitWall(ServerLevel world, ServerPlayer target, long now) {
        if (now < nextWallBreak || Math.abs(target.getY() - getY()) >= 4.0
                || !world.getGameRules().get(GameRules.MOB_GRIEFING)) {
            return false;
        }
        nextWallBreak = now + WALL_BREAK_INTERVAL;
        Vec3 forward = facingTarget(target);
        if (forward.lengthSqr() < 1.0e-8) {
            return false;
        }
        double reach = Math.min(2.65, target.position().subtract(position()).horizontalDistance());
        AABB corridor = getBoundingBox().deflate(1.0e-5).expandTowards(forward.scale(reach));
        List<BlockPos> blocks = MahoragaTerrain.obstructions(world, this, corridor);
        Vec3 origin = position();
        blocks.sort(Comparator.comparingDouble(pos -> Vec3.atCenterOf(pos).subtract(origin).dot(forward)));
        int removed = 0;
        for (BlockPos pos : blocks) {
            if (MahoragaTerrain.breakBlock(world, target, pos, true) && ++removed >= WALL_BREAK_LIMIT) {
                break;
            }
        }
        if (removed == 0) {
            return false;
        }
        swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT);
        playMotion(Motion.DIG, 6);
        playSound(SoundEvents.STONE.breakSound().orElseThrow().value(), 1.1f, 0.7f);
        Vec3 step = forward.scale(0.48);
        if (!world.getBlockCollisions(this, getBoundingBox().deflate(1.0e-5).expandTowards(step)).iterator().hasNext()) {
            getNavigation().stop();
            setDeltaMovement(step.x, getDeltaMovement().y, step.z);
        }
        return true;
    }

    private ServerPlayer selectParticipant(ServerLevel world, long now) {
        ServerPlayer current = focusedPlayer != null
                && world.getPlayerByUUID(focusedPlayer) instanceof ServerPlayer player
                && isActiveParticipant(player) ? player : null;
        if (current == null) {
            current = nearestParticipant(world);
        } else if (attack != Attack.NONE || now < nextTargetSwitch) {
            return current;
        } else {
            ServerPlayer old = current;
            List<ServerPlayer> alternatives = world.getPlayers(player -> player != old
                    && isActiveParticipant(player) && distanceToSqr(player) <= TARGET_SWITCH_RANGE * TARGET_SWITCH_RANGE);
            if (!alternatives.isEmpty()) {
                current = alternatives.get(getRandom().nextInt(alternatives.size()));
            }
        }
        focusedPlayer = current == null ? null : current.getUUID();
        nextTargetSwitch = now + 80 + getRandom().nextInt(81);
        return current;
    }

    private static boolean prioritizeWideSweep(double distanceSquared, double dy, boolean ready) {
        double horizontalSquared = distanceSquared - dy * dy;
        return ready && distanceSquared > SLASH_RANGE * SLASH_RANGE
                && Math.abs(dy) <= 2.5 && horizontalSquared <= WIDE_SWEEP_RANGE * WIDE_SWEEP_RANGE;
    }

    private void trackPursuit(ServerPlayer target, long now) {
        if (target == null) {
            pursuitTarget = null;
            lastTargetPosition = null;
            sprintUntil = 0;
            return;
        }
        Vec3 current = target.position();
        if (!target.getUUID().equals(pursuitTarget)) {
            pursuitTarget = target.getUUID();
            sprintUntil = 0;
        } else {
            Vec3 outward = current.subtract(position()).multiply(1.0, 0.0, 1.0).normalize();
            if (current.subtract(lastTargetPosition).dot(outward) > 0.16) {
                sprintUntil = now + 12;
            }
        }
        if (target.isFallFlying()) {
            sprintUntil = now + 12;
        }
        lastTargetPosition = current;
    }

    private boolean pursueFast(ServerLevel world, ServerPlayer target, long now) {
        Vec3 delta = target.position().subtract(position());
        Vec3 horizontal = delta.multiply(1.0, 0.0, 1.0);
        double distance = horizontal.length();
        Vec3 direction = horizontal.normalize();
        boolean fleeing = now < sprintUntil || distance >= 24.0;
        if (isInWater() && delta.lengthSqr() > 5.0 * 5.0 && (distance >= 24.0 || hasLineOfSight(target))) {
            Vec3 swim = delta.normalize().scale(Math.min(CHASE_SPEED, delta.length() - 3.0));
            if (world.noCollision(this, getBoundingBox().move(swim))) {
                getNavigation().stop();
                setDeltaMovement(swim);
                return true;
            }
        }
        if (onGround() && !isInWater() && now >= nextPursuitJumpTick && distance <= 18.0
                && (delta.y > 2.8 || fleeing && horizontalCollision)
                && world.noCollision(this, getBoundingBox().move(0, PURSUIT_JUMP_VELOCITY, 0))) {
            getNavigation().stop();
            pursuitLeap = true;
            nextPursuitJumpTick = now + 30;
            double push = Math.min(1.0, distance * 0.22);
            setDeltaMovement(direction.x * push, PURSUIT_JUMP_VELOCITY, direction.z * push);
            return true;
        }
        if (pursuitLeap && !onGround()) {
            getNavigation().stop();
            double steer = Math.min(fleeing ? 1.0 : 0.75, Math.max(0.0, distance - 1.8) * 0.22);
            setDeltaMovement(direction.x * steer, getDeltaMovement().y, direction.z * steer);
            return true;
        }
        if (fleeing && distance >= 10.0 && onGround() && !isInWater()
                && (distance >= 24.0 || hasLineOfSight(target))) {
            Vec3 sprint = direction.scale(CHASE_SPEED);
            if (world.noCollision(this, getBoundingBox().move(sprint))) {
                getNavigation().stop();
                setDeltaMovement(sprint.x, getDeltaMovement().y, sprint.z);
                return true;
            }
        }
        return false;
    }

    private void updatePhase(ServerLevel world, long now) {
        float percent = getHealth() / getMaxHealth();
        bossBar.setProgress(percent);
        int nextPhase = phaseAtHealth(phase, percent);
        if (nextPhase == phase) {
            return;
        }
        if (phase == 1) {
            nextThrowTick = now + 30;
            nextSlamTick = now + 85;
        }
        phase = nextPhase;
        react(phase == 2 ? Motion.PHASE_TWO : Motion.PHASE_THREE, 26);
        getEntityData().set(WHEEL_TURNS, phase - 1);
        if (phase == 3) {
            nextComboTick = now + 15;
        }
        refreshPhaseBar();
        world.playSound(null, getX(), getY(), getZ(), SoundEvents.WARDEN_ROAR,
                SoundSource.HOSTILE, 1.4f, phase == 3 ? 0.8f : 1.15f);
        world.sendParticles(phase == 3 ? ParticleTypes.FLAME : ParticleTypes.SOUL_FIRE_FLAME,
                getX(), getY() + 1.7, getZ(), 36, 0.55, 0.8, 0.55, 0.05);
    }

    private static int phaseAtHealth(int current, float fraction) {
        if (fraction <= PHASE_THREE_HEALTH) {
            return 3;
        }
        return fraction <= PHASE_TWO_HEALTH ? Math.max(current, 2) : current;
    }

    private void refreshPhaseBar() {
        var title = Component.translatable(PHASE_TITLE, getDisplayName(), phase);
        if (projectileAdaptation > 0) {
            title.append(Component.translatable("boss.mahoragas_wheels.projectile_resistance",
                    projectileResistance(projectileAdaptation) + "%"));
        }
        if (displayedReturnSeconds > 0) {
            title.append(Component.translatable("boss.mahoragas_wheels.return_window", displayedReturnSeconds));
        }
        bossBar.setName(title);
        bossBar.setColor(phase == 3 ? BossEvent.BossBarColor.RED : phase == 2 ? BossEvent.BossBarColor.PURPLE : BossEvent.BossBarColor.YELLOW);
    }

    private void refreshReturnBar(long now) {
        int seconds = returnUntil > now ? (int) ((returnUntil - now + 19L) / 20L) : 0;
        if (seconds != displayedReturnSeconds) {
            displayedReturnSeconds = seconds;
            refreshPhaseBar();
        }
    }

    private boolean chooseAdvancedAttack(ServerLevel world, ServerPlayer target, double distance, long now) {
        List<Attack> available = new ArrayList<>(7);
        if (distance <= SLASH_RANGE * SLASH_RANGE) {
            available.add(Attack.SLASH);
        }
        if (distance >= 2.8 * 2.8 && distance <= RUSH_RANGE * RUSH_RANGE && onGround()) {
            available.add(Attack.RUSH_WINDUP);
        }
        if (now >= nextThrustTick && distance <= THRUST_RANGE * THRUST_RANGE) {
            available.add(Attack.THRUST);
        }
        if (now >= nextWideSweepTick && distance <= WIDE_SWEEP_RANGE * WIDE_SWEEP_RANGE) {
            available.add(Attack.WIDE_SWEEP);
        }
        if (phase == 3 && now >= nextComboTick && distance <= SLASH_RANGE * SLASH_RANGE) {
            available.add(Attack.COMBO);
        }
        if (now >= nextThrowTick && distance >= 5.0 * 5.0 && distance <= THROW_RANGE * THROW_RANGE) {
            available.add(Attack.BLOCK_THROW);
        }
        if (now >= nextSlamTick && distance <= SLAM_TARGET_RANGE * SLAM_TARGET_RANGE && canBeginSlam(world)) {
            available.add(Attack.SLAM_WINDUP);
        }
        if (available.isEmpty()) {
            return false;
        }

        Attack selected = rollAttack(available, lastStartedAttack, getRandom());
        if (selected == Attack.SLAM_WINDUP) {
            List<ServerPlayer> candidates = world.getPlayers(player -> isActiveParticipant(player)
                    && distanceToSqr(player) <= SLAM_TARGET_RANGE * SLAM_TARGET_RANGE && hasLineOfSight(player));
            ServerPlayer diveTarget = candidates.isEmpty() ? target
                    : candidates.get(getRandom().nextInt(candidates.size()));
            startAttack(world, diveTarget, selected, SLAM_WINDUP_TICKS);
            nextSlamTick = now + 20 * 16;
            world.playSound(null, getX(), getY(), getZ(), SoundEvents.BEACON_POWER_SELECT,
                    SoundSource.HOSTILE, 3.0f, 0.65f);
        } else if (selected == Attack.BLOCK_THROW) {
            startAttack(world, target, selected, BLOCK_THROW_WINDUP_TICKS);
            nextThrowTick = now + 20 * 6;
        } else if (selected == Attack.THRUST) {
            startAttack(world, target, selected, THRUST_WINDUP_TICKS);
            nextThrustTick = now + 20 * 4;
        } else if (selected == Attack.WIDE_SWEEP) {
            startAttack(world, target, selected, WIDE_SWEEP_WINDUP);
            nextWideSweepTick = now + 20 * 5;
        } else if (selected == Attack.COMBO) {
            comboAttacks = comboOrder(getRandom().nextInt(3));
            comboIndex = 0;
            nextComboTick = now + 20 * 8;
            startComboStrike(world, target);
        } else {
            startAttack(world, target, selected, selected == Attack.SLASH ? SLASH_WINDUP_TICKS : RUSH_WINDUP_TICKS);
        }
        return true;
    }

    private static Attack[] comboOrder(int choice) {
        return switch (choice) {
            case 0 -> new Attack[] {Attack.SLASH, Attack.THRUST, Attack.WIDE_SWEEP};
            case 1 -> new Attack[] {Attack.THRUST, Attack.WIDE_SWEEP, Attack.SLASH};
            default -> new Attack[] {Attack.WIDE_SWEEP, Attack.SLASH, Attack.THRUST};
        };
    }

    private void startComboStrike(ServerLevel world, ServerPlayer target) {
        Attack strike = comboAttacks[comboIndex];
        int windup = strike == Attack.WIDE_SWEEP ? 9 : strike == Attack.THRUST ? 8 : SLASH_WINDUP_TICKS;
        startAttack(world, target, strike, windup);
    }

    private void finishMeleeStrike(ServerLevel world, long now, int cooldown) {
        if (comboAttacks != null && getTarget() instanceof ServerPlayer target
                && isActiveParticipant(target) && hasLineOfSight(target)) {
            Vec3 offset = target.position().subtract(position());
            while (++comboIndex < comboAttacks.length) {
                Attack next = comboAttacks[comboIndex];
                boolean canReach = next == Attack.WIDE_SWEEP
                        ? insideWideSweep(facingTarget(target), offset)
                        : offset.lengthSqr() <= (next == Attack.SLASH
                            ? SLASH_RANGE * SLASH_RANGE : THRUST_RANGE * THRUST_RANGE);
                if (canReach) {
                    // Let the hit finish on screen before the next windup starts.
                    attack = Attack.COMBO;
                    attackTicks = 3;
                    return;
                }
            }
        }
        finishAttack(now, cooldown);
    }

    private static Attack rollAttack(List<Attack> available, Attack lastAttack, RandomSource random) {
        if (available.size() > 1) {
            available.remove(lastAttack);
        }
        return available.get(random.nextInt(available.size()));
    }

    private boolean canBeginSlam(ServerLevel world) {
        return onGround() && !isInWater() && !isInLava()
                && getBoundingBox().maxY + SLAM_ASCENT_HEIGHT < world.getMaxY()
                && world.noCollision(this, getBoundingBox().expandTowards(0.0, SLAM_ASCENT_HEIGHT, 0.0));
    }

    private ServerPlayer nearestParticipant(ServerLevel world) {
        ServerPlayer nearest = null;
        double nearestDistance = Double.POSITIVE_INFINITY;
        for (UUID uuid : participants) {
            Player player = world.getPlayerByUUID(uuid);
            if (player instanceof ServerPlayer serverPlayer && isEligible(serverPlayer)) {
                double distance = distanceToSqr(serverPlayer);
                if (distance < nearestDistance) {
                    nearest = serverPlayer;
                    nearestDistance = distance;
                }
            }
        }
        return nearest;
    }

    private boolean isEligible(ServerPlayer player) {
        return player.isAlive() && !player.isSpectator() && !player.isCreative()
                && player.level() == level();
    }

    boolean isActiveParticipant(ServerPlayer player) {
        return isAlive() && isEligible(player) && participants.contains(player.getUUID());
    }

    private void retreatToShadow(ServerLevel world) {
        world.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 0.8, getZ(),
                40, 0.65, 0.8, 0.65, 0.06);
        world.playSound(null, getX(), getY(), getZ(), SoundEvents.SOUL_SAND.breakSound().orElseThrow().value(),
                SoundSource.HOSTILE, 1.5f, 0.6f);
        discard();
    }

    private void startAttack(ServerLevel world, LivingEntity target, Attack type, int windupTicks) {
        getNavigation().stop();
        attackTarget = target.getUUID();
        attack = type;
        lastStartedAttack = type;
        attackTicks = windupTicks;
        Motion pose = switch (type) {
            case SLASH -> Motion.CUT;
            case THRUST -> Motion.PIERCE;
            case WIDE_SWEEP -> Motion.ARC;
            case CROWD_SWEEP -> Motion.CIRCLE;
            case BLOCK_THROW -> Motion.THROW;
            case RAM_WINDUP -> Motion.RAM_LOAD;
            case GRAB_CHASE -> Motion.IDLE;
            default -> Motion.BRACE;
        };
        playMotion(pose, windupTicks);
        faceAttackDirection(target);
        getLookControl().setLookAt(target, 45.0f, 45.0f);
        playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.0f, type == Attack.SLASH ? 1.1f : 0.65f);
        world.sendParticles(ParticleTypes.SOUL, getX(), getY() + 1.8, getZ(),
                type == Attack.SLASH ? 5 : 14, 0.42, 0.45, 0.42, 0.025);
        if (type == Attack.THRUST) {
            thrustDirection = facingTarget(target);
            for (int step = 1; step <= 5; step++) {
                Vec3 point = position().add(thrustDirection.scale(step)).add(0.0, 1.4, 0.0);
                world.sendParticles(ParticleTypes.END_ROD, point.x, point.y, point.z, 1, 0, 0, 0, 0);
            }
        } else if (type == Attack.WIDE_SWEEP || type == Attack.CROWD_SWEEP) {
            sweepDirection = facingTarget(target);
            showSweepArc(world, false);
        } else if (type == Attack.BLOCK_THROW) {
            BlockPos pos = blockPosition().below();
            BlockState ground = world.getBlockState(pos);
            boolean usable = ground.isCollisionShapeFullBlock(world, pos) && !ground.hasBlockEntity()
                    && ground.getDestroySpeed(world, pos) >= 0 && ground.getBlock().asItem() != Items.AIR;
            getEntityData().set(THROW_ITEM, new ItemStack(usable ? ground.getBlock().asItem() : Items.COBBLESTONE));
            world.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground),
                    getX(), getY() + 0.9, getZ(), 16, 0.40, 0.35, 0.40, 0.10);
            playSound(SoundEvents.STONE.placeSound().orElseThrow().value(), 1.2f, 0.65f);
        }
    }

    private void faceAttackDirection(LivingEntity target) {
        Vec3 forward = facingTarget(target);
        float yaw = (float) Math.toDegrees(Math.atan2(-forward.x, forward.z));
        setYRot(yaw);
        setYBodyRot(yaw);
    }

    private Vec3 facingTarget(LivingEntity target) {
        Vec3 direction = target.position().subtract(position()).multiply(1.0, 0.0, 1.0).normalize();
        return direction.lengthSqr() > 0.0 ? direction : getViewVector(1.0f).multiply(1.0, 0.0, 1.0).normalize();
    }

    private void tickAttack(ServerLevel world, long now) {
        var entity = world.getEntity(attackTarget);
        if (!(entity instanceof LivingEntity target) || !(target instanceof ServerPlayer player
                ? isActiveParticipant(player) : target instanceof Mob mob && validAggressor(mob))) {
            finishAttack(now, 15);
            return;
        }
        if (target instanceof ServerPlayer victim && tickSpecial(world, victim, now)) return;
        if (attack == Attack.RUSH) {
            tickRush(target, now);
            return;
        }

        if (attack == Attack.BLOCK_THROW) faceAttackDirection(target);
        if (attack != Attack.THRUST && attack != Attack.WIDE_SWEEP) {
            getLookControl().setLookAt(target, 45.0f, 45.0f);
        }
        if (--attackTicks > 0) {
            return;
        }
        if (attack == Attack.COMBO && target instanceof ServerPlayer participant) {
            startComboStrike(world, participant);
        } else if (attack == Attack.SLASH) {
            swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT);
            playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.2f, 0.65f);
            Vec3 forward = target.position().subtract(position()).multiply(1.0, 0.0, 1.0).normalize();
            world.sendParticles(ParticleTypes.SWEEP_ATTACK, getX() + forward.x * 1.25, getY() + 1.35,
                    getZ() + forward.z * 1.25, 1, 0.0, 0.0, 0.0, 0.0);
            if (distanceToSqr(target) <= SLASH_RANGE * SLASH_RANGE && hasLineOfSight(target)) {
                if (target instanceof Mob mob) hitMob(mob, (float)getAttributeValue(Attributes.ATTACK_DAMAGE));
                else doHurtTarget((ServerLevel) level(), target);
            }
            finishMeleeStrike(world, now, SLASH_RECOVERY_TICKS);
        } else if (attack == Attack.THRUST) {
            thrust(world, target);
            finishMeleeStrike(world, now, 23);
        } else if (attack == Attack.WIDE_SWEEP) {
            wideSweep(world, now);
            finishMeleeStrike(world, now, 30);
        } else if (attack == Attack.BLOCK_THROW) {
            throwBlock(world, target);
            finishAttack(now, 28);
        } else if (attack == Attack.RUSH_WINDUP && distanceToSqr(target) <= RUSH_RANGE * RUSH_RANGE && hasLineOfSight(target)) {
            rushDirection = target.position().subtract(position()).multiply(1.0, 0.0, 1.0).normalize();
            attack = Attack.RUSH;
            playMotion(Motion.RUSH, RUSH_TICKS);
            attackTicks = RUSH_TICKS;
            playSound(SoundEvents.IRON_GOLEM_ATTACK, 1.1f, 0.7f);
            tickRush(target, now);
        } else {
            finishAttack(now, 16);
        }
    }

    private void wideSweep(ServerLevel world, long now) {
        playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 2.1f, 0.45f);
        showSweepArc(world, true);
        for (Mob mob : nearbyAttackers(world, WIDE_SWEEP_RANGE)) {
            if (insideWideSweep(sweepDirection, mob.position().subtract(position()))) hitMob(mob, WIDE_SWEEP_DAMAGE);
        }
        for (ServerPlayer player : world.getPlayers(player -> isActiveParticipant(player)
                && insideWideSweep(sweepDirection, player.position().subtract(position())) && hasLineOfSight(player))) {
            player.hurtOrSimulate(damageSources().mobAttack(this), WIDE_SWEEP_DAMAGE);
        }
    }

    private void showSweepArc(ServerLevel world, boolean strike) {
        boolean circle = attack == Attack.CROWD_SWEEP;
        int first = circle ? -12 : -6, last = circle ? 11 : 6;
        double radius = circle ? CROWD_RADIUS : WIDE_SWEEP_RANGE;
        for (int i = first; i <= last; i++) {
            Vec3 edge = position().add(sweepDirection.yRot(i * (float) Math.PI / 12.0f)
                    .scale(radius * (strike ? 0.83 : 0.98)));
            world.sendParticles(strike ? ParticleTypes.SWEEP_ATTACK : ParticleTypes.END_ROD,
                    edge.x, edge.y + (strike ? 1.25 : 0.15), edge.z, 1, 0, 0, 0, 0);
        }
    }

    private static boolean insideWideSweep(Vec3 forward, Vec3 offset) {
        Vec3 horizontal = offset.multiply(1.0, 0.0, 1.0);
        return Math.abs(offset.y) <= 2.5 && horizontal.lengthSqr() <= WIDE_SWEEP_RANGE * WIDE_SWEEP_RANGE
                && horizontal.dot(forward) >= 0.0;
    }

    private void thrust(ServerLevel world, LivingEntity target) {
        swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT);
        playSound(SoundEvents.PLAYER_ATTACK_STRONG, 1.2f, 0.65f);
        for (int step = 1; step <= 7; step++) {
            Vec3 point = position().add(thrustDirection.scale(step * 0.7)).add(0.0, 1.4, 0.0);
            world.sendParticles(ParticleTypes.CRIT, point.x, point.y, point.z, 3, 0.13, 0.10, 0.13, 0.02);
        }
        Vec3 relative = target.position().subtract(position());
        Vec3 horizontal = relative.multiply(1.0, 0.0, 1.0);
        double forward = horizontal.dot(thrustDirection);
        double sideways = horizontal.subtract(thrustDirection.scale(forward)).lengthSqr();
        if (forward > 0.0 && forward <= THRUST_RANGE && sideways <= 0.95 * 0.95
                && Math.abs(relative.y) <= 2.5 && hasLineOfSight(target)) {
            target.hurtOrSimulate(damageSources().mobAttack(this), 15.0f);
        }
    }

    private void throwBlock(ServerLevel world, LivingEntity target) {
        if (distanceToSqr(target) > THROW_RANGE * THROW_RANGE || !hasLineOfSight(target)) {
            return;
        }
        Vec3 forward = facingTarget(target);
        Vec3 left = new Vec3(forward.z, 0, -forward.x);
        // Left-hand release position for the boss at its 1.4 model scale.
        Vec3 origin = position().add(forward.scale(1.93)).add(left.scale(-0.24)).add(0.0, 1.92, 0.0);
        double dx = target.getX() - origin.x;
        double dz = target.getZ() - origin.z;
        double dy = target.getY(0.55) - origin.y + Math.hypot(dx, dz) * 0.16;
        int wing = phase == 3 ? 1 : 0;
        boolean spawned = false;
        for (int i = -wing; i <= wing; i++) {
            MahoragaThrownBlock projectile = MahoragaRitual.THROWN_BLOCK.create(world, net.minecraft.world.entity.EntitySpawnReason.TRIGGERED);
            if (projectile == null) {
                continue;
            }
            projectile.setItem(throwItem().copy());
            projectile.setOwner(this);
            projectile.setPos(origin);
            Vec3 aim = new Vec3(dx, dy, dz).yRot(i * 0.19f);
            projectile.shoot(aim.x, aim.y, aim.z, 1.55f, 0.0f);
            spawned |= world.addFreshEntity(projectile);
        }
        if (spawned) {
            swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT);
            playSound(SoundEvents.IRON_GOLEM_ATTACK, 1.2f, 0.60f);
        }
    }

    private void tickSlam(ServerLevel world, long now) {
        if (attack == Attack.SLAM_WINDUP) {
            if (--attackTicks <= 0) {
                if (slamTarget(world) == null || !canBeginSlam(world)) {
                    finishAttack(now, 25);
                    return;
                }
                slamStartY = getY();
                attack = Attack.SLAM_ASCENT;
                attackTicks = 28;
                playMotion(Motion.RISE, 28);
                directDiveHit = null;
                setNoGravity(true);
                setDeltaMovement(0.0, SLAM_ASCENT_SPEED, 0.0);
            }
            return;
        }
        if (attack == Attack.SLAM_ASCENT) {
            double remaining = slamStartY + SLAM_ASCENT_HEIGHT - getY();
            if (remaining <= 0.1) {
                attack = Attack.SLAM_CHARGE;
                attackTicks = SLAM_CHARGE_TICKS;
                playMotion(Motion.CHARGE, SLAM_CHARGE_TICKS);
                setDeltaMovement(Vec3.ZERO);
                world.playSound(null, getX(), getY(), getZ(), SoundEvents.WARDEN_SONIC_CHARGE,
                        SoundSource.HOSTILE, 2.5f, 0.85f);
            } else if (--attackTicks <= 0 || verticalCollision && attackTicks < 26) {
                finishAttack(now, 25);
            } else {
                setDeltaMovement(0.0, Math.min(SLAM_ASCENT_SPEED, remaining), 0.0);
            }
            return;
        }
        if (attack == Attack.SLAM_CHARGE) {
            ServerPlayer target = slamTarget(world);
            if (target == null) {
                finishAttack(now, 25);
                return;
            }
            getLookControl().setLookAt(target, 45.0f, 45.0f);
            if (attackTicks % 4 == 0) {
                world.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, getX(), getY() + 1.6, getZ(),
                        20, 0.75, 0.75, 0.75, 0.04);
                world.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, target.getX(), target.getY() + 0.2,
                        target.getZ(), 10, 0.65, 0.25, 0.65, 0.02);
            }
            setDeltaMovement(Vec3.ZERO);
            if (--attackTicks <= 0) {
                // Take one snapshot of the aim point so a player can dodge after the dive begins.
                double dx = target.getX() - getX();
                double dz = target.getZ() - getZ();
                if (dx * dx + dz * dz > SLAM_RADIUS * SLAM_RADIUS) {
                    finishAttack(now, 25);
                    return;
                }
                slamAim = new Vec3(target.getX(), Math.min(target.getY(), getY() - 1.0), target.getZ());
                lastDivePos = position();
                attack = Attack.SLAM_DIVE;
                attackTicks = 35;
                playMotion(Motion.DIVE, 35);
                setDeltaMovement(diveVelocity(position(), slamAim));
            }
            return;
        }
        Vec3 position = position();
        if (directDiveHit == null) {
            checkDirectDiveHit(world, lastDivePos, position);
        }
        lastDivePos = position;
        if (onGround()) {
            slamImpact(world);
            finishAttack(now, 46);
            playMotion(Motion.IMPACT, 8);
        } else if (--attackTicks <= 0) {
            finishAttack(now, 25);
        } else {
            if (horizontalCollision) {
                slamAim = new Vec3(position.x, slamAim.y, position.z);
            }
            setDeltaMovement(diveVelocity(position, slamAim));
        }
    }

    private boolean beginSkyLeap(ServerLevel world, ServerPlayer target, long now) {
        Vec3 delta = target.position().subtract(position());
        double horizontalSquared = delta.x * delta.x + delta.z * delta.z;
        if (now < nextSkyLeapTick || delta.y < SKY_LEAP_MIN_RISE
                || horizontalSquared > SKY_LEAP_START_RANGE * SKY_LEAP_START_RANGE || !canLaunchSkyLeap(world)) {
            return false;
        }
        startAttack(world, target, Attack.SKY_WINDUP, SKY_LEAP_WINDUP_TICKS);
        nextSkyLeapTick = now + SKY_COOLDOWN;
        world.playSound(null, getX(), getY(), getZ(), SoundEvents.WARDEN_SONIC_CHARGE,
                SoundSource.HOSTILE, 2.2f, 1.3f);
        return true;
    }

    private boolean canLaunchSkyLeap(ServerLevel world) {
        return (onGround() || isInWater()) && !isInLava()
                && world.noCollision(this, getBoundingBox().expandTowards(0.0, 2.6, 0.0));
    }

    private void tickSkyLeap(ServerLevel world, long now) {
        Player player = world.getPlayerByUUID(attackTarget);
        if (!(player instanceof ServerPlayer target) || !isActiveParticipant(target)) {
            finishAttack(now, 20);
            return;
        }
        getLookControl().setLookAt(target, 55.0f, 55.0f);
        if (attack == Attack.SKY_WINDUP) {
            if (attackTicks % 4 == 0) {
                world.sendParticles(ParticleTypes.CLOUD, getX(), getY() + 0.35, getZ(),
                        12, 0.65, 0.2, 0.65, 0.05);
            }
            if (--attackTicks > 0) {
                return;
            }
            if (target.getY() - getY() < SKY_LEAP_MIN_RISE / 2 || !canLaunchSkyLeap(world)) {
                finishAttack(now, 15);
                return;
            }
            attack = Attack.SKY_LEAP;
            attackTicks = Math.clamp(28 + (int) Math.ceil((target.getY() - getY()) / 2.6), 32, 110);
            playMotion(Motion.LEAP, attackTicks);
            lastSkyPosition = position();
            pursuitLeap = true;
            setNoGravity(true);
            setDeltaMovement(skyLeapVelocity(position(), skyAim(target), target.isFallFlying(), false));
            world.playSound(null, getX(), getY(), getZ(), SoundEvents.IRON_GOLEM_ATTACK,
                    SoundSource.HOSTILE, 2.0f, 1.1f);
            return;
        }

        Vec3 current = position();
        boolean contact = getBoundingBox().inflate(0.45, 0.30, 0.45).intersects(target.getBoundingBox())
                || touchesDive(target.getBoundingBox(), lastSkyPosition.add(0, 1.0, 0), current.add(0, 1.0, 0));
        if (contact && hasLineOfSight(target)) {
            hitHighTarget(world, target);
            finishAttack(now, 34);
            return;
        }
        if (--attackTicks <= 0 || current.y > world.getMaxY() + 90.0) {
            finishAttack(now, 24);
            return;
        }
        if (attackTicks % 3 == 0) {
            world.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, current.x, current.y + 0.7, current.z,
                    7, 0.34, 0.34, 0.34, 0.02);
        }
        lastSkyPosition = current;
        setDeltaMovement(skyLeapVelocity(current, skyAim(target), target.isFallFlying(), verticalCollision));
    }

    private static Vec3 skyAim(ServerPlayer target) {
        return target.isFallFlying() ? new Vec3(target.getX(), target.getY(0.5), target.getZ())
                : target.position().add(0.0, 0.7, 0.0);
    }

    private static Vec3 skyLeapVelocity(Vec3 origin, Vec3 aim, boolean flying, boolean ceilingHit) {
        Vec3 offset = aim.subtract(origin);
        if (!flying && offset.y > -0.55) {
            Vec3 horizontal = offset.multiply(1.0, 0.0, 1.0);
            if (ceilingHit) {
                Vec3 away = horizontal.lengthSqr() < 0.25 ? new Vec3(1.0, 0.0, 0.0)
                        : horizontal.normalize().reverse();
                return away.scale(1.9).add(0.0, 0.45, 0.0);
            }
            double approach = Math.clamp((horizontal.length() - 6.0) * 0.35, 0.0, 1.6);
            return horizontal.normalize().scale(approach).add(0.0, 2.65, 0.0);
        }
        return offset.normalize().scale(Math.min(SKY_LEAP_SPEED, offset.length()));
    }

    private void hitHighTarget(ServerLevel world, ServerPlayer target) {
        boolean gliding = target.isFallFlying();
        swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT);
        world.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.PLAYER_ATTACK_STRONG,
                SoundSource.HOSTILE, 2.2f, 0.45f);
        world.sendParticles(ParticleTypes.CRIT, target.getX(), target.getY(0.5), target.getZ(),
                24, 0.45, 0.45, 0.45, 0.14);
        boolean damage = target.hurtOrSimulate(damageSources().mobAttack(this), gliding ? SKY_FLIGHT_DAMAGE : SKY_GROUND_DAMAGE);
        if (gliding && damage && target.isAlive()) {
            RitualBattles.get(world).pinFlight(world, target, getUUID());
        }
    }

    private ServerPlayer slamTarget(ServerLevel world) {
        Player player = world.getPlayerByUUID(attackTarget);
        return player instanceof ServerPlayer target && isActiveParticipant(target) ? target : null;
    }

    private static Vec3 diveVelocity(Vec3 position, Vec3 aim) {
        Vec3 toward = aim.subtract(position);
        if (toward.y >= -0.1) {
            return new Vec3(0.0, -SLAM_DIVE_SPEED, 0.0);
        }
        double distance = toward.length();
        return toward.scale(Math.min(1.0, SLAM_DIVE_SPEED / distance));
    }

    private void checkDirectDiveHit(ServerLevel world, Vec3 start, Vec3 end) {
        AABB path = new AABB(start, end).inflate(1.1, 0.35, 1.1);
        LivingEntity victim = world.getEntitiesOfClass(LivingEntity.class, path,
                        player -> slamVictim(player) && hasLineOfSight(player)
                                && touchesDive(player.getBoundingBox(), start, end))
                .stream().min(Comparator.comparingDouble(player -> player.distanceToSqr(start))).orElse(null);
        if (victim == null) {
            return;
        }
        directDiveHit = victim.getUUID();
        double previousY = victim.getDeltaMovement().y;
        if (victim.hurtOrSimulate(damageSources().mobAttack(this), diveDamage(victim, SLAM_DIRECT_DAMAGE))) {
            Vec3 after = victim.getDeltaMovement();
            if (after.y > previousY) {
                victim.setDeltaMovement(after.x, previousY, after.z);
                victim.needsSync = true;
            }
        }
    }

    private float diveDamage(LivingEntity victim, float base) {
        return victim instanceof Mob mob && fightsBoss(mob) ? mobStrikeDamage(mob.getMaxHealth(), base) : base;
    }

    private boolean slamVictim(LivingEntity entity) {
        return entity != this && entity.isAlive() && !isAlliedTo(entity) && (entity instanceof Mob
                || entity instanceof ServerPlayer player && isActiveParticipant(player));
    }

    private static boolean touchesDive(AABB player, Vec3 start, Vec3 end) {
        AABB catchBox = player.inflate(0.65, 0.15, 0.65);
        return catchBox.contains(start) || catchBox.contains(end) || catchBox.clip(start, end).isPresent();
    }

    private void slamImpact(ServerLevel world) {
        world.playSound(null, getX(), getY(), getZ(), SoundEvents.GENERIC_EXPLODE,
                SoundSource.HOSTILE, 3.5f, 0.8f);
        world.sendParticles(ParticleTypes.EXPLOSION, getX(), getY() + 0.35, getZ(),
                14, 2.5, 0.18, 2.5, 0.02);
        for (int i = 0; i < 24; i++) {
            double angle = i * Math.PI / 12.0;
            world.sendParticles(ParticleTypes.CLOUD, getX() + Math.cos(angle) * SLAM_RADIUS, getY() + 0.18,
                    getZ() + Math.sin(angle) * SLAM_RADIUS, 3, 0.2, 0.12, 0.2, 0.04);
        }
        for (LivingEntity player : world.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(SLAM_RADIUS),
                e -> slamVictim(e) && distanceToSqr(e) <= SLAM_RADIUS * SLAM_RADIUS)) {
            if (!player.getUUID().equals(directDiveHit)
                    && player.hurtOrSimulate(damageSources().mobAttack(this), diveDamage(player, SLAM_WAVE_DAMAGE))) {
                Vec3 velocity = player.getDeltaMovement();
                player.setDeltaMovement(velocity.x, Math.max(velocity.y, 0.68), velocity.z);
                player.needsSync = true;
            }
        }
        breakSlamGround(world);
    }

    private void breakSlamGround(ServerLevel world) {
        if (!world.getGameRules().get(GameRules.MOB_GRIEFING)) {
            return;
        }
        BlockPos center = blockPosition().below();
        ServerPlayer witness = nearestParticipant(world);
        if (witness == null) return;
        // A shallow bowl follows the surface across slabs, steps and uneven ground.
        for (int dx = -5; dx <= 5; dx++) for (int dz = -5; dz <= 5; dz++) {
            int r2 = dx * dx + dz * dz;
            if (r2 > 25) continue;
            BlockPos column = center.offset(dx, 0, dz);
            if (altar != null && Math.abs(column.getX() - altar.getX()) <= 1 && Math.abs(column.getZ() - altar.getZ()) <= 1) continue;
            if (!world.hasChunkAt(column)) continue;
            BlockPos top = column.above();
            while (top.getY() >= center.getY() - 1 && world.getBlockState(top).getCollisionShape(world, top).isEmpty()) top = top.below();
            if (top.getY() < center.getY() - 1) continue;
            for (int depth = 0; depth < (r2 <= 9 ? 2 : 1); depth++) {
                BlockPos pos = top.below(depth);
                if (!world.getBlockState(pos).is(SLAM_BREAKABLE) || !MahoragaTerrain.breakBlock(world, witness, pos, false)) break;
            }
        }
    }

    public boolean holds(Player player) {
        return isAlive() && !isRemoved() && player.isAlive() && !player.isSpectator() && player.level() == level()
                && entityData.get(HELD_PLAYER) == player.getId() && distanceToSqr(player) <= 25;
    }

    private void noteFlank(ServerPlayer player) {
        if (!(getTarget() instanceof ServerPlayer primary) || primary == player || !isAlive()
                || !isActiveParticipant(player) || distanceToSqr(primary) > 18 * 18
                || level().getGameTime() < nextGrab || facingTarget(primary).dot(facingTarget(player)) > 0.35) return;
        grabOpportunity = player.getUUID();
        grabOpportunityUntil = level().getGameTime() + 80;
    }

    private boolean tickSpecial(ServerLevel world, ServerPlayer player, long now) {
        switch (attack) {
            case RAM_WINDUP -> {
                if (--attackTicks == 0) {
                    attack = Attack.RAM;
                    attackTicks = 9;
                    ramStart = position();
                    playMotion(Motion.RAM_HIT, attackTicks);
                    playSound(SoundEvents.RAVAGER_ATTACK, 1.4f, 0.85f);
                    setDeltaMovement(ramDirection.scale(2.1).add(0, Math.min(0, getDeltaMovement().y), 0));
                }
            }
            case RAM -> {
                Vec3 pos = position();
                AABB body = player.getBoundingBox().inflate(getBbWidth() / 2 + 0.18, 0.35, getBbWidth() / 2 + 0.18);
                Vec3 a = ramStart.add(0, 0.95, 0), b = pos.add(0, 0.95, 0);
                if (hasLineOfSight(player) && (body.contains(b) || body.clip(a, b).isPresent())) {
                    if (player.hurtOrSimulate(damageSources().mobAttack(this), 14) && player.isAlive()) {
                        player.setDeltaMovement(ramDirection.scale(1.85).add(0, 0.36, 0));
                        player.needsSync = true;
                        ramVictim = player.getUUID();
                        impactUntil = now + 14;
                        impactDirection = ramDirection;
                        impactPrevious = player.position();
                    }
                    finishAttack(now, 30);
                } else if (--attackTicks <= 0 || stalledCharge(ramStart, ramDirection)) finishAttack(now, 25);
                else {
                    ramStart = pos;
                    setDeltaMovement(ramDirection.scale(2.1).add(0, getDeltaMovement().y, 0));
                }
            }
            case GRAB_CHASE -> {
                faceAttackDirection(player);
                if (--attackTicks <= 0 || !hasLineOfSight(player)) finishAttack(now, 15);
                else if (distanceToSqr(player) <= 3.3 * 3.3 && player.onGround()) {
                    getNavigation().stop();
                    attack = Attack.GRAB_REACH;
                    playMotion(Motion.REACH, attackTicks = 7);
                } else if (tickCount % 4 == 0) getNavigation().moveTo(player, 1.45);
            }
            case GRAB_REACH -> {
                if (--attackTicks > 0) break;
                if (!hasLineOfSight(player) || distanceToSqr(player) > 3.5 * 3.5 || !player.onGround()
                        || player.isPassenger() || (pinPosition = pinPoint(world, this, player)) == null) {
                    finishAttack(now, 17);
                    break;
                }
                attack = Attack.GRAB_PIN;
                entityData.set(HELD_PLAYER, player.getId());
                ((GrappleHold)player).mahoragaHold(this);
                playMotion(Motion.PIN, attackTicks = 29);
            }
            case GRAB_PIN -> {
                if (player.isPassenger() || player.distanceToSqr(pinPosition) > 16 || distanceToSqr(pinPosition) > 16
                        || !clearPinPath(world, player, pinPosition)) {
                    finishAttack(now, 20);
                    break;
                }
                if (player.distanceToSqr(pinPosition) > 0.006) player.teleportTo(pinPosition.x, pinPosition.y, pinPosition.z);
                player.setDeltaMovement(Vec3.ZERO);
                player.needsSync = true;
                player.fallDistance = 0;
                if (attackTicks == 22 || attackTicks == 9) {
                    player.hurtOrSimulate(damageSources().mobAttack(this), 6);
                    playSound(SoundEvents.PLAYER_ATTACK_STRONG, 1, 0.68f);
                }
                if (--attackTicks <= 0 || !player.isAlive()) {
                    finishAttack(now, 24);
                    if (player.isAlive()) {
                        Vec3 front = facingTarget(player);
                        player.setDeltaMovement(new Vec3(-front.z, 0.48, front.x).scale(1.4));
                        player.needsSync = true;
                        playMotion(Motion.TOSS, 9);
                    }
                    nextTargetSwitch = now;
                }
            }
            default -> { return false; }
        }
        return true;
    }

    static Vec3 pinPoint(ServerLevel world, Mob holder, LivingEntity player) {
        Vec3 front = player.position().subtract(holder.position()).multiply(1, 0, 1).normalize();
        Vec3 hand = holder.position().add(front.scale(holder.getBbWidth() * 0.5 + 0.7)).add(front.z * 0.45, 0, -front.x * 0.45);
        var floor = world.clip(new net.minecraft.world.level.ClipContext(hand.add(0, 1, 0), hand.add(0, -2, 0),
                net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, player));
        if (floor.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK || floor.getDirection() != net.minecraft.core.Direction.UP) return null;
        Vec3 feet = floor.getLocation().add(0, 0.002, 0);
        return clearPinPath(world, player, feet) ? feet : null;
    }

    static boolean clearPinPath(ServerLevel world, LivingEntity player, Vec3 feet) {
        AABB box = player.getBoundingBox().deflate(0.002);
        Vec3 delta = feet.subtract(player.position());
        return world.getWorldBorder().isWithinBounds(box.move(delta))
                && !world.getBlockCollisions(player, box.expandTowards(delta)).iterator().hasNext();
    }

    private void checkRamImpact(ServerLevel world, long now) {
        if (ramVictim == null) return;
        if (now > impactUntil || !(world.getPlayerByUUID(ramVictim) instanceof ServerPlayer player)
                || !isActiveParticipant(player) || player.distanceToSqr(impactPrevious) > 49) {
            ramVictim = null;
            return;
        }
        Vec3 travel = player.position().subtract(impactPrevious);
        AABB torso = player.getBoundingBox().deflate(0.015, 0.15, 0.015);
        if (travel.dot(impactDirection) >= -0.04
                && world.getBlockCollisions(player, torso.expandTowards(impactDirection.scale(0.13))).iterator().hasNext()) {
            player.hurtOrSimulate(new DamageSource(world.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(RAM_IMPACT), this), 8);
            ramVictim = null;
        } else if (travel.dot(impactDirection) < -0.12) ramVictim = null;
        impactPrevious = player.position();
    }

    @Override
    public float maxUpStep() {
        return attack == Attack.RUSH || attack == Attack.RAM ? Math.max(1.25f, super.maxUpStep()) : super.maxUpStep();
    }

    private boolean stalledCharge(Vec3 previous, Vec3 direction) {
        return horizontalCollision && previous != null && position().subtract(previous).dot(direction) < 0.08;
    }

    private void tickRush(LivingEntity target, long now) {
        if (distanceToSqr(target) <= RUSH_HIT_RANGE * RUSH_HIT_RANGE && hasLineOfSight(target)) {
            swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT);
            doHurtTarget((ServerLevel) level(), target);
            finishAttack(now, RUSH_RECOVERY_TICKS);
            return;
        }
        if (attackTicks <= 0 || (attackTicks < RUSH_TICKS && stalledCharge(rushPrevious, rushDirection))) {
            finishAttack(now, RUSH_RECOVERY_TICKS);
            return;
        }
        rushPrevious = position();
        attackTicks--;
        setDeltaMovement(rushDirection.x * RUSH_SPEED, getDeltaMovement().y, rushDirection.z * RUSH_SPEED);
    }

    private void finishAttack(long now, int cooldown) {
        entityData.set(HELD_PLAYER, -1);
        if (attack == Attack.RAM || attack == Attack.RUSH) {
            setDeltaMovement(0.0, getDeltaMovement().y, 0.0);
        }
        if (attack.isSlam()) {
            setNoGravity(false);
            setDeltaMovement(0.0, Math.min(0.0, getDeltaMovement().y), 0.0);
            slamAim = null;
            lastDivePos = null;
            directDiveHit = null;
        }
        if (attack.isSkyLeap()) {
            setNoGravity(false);
            setDeltaMovement(0.0, Math.min(0.0, getDeltaMovement().y), 0.0);
            lastSkyPosition = null;
        }
        long stamp = motion();
        if (attack.isSlam() || attack.isSkyLeap() || motionElapsed(stamp, 0) < Motion.duration(stamp)) {
            getEntityData().set(MOTION, 0L);
        }
        getEntityData().set(THROW_ITEM, ItemStack.EMPTY);
        comboAttacks = null;
        comboIndex = 0;
        attack = Attack.NONE;
        attackTarget = null;
        nextAttackTick = now + Math.max(4, (cooldown * 3 + 3) / 4);
    }

    @Override
    public void die(DamageSource source) {
        if (!level().isClientSide()) entityData.set(DEFEAT_START, level().getGameTime());
        entityData.set(HELD_PLAYER, -1);
        boolean playerVictory = getLastHurtByPlayerMemoryTime() > 0 || source.getEntity() instanceof ServerPlayer;
        setNoGravity(false);
        pursuitLeap = false;
        getEntityData().set(MOTION, 0L);
        getEntityData().set(THROW_ITEM, ItemStack.EMPTY);
        super.die(source);
        if (level() instanceof ServerLevel world) {
            if (altar != null && playerVictory) {
                if (source.getEntity() instanceof ServerPlayer player
                        && (participants.contains(player.getUUID()) || fallenParticipants.contains(player.getUUID()))) {
                    contributors.add(player.getUUID());
                }
                CompanionShadows.get(world).recordVictory(contributors);
            }
            world.playSound(null, getX(), getY(), getZ(), SoundEvents.AMETHYST_BLOCK.breakSound().orElseThrow().value(),
                    SoundSource.HOSTILE, 1.8f, 0.55f);
        }
    }

    @Override
    protected void dropFromLootTable(ServerLevel lootLevel, DamageSource source, boolean causedByPlayer) {
        super.dropFromLootTable(lootLevel, source, causedByPlayer);
        pendingCrossbar = causedByPlayer;
    }

    @Override
    protected void tickDeath() {
        deathTime++;
        if (level() instanceof ServerLevel world) {
            if (deathTime == TROPHY_DROP_TICK) {
                var dust = new net.minecraft.core.particles.ItemParticleOption(ParticleTypes.ITEM, MahoragasWheels.WHEEL);
                world.sendParticles(dust, getX(), getY() + 0.14, getZ(), 38, 0.34, 0.07, 0.34, 0.09);
                world.playSound(null, blockPosition(), SoundEvents.AMETHYST_CLUSTER.breakSound().orElseThrow().value(), SoundSource.HOSTILE, 1, 0.75f);
            }
            if (deathTime == 23) {
                for (ServerPlayer player : world.getPlayers(p -> p.isAlive() && !p.isSpectator() && distanceToSqr(p) <= 16 * 16)) {
                    Vec3 away = facingTarget(player);
                    player.push(away.x * 1.5, 0.55, away.z * 1.5);
                    player.needsSync = true;
                }
                world.playSound(null, blockPosition(), SoundEvents.WARDEN_SONIC_BOOM, SoundSource.HOSTILE, 1.1f, 0.65f);
            }
            if (deathTime >= 23 && deathTime < SUBMERGED && deathTime % 4 == 1) {
                world.sendParticles(ParticleTypes.SQUID_INK, getX(), getY() + 0.15, getZ(), 14, 0.8, 0.14, 0.8, 0.035);
            }
            if (deathTime % 4 == 0 && deathTime < 28) {
                world.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, getX(), getY() + 1.0, getZ(),
                        20, 0.6, 0.65, 0.6, 0.06);
            }
            if (deathTime >= TROPHY_DROP_TICK && pendingCrossbar) {
                pendingCrossbar = false;
                if (world.getGameRules().get(GameRules.MOB_DROPS)) {
                    spawnAtLocation(world, new ItemStack(MahoragaRitual.BROKEN_CROSSBAR));
                }
            }
        }
        if (!level().isClientSide() && deathTime >= TROPHY_DROP_TICK + 1) remove(RemovalReason.KILLED);
    }

    @Override
    public void startSeenByPlayer(ServerPlayer player) {
        super.startSeenByPlayer(player);
        bossBar.setProgress(getHealth() / getMaxHealth());
        refreshPhaseBar();
        bossBar.addPlayer(player);
    }

    @Override
    public void stopSeenByPlayer(ServerPlayer player) {
        super.stopSeenByPlayer(player);
        bossBar.removePlayer(player);
    }

    @Override
    public void remove(RemovalReason reason) {
        if (level() instanceof ServerLevel world) {
            bossBar.removeAllPlayers();
            if (altar != null && reason.shouldDestroy()) {
                RitualBattles.get(world).end(world, altar, getUUID());
            }
        }
        super.remove(reason);
    }

    @Override
    public void addAdditionalSaveData(net.minecraft.world.level.storage.ValueOutput nbt) {
        super.addAdditionalSaveData(nbt);
        if (altar != null) {
            nbt.putLong("RitualAltar", altar.asLong());
        }
        nbt.putInt("Phase", phase);
        nbt.putInt("ProjectileAdaptation", projectileAdaptation);
        nbt.putBoolean("PendingCrossbar", pendingCrossbar);
        nbt.store("Participants", ROSTER, java.util.List.copyOf(participants));
        nbt.store("FallenParticipants", ROSTER, java.util.List.copyOf(fallenParticipants));
        nbt.store("Contributors", ROSTER, java.util.List.copyOf(contributors));
        nbt.putLong("ReturnUntil", returnUntil);
    }

    @Override
    public void readAdditionalSaveData(net.minecraft.world.level.storage.ValueInput nbt) {
        super.readAdditionalSaveData(nbt);
        if (deathTime > 0) entityData.set(DEFEAT_START, level().getGameTime() - deathTime);
        altar = nbt.getLong("RitualAltar").isPresent()
                ? BlockPos.of(nbt.getLongOr("RitualAltar", 0L)) : null;
        phase = nbt.getInt("Phase").isPresent() ? Math.clamp(nbt.getIntOr("Phase", 0), 1, 3)
                : nbt.getBooleanOr("PhaseTwo", false) ? 2 : 1;
        getEntityData().set(WHEEL_TURNS, phase - 1);
        projectileAdaptation = phase == 3 ? Math.clamp(nbt.getIntOr("ProjectileAdaptation", 0),
                0, MAX_PROJECTILE_ADAPTATION) : 0;
        pendingCrossbar = nbt.getBooleanOr("PendingCrossbar", false);
        setNoGravity(false);
        refreshPhaseBar();
        participants.clear();
        participants.addAll(nbt.read("Participants", ROSTER).orElse(java.util.List.of()));
        fallenParticipants.clear();
        fallenParticipants.addAll(nbt.read("FallenParticipants", ROSTER).orElse(java.util.List.of()));
        contributors.clear();
        contributors.addAll(nbt.read("Contributors", ROSTER).orElse(java.util.List.of()));
        returnUntil = participants.isEmpty() ? nbt.getLongOr("ReturnUntil", 0L) : 0L;
    }
}
