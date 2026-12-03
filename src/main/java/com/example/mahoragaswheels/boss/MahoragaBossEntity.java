package com.example.mahoragaswheels.boss;

import com.example.mahoragaswheels.MahoragasWheels;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.ai.goal.SwimGoal;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.boss.BossBar;
import net.minecraft.entity.boss.ServerBossBar;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.tag.DamageTypeTags;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.GameRules;
import net.minecraft.world.World;

public final class MahoragaBossEntity extends HostileEntity {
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
    private static final int TROPHY_DROP_TICK = 19;
    private static final double SLASH_RANGE = 3.6;
    private static final double WIDE_SWEEP_RANGE = 6.5;
    private static final int WIDE_SWEEP_WINDUP = 12;
    private static final int WIDE_SWEEP_FOLLOW_THROUGH = 8;
    private static final float WIDE_SWEEP_DAMAGE = 14.0f;
    private static final double THRUST_RANGE = 5.2;
    private static final double THROW_RANGE = 20.0;
    private static final double SLAM_RADIUS = 32.0;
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
    private static final TrackedData<Integer> WIDE_SWEEP_POSE = DataTracker.registerData(
            MahoragaBossEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Integer> WHEEL_TURNS = DataTracker.registerData(
            MahoragaBossEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private final MahoragaVisualState visuals = new MahoragaVisualState();
    private static final TagKey<Block> SLAM_BREAKABLE = TagKey.of(
            RegistryKeys.BLOCK, new Identifier(MahoragasWheels.MOD_ID, "slam_breakable"));

    private final ServerBossBar bossBar = new ServerBossBar(
            Text.translatable(PHASE_TITLE, getDisplayName(), 1), BossBar.Color.YELLOW, BossBar.Style.PROGRESS);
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
    private long clearSweepPoseTick;
    private int sweepPoseAge;
    private int phase = 1;
    private int projectileAdaptation;
    private Attack attack = Attack.NONE;
    private Attack lastStartedAttack = Attack.NONE;
    private Attack[] comboAttacks;
    private int comboIndex;
    private UUID attackTarget;
    private int attackTicks;
    private Vec3d rushDirection = Vec3d.ZERO;
    private Vec3d thrustDirection = Vec3d.ZERO;
    private Vec3d sweepDirection = Vec3d.ZERO;
    private double slamStartY;
    private Vec3d slamAim;
    private Vec3d lastDivePos;
    private UUID directDiveHit;
    private UUID pursuitTarget;
    private Vec3d lastTargetPosition;
    private long sprintUntil;
    private long nextPursuitJumpTick;
    private boolean pursuitLeap;
    private boolean pendingCrossbar;
    private long nextSkyLeapTick;
    private Vec3d lastSkyPosition;

    private enum Attack {
        NONE, SLASH, WIDE_SWEEP, COMBO, RUSH_WINDUP, RUSH, THRUST, BLOCK_THROW,
        SLAM_WINDUP, SLAM_ASCENT, SLAM_CHARGE, SLAM_DIVE, SKY_WINDUP, SKY_LEAP;

        boolean isSlam() {
            return this == SLAM_WINDUP || this == SLAM_ASCENT || this == SLAM_CHARGE || this == SLAM_DIVE;
        }

        boolean isSkyLeap() {
            return this == SKY_WINDUP || this == SKY_LEAP;
        }
    }

    public MahoragaBossEntity(EntityType<? extends MahoragaBossEntity> type, World world) {
        super(type, world);
        setPersistent();
    }

    public static DefaultAttributeContainer.Builder createAttributes() {
        return createHostileAttributes()
                .add(EntityAttributes.GENERIC_MAX_HEALTH, 180.0)
                .add(EntityAttributes.GENERIC_ATTACK_DAMAGE, 12.0)
                .add(EntityAttributes.GENERIC_MOVEMENT_SPEED, WALK_SPEED)
                .add(EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE, 0.85)
                .add(EntityAttributes.GENERIC_FOLLOW_RANGE, NAVIGATION_RANGE);
    }

    @Override
    protected void initDataTracker() {
        super.initDataTracker();
        getDataTracker().startTracking(WIDE_SWEEP_POSE, 0);
        getDataTracker().startTracking(WHEEL_TURNS, 0);
    }

    @Override
    public void onTrackedDataSet(TrackedData<?> data) {
        super.onTrackedDataSet(data);
        if (WIDE_SWEEP_POSE.equals(data)) {
            sweepPoseAge = age;
        } else if (WHEEL_TURNS.equals(data) && getWorld().isClient) {
            visuals.updateTurn(getDataTracker().get(WHEEL_TURNS), age);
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

    /** Arm yaw for the animated sweep, or NaN when the model should use its default pose. */
    public float getWideSweepYaw(float animationProgress) {
        int pose = getDataTracker().get(WIDE_SWEEP_POSE);
        float elapsed = animationProgress - sweepPoseAge;
        if (pose == 0 || elapsed >= Math.abs(pose)) {
            return Float.NaN;
        }
        float progress = MathHelper.clamp(elapsed / Math.abs(pose), 0.0f, 1.0f);
        if (pose > 0) {
            return -1.35f * progress;
        }
        return progress <= 0.55f ? MathHelper.lerp(progress / 0.55f, -1.35f, 1.35f)
                : MathHelper.lerp((progress - 0.55f) / 0.45f, 1.35f, 0.0f);
    }

    @Override
    protected void initGoals() {
        goalSelector.add(0, new SwimGoal(this));
    }

    void beginBattle(BlockPos altar, List<ServerPlayerEntity> players) {
        this.altar = altar.toImmutable();
        players.forEach(player -> participants.add(player.getUuid()));
    }

    Set<UUID> remainingParticipants() {
        return Set.copyOf(participants);
    }

    void defeatParticipant(ServerPlayerEntity player) {
        UUID uuid = player.getUuid();
        if (participants.remove(uuid)) {
            fallenParticipants.add(uuid);
            if (altar != null && participants.isEmpty() && getWorld() instanceof ServerWorld world) {
                returnUntil = world.getTime() + RETURN_WINDOW_TICKS;
                RitualBattles.get(world).track(world, altar, getUuid(), getChunkPos(), participants, fallenParticipants,
                        returnUntil, true);
                refreshReturnBar(world.getTime());
            }
        }
    }

    private void engage(ServerPlayerEntity player) {
        if (!isEligible(player)) {
            return;
        }
        UUID uuid = player.getUuid();
        if (altar == null) {
            participants.add(uuid);
        } else if (canResume(!participants.isEmpty(), returnUntil, getWorld().getTime())
                && !RitualBattles.insideReturnRadius(altar, getPos())
                && fallenParticipants.remove(uuid)) {
            participants.add(uuid);
            clearReturnWindow();
        }
    }

    private void restoreReturningParticipants(ServerWorld world) {
        if (altar == null || !canResume(!participants.isEmpty(), returnUntil, world.getTime())) {
            return;
        }
        fallenParticipants.removeIf(uuid -> {
            if (world.getPlayerByUuid(uuid) instanceof ServerPlayerEntity player && isEligible(player)
                    && RitualBattles.insideReturnRadius(altar, player.getPos())) {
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
    public boolean damage(DamageSource source, float amount) {
        boolean projectile = source.isIn(DamageTypeTags.IS_PROJECTILE);
        if (projectile && phase < 3 && amount > 0.0f && isAlive() && !isInvulnerableTo(source)
                && getWorld() instanceof ServerWorld world && (isOnGround() || isTouchingWater())
                && getRandom().nextFloat() < PROJECTILE_DODGE_CHANCE && dodgeProjectile(world, source)) {
            if (source.getAttacker() instanceof ServerPlayerEntity player) {
                engage(player);
            }
            return false;
        }
        boolean adapt = projectile && phase == 3 && source.getAttacker() instanceof ServerPlayerEntity;
        float before = getHealth();
        if (adapt) {
            amount *= 1.0f - projectileResistance(projectileAdaptation) / 100.0f;
        }
        boolean damaged = super.damage(source, amount);
        if (damaged && source.getAttacker() instanceof ServerPlayerEntity player) {
            engage(player);
            if (getHealth() < before && participants.contains(player.getUuid())) {
                contributors.add(player.getUuid());
            }
        }
        if (adapt && damaged && getHealth() < before && isAlive() && projectileAdaptation < MAX_PROJECTILE_ADAPTATION) {
            projectileAdaptation++;
            refreshPhaseBar();
            playSound(SoundEvents.BLOCK_AMETHYST_BLOCK_RESONATE, 1.0f, 1.1f);
        }
        return damaged;
    }

    private boolean dodgeProjectile(ServerWorld world, DamageSource source) {
        if (source.getSource() == null) {
            return false;
        }
        Vec3d shot = source.getSource().getVelocity().multiply(1.0, 0.0, 1.0).normalize();
        if (shot.lengthSquared() < 0.01) {
            shot = getRotationVec(1.0f).multiply(1.0, 0.0, 1.0).normalize();
        }
        Vec3d step = new Vec3d(-shot.z, 0.0, shot.x).multiply(getRandom().nextBoolean() ? 1.35 : -1.35);
        if (step.lengthSquared() < 0.01) {
            return false;
        }
        if (!world.isSpaceEmpty(this, getBoundingBox().offset(step))) {
            step = step.negate();
            if (!world.isSpaceEmpty(this, getBoundingBox().offset(step))) {
                return false;
            }
        }
        Vec3d before = getPos();
        move(MovementType.SELF, step);
        if (getPos().squaredDistanceTo(before) < 0.25) {
            return false;
        }
        if (attack != Attack.NONE) {
            finishAttack(world.getTime(), 10);
        }
        world.spawnParticles(ParticleTypes.CLOUD, before.x, before.y + 0.6, before.z,
                16, 0.35, 0.45, 0.35, 0.06);
        playSound(SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP, 0.8f, 1.6f);
        return true;
    }

    private static int projectileResistance(int steps) {
        return MathHelper.clamp(steps, 0, MAX_PROJECTILE_ADAPTATION) * PROJECTILE_RESISTANCE_STEP;
    }

    @Override
    public boolean canUsePortals() {
        return false;
    }

    @Override
    public boolean handleFallDamage(float fallDistance, float damageMultiplier, DamageSource source) {
        return !pursuitLeap && attack != Attack.SLAM_DIVE && super.handleFallDamage(fallDistance, damageMultiplier, source);
    }

    @Override
    public boolean canBreatheInWater() {
        return true;
    }

    @Override
    protected void mobTick() {
        super.mobTick();
        if (!(getWorld() instanceof ServerWorld world) || !isAlive()) {
            return;
        }
        long now = world.getTime();
        if (altar != null && !canResume(!participants.isEmpty(), returnUntil, now)) {
            retreatToShadow(world);
            return;
        }
        if (clearSweepPoseTick > 0 && now >= clearSweepPoseTick) {
            getDataTracker().set(WIDE_SWEEP_POSE, 0);
            clearSweepPoseTick = 0;
        }
        updatePhase(world, now);
        restoreReturningParticipants(world);
        ServerPlayerEntity target = selectParticipant(world, now);
        if (altar != null) {
            RitualBattles.get(world).track(world, altar, getUuid(), getChunkPos(), participants,
                    fallenParticipants, returnUntil, target != null || returnUntil > now);
        }
        refreshReturnBar(now);
        setTarget(target);
        trackPursuit(target, now);
        if (pursuitLeap && isOnGround() && getVelocity().y <= 0.0) {
            pursuitLeap = false;
        }
        if (altar != null && participants.isEmpty()) {
            if (attack != Attack.NONE) {
                finishAttack(now, 15);
            }
            getNavigation().stop();
            return;
        }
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

        getLookControl().lookAt(target, 35.0f, 35.0f);
        double distance = squaredDistanceTo(target);
        boolean visible = canSee(target);
        if (!visible && distance <= 18.0 * 18.0 && breakPursuitWall(world, target, now)) {
            return;
        }
        if (now >= nextAttackTick && beginSkyLeap(world, target, now)) {
            return;
        }
        if (now >= nextAttackTick && visible) {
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
            if (phase == 1 && distance <= RUSH_RANGE * RUSH_RANGE && isOnGround()) {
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
                if (!getNavigation().startMovingTo(target, 1.0) && !visible
                        && Math.abs(target.getY() - getY()) < 4.0) {
                    Vec3d step = facingTarget(target).multiply(0.38);
                    setVelocity(step.x, getVelocity().y, step.z);
                }
            } else {
                Vec3d waypoint = getPos().add(facingTarget(target).multiply(12.0));
                getNavigation().startMovingTo(waypoint.x, waypoint.y, waypoint.z, 1.0);
            }
        }
    }

    private boolean breakPursuitWall(ServerWorld world, ServerPlayerEntity target, long now) {
        if (now < nextWallBreak || Math.abs(target.getY() - getY()) >= 4.0
                || !world.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING)) {
            return false;
        }
        nextWallBreak = now + WALL_BREAK_INTERVAL;
        Vec3d forward = facingTarget(target);
        if (forward.lengthSquared() < 1.0e-8) {
            return false;
        }
        double reach = Math.min(2.65, target.getPos().subtract(getPos()).horizontalLength());
        Box corridor = getBoundingBox().contract(1.0e-5).stretch(forward.multiply(reach));
        List<BlockPos> blocks = MahoragaTerrain.obstructions(world, this, corridor);
        Vec3d origin = getPos();
        blocks.sort(Comparator.comparingDouble(pos -> Vec3d.ofCenter(pos).subtract(origin).dotProduct(forward)));
        int removed = 0;
        for (BlockPos pos : blocks) {
            if (MahoragaTerrain.breakBlock(world, target, pos, true) && ++removed >= WALL_BREAK_LIMIT) {
                break;
            }
        }
        if (removed == 0) {
            return false;
        }
        swingHand(Hand.MAIN_HAND);
        playSound(SoundEvents.BLOCK_STONE_BREAK, 1.1f, 0.7f);
        Vec3d step = forward.multiply(0.48);
        if (!world.getBlockCollisions(this, getBoundingBox().contract(1.0e-5).stretch(step)).iterator().hasNext()) {
            getNavigation().stop();
            setVelocity(step.x, getVelocity().y, step.z);
        }
        return true;
    }

    private ServerPlayerEntity selectParticipant(ServerWorld world, long now) {
        ServerPlayerEntity current = focusedPlayer != null
                && world.getPlayerByUuid(focusedPlayer) instanceof ServerPlayerEntity player
                && isActiveParticipant(player) ? player : null;
        if (current == null) {
            current = nearestParticipant(world);
        } else if (attack != Attack.NONE || now < nextTargetSwitch) {
            return current;
        } else {
            ServerPlayerEntity old = current;
            List<ServerPlayerEntity> alternatives = world.getPlayers(player -> player != old
                    && isActiveParticipant(player) && squaredDistanceTo(player) <= TARGET_SWITCH_RANGE * TARGET_SWITCH_RANGE);
            if (!alternatives.isEmpty()) {
                current = alternatives.get(getRandom().nextInt(alternatives.size()));
            }
        }
        focusedPlayer = current == null ? null : current.getUuid();
        nextTargetSwitch = now + 80 + getRandom().nextInt(81);
        return current;
    }

    private static boolean prioritizeWideSweep(double distanceSquared, double dy, boolean ready) {
        double horizontalSquared = distanceSquared - dy * dy;
        return ready && distanceSquared > SLASH_RANGE * SLASH_RANGE
                && Math.abs(dy) <= 2.5 && horizontalSquared <= WIDE_SWEEP_RANGE * WIDE_SWEEP_RANGE;
    }

    private void trackPursuit(ServerPlayerEntity target, long now) {
        if (target == null) {
            pursuitTarget = null;
            lastTargetPosition = null;
            sprintUntil = 0;
            return;
        }
        Vec3d current = target.getPos();
        if (!target.getUuid().equals(pursuitTarget)) {
            pursuitTarget = target.getUuid();
            sprintUntil = 0;
        } else {
            Vec3d outward = current.subtract(getPos()).multiply(1.0, 0.0, 1.0).normalize();
            if (current.subtract(lastTargetPosition).dotProduct(outward) > 0.16) {
                sprintUntil = now + 12;
            }
        }
        if (target.isFallFlying()) {
            sprintUntil = now + 12;
        }
        lastTargetPosition = current;
    }

    private boolean pursueFast(ServerWorld world, ServerPlayerEntity target, long now) {
        Vec3d delta = target.getPos().subtract(getPos());
        Vec3d horizontal = delta.multiply(1.0, 0.0, 1.0);
        double distance = horizontal.length();
        Vec3d direction = horizontal.normalize();
        boolean fleeing = now < sprintUntil || distance >= 24.0;
        if (isTouchingWater() && delta.lengthSquared() > 5.0 * 5.0 && (distance >= 24.0 || canSee(target))) {
            Vec3d swim = delta.normalize().multiply(Math.min(CHASE_SPEED, delta.length() - 3.0));
            if (world.isSpaceEmpty(this, getBoundingBox().offset(swim))) {
                getNavigation().stop();
                setVelocity(swim);
                return true;
            }
        }
        if (isOnGround() && !isTouchingWater() && now >= nextPursuitJumpTick && distance <= 18.0
                && (delta.y > 2.8 || fleeing && horizontalCollision)
                && world.isSpaceEmpty(this, getBoundingBox().offset(0, PURSUIT_JUMP_VELOCITY, 0))) {
            getNavigation().stop();
            pursuitLeap = true;
            nextPursuitJumpTick = now + 30;
            double push = Math.min(1.0, distance * 0.22);
            setVelocity(direction.x * push, PURSUIT_JUMP_VELOCITY, direction.z * push);
            return true;
        }
        if (pursuitLeap && !isOnGround()) {
            getNavigation().stop();
            double steer = Math.min(fleeing ? 1.0 : 0.75, Math.max(0.0, distance - 1.8) * 0.22);
            setVelocity(direction.x * steer, getVelocity().y, direction.z * steer);
            return true;
        }
        if (fleeing && distance >= 10.0 && isOnGround() && !isTouchingWater()
                && (distance >= 24.0 || canSee(target))) {
            Vec3d sprint = direction.multiply(CHASE_SPEED);
            if (world.isSpaceEmpty(this, getBoundingBox().offset(sprint))) {
                getNavigation().stop();
                setVelocity(sprint.x, getVelocity().y, sprint.z);
                return true;
            }
        }
        return false;
    }

    private void updatePhase(ServerWorld world, long now) {
        float percent = getHealth() / getMaxHealth();
        bossBar.setPercent(percent);
        int nextPhase = phaseAtHealth(phase, percent);
        if (nextPhase == phase) {
            return;
        }
        if (phase == 1) {
            nextThrowTick = now + 30;
            nextSlamTick = now + 85;
        }
        phase = nextPhase;
        getDataTracker().set(WHEEL_TURNS, phase - 1);
        if (phase == 3) {
            nextComboTick = now + 15;
        }
        refreshPhaseBar();
        world.playSound(null, getX(), getY(), getZ(), SoundEvents.ENTITY_WARDEN_ROAR,
                SoundCategory.HOSTILE, 1.4f, phase == 3 ? 0.8f : 1.15f);
        world.spawnParticles(phase == 3 ? ParticleTypes.FLAME : ParticleTypes.SOUL_FIRE_FLAME,
                getX(), getY() + 1.7, getZ(), 36, 0.55, 0.8, 0.55, 0.05);
    }

    private static int phaseAtHealth(int current, float fraction) {
        if (fraction <= PHASE_THREE_HEALTH) {
            return 3;
        }
        return fraction <= PHASE_TWO_HEALTH ? Math.max(current, 2) : current;
    }

    private void refreshPhaseBar() {
        var title = Text.translatable(PHASE_TITLE, getDisplayName(), phase);
        if (projectileAdaptation > 0) {
            title.append(Text.translatable("boss.mahoragas_wheels.projectile_resistance",
                    projectileResistance(projectileAdaptation) + "%"));
        }
        if (displayedReturnSeconds > 0) {
            title.append(Text.translatable("boss.mahoragas_wheels.return_window", displayedReturnSeconds));
        }
        bossBar.setName(title);
        bossBar.setColor(phase == 3 ? BossBar.Color.RED : phase == 2 ? BossBar.Color.PURPLE : BossBar.Color.YELLOW);
    }

    private void refreshReturnBar(long now) {
        int seconds = returnUntil > now ? (int) ((returnUntil - now + 19L) / 20L) : 0;
        if (seconds != displayedReturnSeconds) {
            displayedReturnSeconds = seconds;
            refreshPhaseBar();
        }
    }

    private boolean chooseAdvancedAttack(ServerWorld world, ServerPlayerEntity target, double distance, long now) {
        List<Attack> available = new ArrayList<>(7);
        if (distance <= SLASH_RANGE * SLASH_RANGE) {
            available.add(Attack.SLASH);
        }
        if (distance >= 2.8 * 2.8 && distance <= RUSH_RANGE * RUSH_RANGE && isOnGround()) {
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
            List<ServerPlayerEntity> candidates = world.getPlayers(player -> isActiveParticipant(player)
                    && squaredDistanceTo(player) <= SLAM_TARGET_RANGE * SLAM_TARGET_RANGE && canSee(player));
            ServerPlayerEntity diveTarget = candidates.isEmpty() ? target
                    : candidates.get(getRandom().nextInt(candidates.size()));
            startAttack(world, diveTarget, selected, SLAM_WINDUP_TICKS);
            nextSlamTick = now + 20 * 16;
            world.playSound(null, getX(), getY(), getZ(), SoundEvents.BLOCK_BEACON_POWER_SELECT,
                    SoundCategory.HOSTILE, 3.0f, 0.65f);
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

    private void startComboStrike(ServerWorld world, ServerPlayerEntity target) {
        Attack strike = comboAttacks[comboIndex];
        int windup = strike == Attack.WIDE_SWEEP ? 9 : strike == Attack.THRUST ? 8 : SLASH_WINDUP_TICKS;
        startAttack(world, target, strike, windup);
    }

    private void finishMeleeStrike(ServerWorld world, long now, int cooldown) {
        if (comboAttacks != null && getTarget() instanceof ServerPlayerEntity target
                && isActiveParticipant(target) && canSee(target)) {
            Vec3d offset = target.getPos().subtract(getPos());
            while (++comboIndex < comboAttacks.length) {
                Attack next = comboAttacks[comboIndex];
                boolean canReach = next == Attack.WIDE_SWEEP
                        ? insideWideSweep(facingTarget(target), offset)
                        : offset.lengthSquared() <= (next == Attack.SLASH
                            ? SLASH_RANGE * SLASH_RANGE : THRUST_RANGE * THRUST_RANGE);
                if (canReach) {
                    startComboStrike(world, target);
                    return;
                }
            }
        }
        finishAttack(now, cooldown);
    }

    private static Attack rollAttack(List<Attack> available, Attack lastAttack, Random random) {
        if (available.size() > 1) {
            available.remove(lastAttack);
        }
        return available.get(random.nextInt(available.size()));
    }

    private boolean canBeginSlam(ServerWorld world) {
        return isOnGround() && !isTouchingWater() && !isInLava()
                && getBoundingBox().maxY + SLAM_ASCENT_HEIGHT < world.getTopY()
                && world.isSpaceEmpty(this, getBoundingBox().stretch(0.0, SLAM_ASCENT_HEIGHT, 0.0));
    }

    private ServerPlayerEntity nearestParticipant(ServerWorld world) {
        ServerPlayerEntity nearest = null;
        double nearestDistance = Double.POSITIVE_INFINITY;
        for (UUID uuid : participants) {
            PlayerEntity player = world.getPlayerByUuid(uuid);
            if (player instanceof ServerPlayerEntity serverPlayer && isEligible(serverPlayer)) {
                double distance = squaredDistanceTo(serverPlayer);
                if (distance < nearestDistance) {
                    nearest = serverPlayer;
                    nearestDistance = distance;
                }
            }
        }
        return nearest;
    }

    private boolean isEligible(ServerPlayerEntity player) {
        return player.isAlive() && !player.isSpectator() && !player.isCreative()
                && player.getWorld() == getWorld();
    }

    boolean isActiveParticipant(ServerPlayerEntity player) {
        return isAlive() && isEligible(player) && participants.contains(player.getUuid());
    }

    private void retreatToShadow(ServerWorld world) {
        world.spawnParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 0.8, getZ(),
                40, 0.65, 0.8, 0.65, 0.06);
        world.playSound(null, getX(), getY(), getZ(), SoundEvents.BLOCK_SOUL_SAND_BREAK,
                SoundCategory.HOSTILE, 1.5f, 0.6f);
        discard();
    }

    private void startAttack(ServerWorld world, ServerPlayerEntity target, Attack type, int windupTicks) {
        getNavigation().stop();
        attackTarget = target.getUuid();
        attack = type;
        lastStartedAttack = type;
        attackTicks = windupTicks;
        getLookControl().lookAt(target, 45.0f, 45.0f);
        playSound(SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, 1.0f, type == Attack.SLASH ? 1.1f : 0.65f);
        world.spawnParticles(ParticleTypes.SOUL, getX(), getY() + 1.8, getZ(),
                type == Attack.SLASH ? 5 : 14, 0.42, 0.45, 0.42, 0.025);
        if (type == Attack.THRUST) {
            thrustDirection = facingTarget(target);
            for (int step = 1; step <= 5; step++) {
                Vec3d point = getPos().add(thrustDirection.multiply(step)).add(0.0, 1.4, 0.0);
                world.spawnParticles(ParticleTypes.END_ROD, point.x, point.y, point.z, 1, 0, 0, 0, 0);
            }
        } else if (type == Attack.WIDE_SWEEP) {
            sweepDirection = facingTarget(target);
            clearSweepPoseTick = 0;
            getDataTracker().set(WIDE_SWEEP_POSE, windupTicks);
            showSweepArc(world, false);
        } else if (type == Attack.BLOCK_THROW) {
            BlockState ground = world.getBlockState(getBlockPos().down());
            world.spawnParticles(new BlockStateParticleEffect(ParticleTypes.BLOCK, ground),
                    getX(), getY() + 0.9, getZ(), 16, 0.40, 0.35, 0.40, 0.10);
            playSound(SoundEvents.BLOCK_STONE_PLACE, 1.2f, 0.65f);
        }
    }

    private Vec3d facingTarget(ServerPlayerEntity target) {
        Vec3d direction = target.getPos().subtract(getPos()).multiply(1.0, 0.0, 1.0).normalize();
        return direction.lengthSquared() > 0.0 ? direction : getRotationVec(1.0f).multiply(1.0, 0.0, 1.0).normalize();
    }

    private void tickAttack(ServerWorld world, long now) {
        PlayerEntity player = world.getPlayerByUuid(attackTarget);
        if (!(player instanceof ServerPlayerEntity target) || !isActiveParticipant(target)) {
            finishAttack(now, 15);
            return;
        }
        if (attack == Attack.RUSH) {
            tickRush(target, now);
            return;
        }

        if (attack != Attack.THRUST && attack != Attack.WIDE_SWEEP) {
            getLookControl().lookAt(target, 45.0f, 45.0f);
        }
        if (--attackTicks > 0) {
            return;
        }
        if (attack == Attack.SLASH) {
            swingHand(Hand.MAIN_HAND);
            playSound(SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP, 1.2f, 0.65f);
            Vec3d forward = target.getPos().subtract(getPos()).multiply(1.0, 0.0, 1.0).normalize();
            world.spawnParticles(ParticleTypes.SWEEP_ATTACK, getX() + forward.x * 1.25, getY() + 1.35,
                    getZ() + forward.z * 1.25, 1, 0.0, 0.0, 0.0, 0.0);
            if (squaredDistanceTo(target) <= SLASH_RANGE * SLASH_RANGE && canSee(target)) {
                tryAttack(target);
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
        } else if (attack == Attack.RUSH_WINDUP && squaredDistanceTo(target) <= RUSH_RANGE * RUSH_RANGE && canSee(target)) {
            rushDirection = target.getPos().subtract(getPos()).multiply(1.0, 0.0, 1.0).normalize();
            attack = Attack.RUSH;
            attackTicks = RUSH_TICKS;
            playSound(SoundEvents.ENTITY_IRON_GOLEM_ATTACK, 1.1f, 0.7f);
            tickRush(target, now);
        } else {
            finishAttack(now, 16);
        }
    }

    private void wideSweep(ServerWorld world, long now) {
        getDataTracker().set(WIDE_SWEEP_POSE, -WIDE_SWEEP_FOLLOW_THROUGH);
        clearSweepPoseTick = now + WIDE_SWEEP_FOLLOW_THROUGH;
        playSound(SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP, 2.1f, 0.45f);
        showSweepArc(world, true);
        for (ServerPlayerEntity player : world.getPlayers(player -> isActiveParticipant(player)
                && insideWideSweep(sweepDirection, player.getPos().subtract(getPos())) && canSee(player))) {
            player.damage(getDamageSources().mobAttack(this), WIDE_SWEEP_DAMAGE);
        }
    }

    private void showSweepArc(ServerWorld world, boolean strike) {
        for (int i = -6; i <= 6; i++) {
            Vec3d edge = getPos().add(sweepDirection.rotateY(i * (float) Math.PI / 12.0f)
                    .multiply(WIDE_SWEEP_RANGE * (strike ? 0.83 : 0.98)));
            world.spawnParticles(strike ? ParticleTypes.SWEEP_ATTACK : ParticleTypes.END_ROD,
                    edge.x, edge.y + (strike ? 1.25 : 0.15), edge.z, 1, 0, 0, 0, 0);
        }
    }

    private static boolean insideWideSweep(Vec3d forward, Vec3d offset) {
        Vec3d horizontal = offset.multiply(1.0, 0.0, 1.0);
        return Math.abs(offset.y) <= 2.5 && horizontal.lengthSquared() <= WIDE_SWEEP_RANGE * WIDE_SWEEP_RANGE
                && horizontal.dotProduct(forward) >= 0.0;
    }

    private void thrust(ServerWorld world, ServerPlayerEntity target) {
        swingHand(Hand.MAIN_HAND);
        playSound(SoundEvents.ENTITY_PLAYER_ATTACK_STRONG, 1.2f, 0.65f);
        for (int step = 1; step <= 7; step++) {
            Vec3d point = getPos().add(thrustDirection.multiply(step * 0.7)).add(0.0, 1.4, 0.0);
            world.spawnParticles(ParticleTypes.CRIT, point.x, point.y, point.z, 3, 0.13, 0.10, 0.13, 0.02);
        }
        Vec3d relative = target.getPos().subtract(getPos());
        Vec3d horizontal = relative.multiply(1.0, 0.0, 1.0);
        double forward = horizontal.dotProduct(thrustDirection);
        double sideways = horizontal.subtract(thrustDirection.multiply(forward)).lengthSquared();
        if (forward > 0.0 && forward <= THRUST_RANGE && sideways <= 0.95 * 0.95
                && Math.abs(relative.y) <= 2.5 && canSee(target)) {
            target.damage(getDamageSources().mobAttack(this), 15.0f);
        }
    }

    private void throwBlock(ServerWorld world, ServerPlayerEntity target) {
        if (squaredDistanceTo(target) > THROW_RANGE * THROW_RANGE || !canSee(target)) {
            return;
        }
        BlockPos ground = getBlockPos().down();
        BlockState state = world.getBlockState(ground);
        boolean useGround = state.isFullCube(world, ground) && !state.hasBlockEntity()
                && state.getHardness(world, ground) >= 0.0f && state.getBlock().asItem() != Items.AIR;
        Vec3d origin = getPos().add(facingTarget(target).multiply(0.8)).add(0.0, 2.15, 0.0);
        double dx = target.getX() - origin.x;
        double dz = target.getZ() - origin.z;
        double dy = target.getBodyY(0.55) - origin.y + Math.hypot(dx, dz) * 0.16;
        int wing = phase == 3 ? 1 : 0;
        boolean spawned = false;
        for (int i = -wing; i <= wing; i++) {
            MahoragaThrownBlock projectile = MahoragaRitual.THROWN_BLOCK.create(world);
            if (projectile == null) {
                continue;
            }
            if (useGround) {
                projectile.setItem(new ItemStack(state.getBlock()));
            }
            projectile.setOwner(this);
            projectile.setPosition(origin);
            Vec3d aim = new Vec3d(dx, dy, dz).rotateY(i * 0.19f);
            projectile.setVelocity(aim.x, aim.y, aim.z, 1.55f, 0.0f);
            spawned |= world.spawnEntity(projectile);
        }
        if (spawned) {
            swingHand(Hand.MAIN_HAND);
            playSound(SoundEvents.ENTITY_IRON_GOLEM_ATTACK, 1.2f, 0.60f);
        }
    }

    private void tickSlam(ServerWorld world, long now) {
        if (attack == Attack.SLAM_WINDUP) {
            if (--attackTicks <= 0) {
                if (slamTarget(world) == null || !canBeginSlam(world)) {
                    finishAttack(now, 25);
                    return;
                }
                slamStartY = getY();
                attack = Attack.SLAM_ASCENT;
                attackTicks = 28;
                directDiveHit = null;
                setNoGravity(true);
                setVelocity(0.0, SLAM_ASCENT_SPEED, 0.0);
            }
            return;
        }
        if (attack == Attack.SLAM_ASCENT) {
            double remaining = slamStartY + SLAM_ASCENT_HEIGHT - getY();
            if (remaining <= 0.1) {
                attack = Attack.SLAM_CHARGE;
                attackTicks = SLAM_CHARGE_TICKS;
                setVelocity(Vec3d.ZERO);
                world.playSound(null, getX(), getY(), getZ(), SoundEvents.ENTITY_WARDEN_SONIC_CHARGE,
                        SoundCategory.HOSTILE, 2.5f, 0.85f);
            } else if (--attackTicks <= 0 || verticalCollision && attackTicks < 26) {
                finishAttack(now, 25);
            } else {
                setVelocity(0.0, Math.min(SLAM_ASCENT_SPEED, remaining), 0.0);
            }
            return;
        }
        if (attack == Attack.SLAM_CHARGE) {
            ServerPlayerEntity target = slamTarget(world);
            if (target == null) {
                finishAttack(now, 25);
                return;
            }
            getLookControl().lookAt(target, 45.0f, 45.0f);
            if (attackTicks % 4 == 0) {
                world.spawnParticles(ParticleTypes.SOUL_FIRE_FLAME, getX(), getY() + 1.6, getZ(),
                        20, 0.75, 0.75, 0.75, 0.04);
                world.spawnParticles(ParticleTypes.SOUL_FIRE_FLAME, target.getX(), target.getY() + 0.2,
                        target.getZ(), 10, 0.65, 0.25, 0.65, 0.02);
            }
            setVelocity(Vec3d.ZERO);
            if (--attackTicks <= 0) {
                // Take one snapshot of the aim point so a player can dodge after the dive begins.
                double dx = target.getX() - getX();
                double dz = target.getZ() - getZ();
                if (dx * dx + dz * dz > SLAM_RADIUS * SLAM_RADIUS) {
                    finishAttack(now, 25);
                    return;
                }
                slamAim = new Vec3d(target.getX(), Math.min(target.getY(), getY() - 1.0), target.getZ());
                lastDivePos = getPos();
                attack = Attack.SLAM_DIVE;
                attackTicks = 35;
                setVelocity(diveVelocity(getPos(), slamAim));
            }
            return;
        }
        Vec3d position = getPos();
        if (directDiveHit == null) {
            checkDirectDiveHit(world, lastDivePos, position);
        }
        lastDivePos = position;
        if (isOnGround()) {
            slamImpact(world);
            finishAttack(now, 46);
        } else if (--attackTicks <= 0) {
            finishAttack(now, 25);
        } else {
            if (horizontalCollision) {
                slamAim = new Vec3d(position.x, slamAim.y, position.z);
            }
            setVelocity(diveVelocity(position, slamAim));
        }
    }

    private boolean beginSkyLeap(ServerWorld world, ServerPlayerEntity target, long now) {
        Vec3d delta = target.getPos().subtract(getPos());
        double horizontalSquared = delta.x * delta.x + delta.z * delta.z;
        if (now < nextSkyLeapTick || delta.y < SKY_LEAP_MIN_RISE
                || horizontalSquared > SKY_LEAP_START_RANGE * SKY_LEAP_START_RANGE || !canLaunchSkyLeap(world)) {
            return false;
        }
        startAttack(world, target, Attack.SKY_WINDUP, SKY_LEAP_WINDUP_TICKS);
        nextSkyLeapTick = now + 20 * 6;
        world.playSound(null, getX(), getY(), getZ(), SoundEvents.ENTITY_WARDEN_SONIC_CHARGE,
                SoundCategory.HOSTILE, 2.2f, 1.3f);
        return true;
    }

    private boolean canLaunchSkyLeap(ServerWorld world) {
        return (isOnGround() || isTouchingWater()) && !isInLava()
                && world.isSpaceEmpty(this, getBoundingBox().stretch(0.0, 2.6, 0.0));
    }

    private void tickSkyLeap(ServerWorld world, long now) {
        PlayerEntity player = world.getPlayerByUuid(attackTarget);
        if (!(player instanceof ServerPlayerEntity target) || !isActiveParticipant(target)) {
            finishAttack(now, 20);
            return;
        }
        getLookControl().lookAt(target, 55.0f, 55.0f);
        if (attack == Attack.SKY_WINDUP) {
            if (attackTicks % 4 == 0) {
                world.spawnParticles(ParticleTypes.CLOUD, getX(), getY() + 0.35, getZ(),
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
            attackTicks = MathHelper.clamp(28 + (int) Math.ceil((target.getY() - getY()) / 2.6), 32, 110);
            lastSkyPosition = getPos();
            pursuitLeap = true;
            setNoGravity(true);
            setVelocity(skyLeapVelocity(getPos(), skyAim(target), target.isFallFlying(), false));
            world.playSound(null, getX(), getY(), getZ(), SoundEvents.ENTITY_IRON_GOLEM_ATTACK,
                    SoundCategory.HOSTILE, 2.0f, 1.1f);
            return;
        }

        Vec3d current = getPos();
        boolean contact = getBoundingBox().expand(0.45, 0.30, 0.45).intersects(target.getBoundingBox())
                || touchesDive(target.getBoundingBox(), lastSkyPosition.add(0, 1.0, 0), current.add(0, 1.0, 0));
        if (contact && canSee(target)) {
            hitHighTarget(world, target);
            finishAttack(now, 34);
            return;
        }
        if (--attackTicks <= 0 || current.y > world.getTopY() + 90.0) {
            finishAttack(now, 24);
            return;
        }
        if (attackTicks % 3 == 0) {
            world.spawnParticles(ParticleTypes.SOUL_FIRE_FLAME, current.x, current.y + 0.7, current.z,
                    7, 0.34, 0.34, 0.34, 0.02);
        }
        lastSkyPosition = current;
        setVelocity(skyLeapVelocity(current, skyAim(target), target.isFallFlying(), verticalCollision));
    }

    private static Vec3d skyAim(ServerPlayerEntity target) {
        return target.isFallFlying() ? new Vec3d(target.getX(), target.getBodyY(0.5), target.getZ())
                : target.getPos().add(0.0, 0.7, 0.0);
    }

    private static Vec3d skyLeapVelocity(Vec3d origin, Vec3d aim, boolean flying, boolean ceilingHit) {
        Vec3d offset = aim.subtract(origin);
        if (!flying && offset.y > -0.55) {
            Vec3d horizontal = offset.multiply(1.0, 0.0, 1.0);
            if (ceilingHit) {
                Vec3d away = horizontal.lengthSquared() < 0.25 ? new Vec3d(1.0, 0.0, 0.0)
                        : horizontal.normalize().negate();
                return away.multiply(1.9).add(0.0, 0.45, 0.0);
            }
            double approach = MathHelper.clamp((horizontal.length() - 6.0) * 0.35, 0.0, 1.6);
            return horizontal.normalize().multiply(approach).add(0.0, 2.65, 0.0);
        }
        return offset.normalize().multiply(Math.min(SKY_LEAP_SPEED, offset.length()));
    }

    private void hitHighTarget(ServerWorld world, ServerPlayerEntity target) {
        boolean gliding = target.isFallFlying();
        swingHand(Hand.MAIN_HAND);
        world.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.ENTITY_PLAYER_ATTACK_STRONG,
                SoundCategory.HOSTILE, 2.2f, 0.45f);
        world.spawnParticles(ParticleTypes.CRIT, target.getX(), target.getBodyY(0.5), target.getZ(),
                24, 0.45, 0.45, 0.45, 0.14);
        boolean damage = target.damage(getDamageSources().mobAttack(this), gliding ? SKY_FLIGHT_DAMAGE : SKY_GROUND_DAMAGE);
        if (gliding && damage && target.isAlive()) {
            RitualBattles.get(world).pinFlight(world, target, getUuid());
        }
    }

    private ServerPlayerEntity slamTarget(ServerWorld world) {
        PlayerEntity player = world.getPlayerByUuid(attackTarget);
        return player instanceof ServerPlayerEntity target && isActiveParticipant(target) ? target : null;
    }

    private static Vec3d diveVelocity(Vec3d position, Vec3d aim) {
        Vec3d toward = aim.subtract(position);
        if (toward.y >= -0.1) {
            return new Vec3d(0.0, -SLAM_DIVE_SPEED, 0.0);
        }
        double distance = toward.length();
        return toward.multiply(Math.min(1.0, SLAM_DIVE_SPEED / distance));
    }

    private void checkDirectDiveHit(ServerWorld world, Vec3d start, Vec3d end) {
        Box path = new Box(start, end).expand(1.1, 0.35, 1.1);
        ServerPlayerEntity victim = world.getEntitiesByClass(ServerPlayerEntity.class, path,
                        player -> isActiveParticipant(player) && canSee(player)
                                && touchesDive(player.getBoundingBox(), start, end))
                .stream().min(Comparator.comparingDouble(player -> player.squaredDistanceTo(start))).orElse(null);
        if (victim == null) {
            return;
        }
        directDiveHit = victim.getUuid();
        double previousY = victim.getVelocity().y;
        if (victim.damage(getDamageSources().mobAttack(this), SLAM_DIRECT_DAMAGE)) {
            Vec3d after = victim.getVelocity();
            if (after.y > previousY) {
                victim.setVelocity(after.x, previousY, after.z);
                victim.velocityModified = true;
            }
        }
    }

    private static boolean touchesDive(Box player, Vec3d start, Vec3d end) {
        Box catchBox = player.expand(0.65, 0.15, 0.65);
        return catchBox.contains(start) || catchBox.contains(end) || catchBox.raycast(start, end).isPresent();
    }

    private void slamImpact(ServerWorld world) {
        world.playSound(null, getX(), getY(), getZ(), SoundEvents.ENTITY_GENERIC_EXPLODE,
                SoundCategory.HOSTILE, 3.5f, 0.8f);
        world.spawnParticles(ParticleTypes.EXPLOSION, getX(), getY() + 0.35, getZ(),
                14, 2.5, 0.18, 2.5, 0.02);
        for (int i = 0; i < 24; i++) {
            double angle = i * Math.PI / 12.0;
            world.spawnParticles(ParticleTypes.CLOUD, getX() + Math.cos(angle) * SLAM_RADIUS, getY() + 0.18,
                    getZ() + Math.sin(angle) * SLAM_RADIUS, 3, 0.2, 0.12, 0.2, 0.04);
        }
        for (ServerPlayerEntity player : world.getPlayers(player -> isActiveParticipant(player)
                && squaredDistanceTo(player) <= SLAM_RADIUS * SLAM_RADIUS)) {
            if (!player.getUuid().equals(directDiveHit)
                    && player.damage(getDamageSources().mobAttack(this), SLAM_WAVE_DAMAGE)) {
                Vec3d velocity = player.getVelocity();
                player.setVelocity(velocity.x, Math.max(velocity.y, 0.68), velocity.z);
                player.velocityModified = true;
            }
        }
        breakSlamGround(world);
    }

    private void breakSlamGround(ServerWorld world) {
        if (!world.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING)) {
            return;
        }
        BlockPos center = getBlockPos().down();
        int broken = 0;
        for (BlockPos pos : BlockPos.iterate(center.add(-2, 0, -2), center.add(2, 0, 2))) {
            if (pos.equals(center) || center.getSquaredDistance(pos) > 4.0
                    || altar != null && Math.abs(pos.getX() - altar.getX()) <= 1
                    && Math.abs(pos.getZ() - altar.getZ()) <= 1) {
                continue;
            }
            BlockState state = world.getBlockState(pos);
            if (world.getWorldBorder().contains(pos) && state.isIn(SLAM_BREAKABLE) && !state.hasBlockEntity()
                    && state.getHardness(world, pos) >= 0.0f && world.breakBlock(pos, false, this) && ++broken >= 8) {
                break;
            }
        }
    }

    private void tickRush(ServerPlayerEntity target, long now) {
        if (squaredDistanceTo(target) <= RUSH_HIT_RANGE * RUSH_HIT_RANGE && canSee(target)) {
            swingHand(Hand.MAIN_HAND);
            tryAttack(target);
            finishAttack(now, RUSH_RECOVERY_TICKS);
            return;
        }
        if (attackTicks <= 0 || (attackTicks < RUSH_TICKS && horizontalCollision)) {
            finishAttack(now, RUSH_RECOVERY_TICKS);
            return;
        }
        attackTicks--;
        setVelocity(rushDirection.x * RUSH_SPEED, getVelocity().y, rushDirection.z * RUSH_SPEED);
    }

    private void finishAttack(long now, int cooldown) {
        if (attack == Attack.RUSH) {
            setVelocity(0.0, getVelocity().y, 0.0);
        }
        if (attack.isSlam()) {
            setNoGravity(false);
            setVelocity(0.0, Math.min(0.0, getVelocity().y), 0.0);
            slamAim = null;
            lastDivePos = null;
            directDiveHit = null;
        }
        if (attack.isSkyLeap()) {
            setNoGravity(false);
            setVelocity(0.0, Math.min(0.0, getVelocity().y), 0.0);
            lastSkyPosition = null;
        }
        if (attack == Attack.WIDE_SWEEP && getDataTracker().get(WIDE_SWEEP_POSE) > 0) {
            getDataTracker().set(WIDE_SWEEP_POSE, 0);
        }
        comboAttacks = null;
        comboIndex = 0;
        attack = Attack.NONE;
        attackTarget = null;
        nextAttackTick = now + Math.max(4, (cooldown * 3 + 3) / 4);
    }

    @Override
    public void onDeath(DamageSource source) {
        boolean playerVictory = playerHitTimer > 0 || source.getAttacker() instanceof ServerPlayerEntity;
        setNoGravity(false);
        pursuitLeap = false;
        getDataTracker().set(WIDE_SWEEP_POSE, 0);
        super.onDeath(source);
        if (getWorld() instanceof ServerWorld world) {
            if (altar != null && playerVictory) {
                if (source.getAttacker() instanceof ServerPlayerEntity player
                        && (participants.contains(player.getUuid()) || fallenParticipants.contains(player.getUuid()))) {
                    contributors.add(player.getUuid());
                }
                CompanionShadows.get(world).recordVictory(contributors);
            }
            world.playSound(null, getX(), getY(), getZ(), SoundEvents.BLOCK_AMETHYST_BLOCK_BREAK,
                    SoundCategory.HOSTILE, 1.8f, 0.55f);
        }
    }

    @Override
    protected void dropLoot(DamageSource source, boolean causedByPlayer) {
        super.dropLoot(source, causedByPlayer);
        pendingCrossbar = causedByPlayer;
    }

    @Override
    protected void updatePostDeath() {
        if (getWorld() instanceof ServerWorld world) {
            if (deathTime % 4 == 0 && deathTime < TROPHY_DROP_TICK) {
                world.spawnParticles(ParticleTypes.SOUL_FIRE_FLAME, getX(), getY() + 1.0, getZ(),
                        20, 0.6, 0.65, 0.6, 0.06);
            }
            if (deathTime >= TROPHY_DROP_TICK && pendingCrossbar) {
                pendingCrossbar = false;
                if (world.getGameRules().getBoolean(GameRules.DO_MOB_LOOT)) {
                    dropStack(new ItemStack(MahoragaRitual.BROKEN_CROSSBAR));
                }
            }
        }
        super.updatePostDeath();
    }

    @Override
    public void onStartedTrackingBy(ServerPlayerEntity player) {
        super.onStartedTrackingBy(player);
        bossBar.setPercent(getHealth() / getMaxHealth());
        refreshPhaseBar();
        bossBar.addPlayer(player);
    }

    @Override
    public void onStoppedTrackingBy(ServerPlayerEntity player) {
        super.onStoppedTrackingBy(player);
        bossBar.removePlayer(player);
    }

    @Override
    public void remove(RemovalReason reason) {
        if (getWorld() instanceof ServerWorld world) {
            bossBar.clearPlayers();
            if (altar != null && reason.shouldDestroy()) {
                RitualBattles.get(world).end(world, altar, getUuid());
            }
        }
        super.remove(reason);
    }

    @Override
    public void writeCustomDataToNbt(NbtCompound nbt) {
        super.writeCustomDataToNbt(nbt);
        if (altar != null) {
            nbt.putLong("RitualAltar", altar.asLong());
        }
        nbt.putInt("Phase", phase);
        nbt.putInt("ProjectileAdaptation", projectileAdaptation);
        nbt.putBoolean("PendingCrossbar", pendingCrossbar);
        nbt.put("Participants", RitualBattles.writeRoster(participants));
        nbt.put("FallenParticipants", RitualBattles.writeRoster(fallenParticipants));
        nbt.put("Contributors", RitualBattles.writeRoster(contributors));
        nbt.putLong("ReturnUntil", returnUntil);
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        altar = nbt.contains("RitualAltar", NbtElement.LONG_TYPE)
                ? BlockPos.fromLong(nbt.getLong("RitualAltar")) : null;
        phase = nbt.contains("Phase", NbtElement.INT_TYPE) ? MathHelper.clamp(nbt.getInt("Phase"), 1, 3)
                : nbt.getBoolean("PhaseTwo") ? 2 : 1;
        getDataTracker().set(WHEEL_TURNS, phase - 1);
        projectileAdaptation = phase == 3 ? MathHelper.clamp(nbt.getInt("ProjectileAdaptation"),
                0, MAX_PROJECTILE_ADAPTATION) : 0;
        pendingCrossbar = nbt.getBoolean("PendingCrossbar");
        setNoGravity(false);
        refreshPhaseBar();
        participants.clear();
        participants.addAll(RitualBattles.readRoster(nbt, "Participants"));
        fallenParticipants.clear();
        fallenParticipants.addAll(RitualBattles.readRoster(nbt, "FallenParticipants"));
        contributors.clear();
        contributors.addAll(RitualBattles.readRoster(nbt, "Contributors"));
        returnUntil = participants.isEmpty() ? nbt.getLong("ReturnUntil") : 0L;
    }
}
