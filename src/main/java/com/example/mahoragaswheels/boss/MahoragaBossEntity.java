package com.example.mahoragaswheels.boss;

import com.example.mahoragaswheels.MahoragasWheels;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ai.goal.SwimGoal;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.boss.BossBar;
import net.minecraft.entity.boss.ServerBossBar;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameRules;
import net.minecraft.world.World;

public final class MahoragaBossEntity extends HostileEntity {
    private static final float PHASE_TWO_HEALTH = 0.70f;
    private static final double ARENA_RADIUS = 32.0;
    private static final double SLASH_RANGE = 3.6;
    private static final double THRUST_RANGE = 5.2;
    private static final double THROW_RANGE = 20.0;
    private static final double SLAM_RADIUS = 32.0;
    private static final int BLOCK_THROW_WINDUP_TICKS = 13;
    private static final int SLAM_WINDUP_TICKS = 16;
    private static final int SLAM_CHARGE_TICKS = 16;
    private static final double SLAM_DIVE_SPEED = 1.85;
    private static final double RUSH_RANGE = 12.0;
    private static final double RUSH_HIT_RANGE = 2.6;
    private static final double RUSH_SPEED = 1.10;
    private static final int RUSH_TICKS = 10;
    private static final int SLASH_RECOVERY_TICKS = 20;
    private static final int RUSH_RECOVERY_TICKS = 34;
    private static final int PARTICIPANT_TICKS = 20 * 45;
    private static final int ABANDONED_TICKS = 20 * 120;
    private static final String PHASE_TITLE = "boss.mahoragas_wheels.phase";
    private static final TagKey<Block> SLAM_BREAKABLE = TagKey.of(
            RegistryKeys.BLOCK, new Identifier(MahoragasWheels.MOD_ID, "slam_breakable"));

    private final ServerBossBar bossBar = new ServerBossBar(
            Text.translatable(PHASE_TITLE, getDisplayName(), 1), BossBar.Color.YELLOW, BossBar.Style.PROGRESS);
    private final Map<UUID, Long> participants = new HashMap<>();
    private BlockPos altar;
    private long lastEngagement;
    private long nextAttackTick;
    private long nextThrustTick;
    private long nextThrowTick;
    private long nextSlamTick;
    private boolean phaseTwo;
    private Attack attack = Attack.NONE;
    private UUID attackTarget;
    private int attackTicks;
    private Vec3d rushDirection = Vec3d.ZERO;
    private Vec3d thrustDirection = Vec3d.ZERO;
    private double slamStartY;

    private enum Attack {
        NONE, SLASH, RUSH_WINDUP, RUSH, THRUST, BLOCK_THROW,
        SLAM_WINDUP, SLAM_ASCENT, SLAM_CHARGE, SLAM_DIVE;

        boolean isSlam() {
            return this == SLAM_WINDUP || this == SLAM_ASCENT || this == SLAM_CHARGE || this == SLAM_DIVE;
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
                .add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.30)
                .add(EntityAttributes.GENERIC_KNOCKBACK_RESISTANCE, 0.85)
                .add(EntityAttributes.GENERIC_FOLLOW_RANGE, ARENA_RADIUS);
    }

    @Override
    protected void initGoals() {
        goalSelector.add(0, new SwimGoal(this));
    }

    void beginBattle(BlockPos altar, ServerPlayerEntity summoner) {
        this.altar = altar.toImmutable();
        lastEngagement = getWorld().getTime();
        participants.put(summoner.getUuid(), lastEngagement + PARTICIPANT_TICKS);
    }

    private void engage(ServerPlayerEntity player) {
        if (isEligible(player)) {
            long now = getWorld().getTime();
            participants.put(player.getUuid(), now + PARTICIPANT_TICKS);
            lastEngagement = now;
        }
    }

    @Override
    public boolean damage(DamageSource source, float amount) {
        boolean damaged = super.damage(source, amount);
        if (damaged && source.getAttacker() instanceof ServerPlayerEntity player) {
            engage(player);
        }
        return damaged;
    }

    @Override
    public boolean canUsePortals() {
        return false;
    }

    @Override
    public boolean handleFallDamage(float fallDistance, float damageMultiplier, DamageSource source) {
        return attack != Attack.SLAM_DIVE && super.handleFallDamage(fallDistance, damageMultiplier, source);
    }

    @Override
    protected void mobTick() {
        super.mobTick();
        if (!(getWorld() instanceof ServerWorld world) || !isAlive()) {
            return;
        }
        long now = world.getTime();
        updatePhase(world, now);
        ServerPlayerEntity target = nearestParticipant(world, now);
        setTarget(target);
        if (attack.isSlam()) {
            if (target != null) {
                lastEngagement = now;
            }
            tickSlam(world, now);
            return;
        }
        if (target == null) {
            if (attack != Attack.NONE) {
                finishAttack(now, 15);
            }
            if (altar != null && now - lastEngagement >= ABANDONED_TICKS) {
                discard();
                return;
            }
            returnToAltar(now);
            return;
        }

        lastEngagement = now;
        if (altar != null && !altar.isWithinDistance(getPos(), ARENA_RADIUS + 2.0)) {
            if (attack != Attack.NONE) {
                finishAttack(now, 15);
            }
            returnToAltar(now);
            return;
        }
        if (attack != Attack.NONE) {
            tickAttack(world, now);
            return;
        }

        getLookControl().lookAt(target, 35.0f, 35.0f);
        double distance = squaredDistanceTo(target);
        if (now >= nextAttackTick && canSee(target)) {
            if (phaseTwo && beginPhaseTwoAttack(world, target, distance, now)) {
                return;
            }
            if (distance <= SLASH_RANGE * SLASH_RANGE) {
                startAttack(world, target, Attack.SLASH, 10);
                return;
            }
            if (distance <= RUSH_RANGE * RUSH_RANGE && isOnGround()) {
                startAttack(world, target, Attack.RUSH_WINDUP, 14);
                return;
            }
        }
        if (distance <= SLASH_RANGE * SLASH_RANGE) {
            getNavigation().stop();
        } else if (now % 8 == 0) {
            getNavigation().startMovingTo(target, 1.0);
        }
    }

    private void updatePhase(ServerWorld world, long now) {
        float percent = getHealth() / getMaxHealth();
        bossBar.setPercent(percent);
        if (!phaseTwo && percent <= PHASE_TWO_HEALTH) {
            phaseTwo = true;
            refreshPhaseBar();
            nextThrowTick = now + 30;
            nextSlamTick = now + 85;
            world.playSound(null, getX(), getY(), getZ(), SoundEvents.ENTITY_WARDEN_ROAR,
                    SoundCategory.HOSTILE, 1.4f, 1.15f);
            world.spawnParticles(ParticleTypes.SOUL_FIRE_FLAME, getX(), getY() + 1.7, getZ(),
                    36, 0.55, 0.8, 0.55, 0.05);
        }
    }

    private void refreshPhaseBar() {
        bossBar.setName(Text.translatable(PHASE_TITLE, getDisplayName(), phaseTwo ? 2 : 1));
        bossBar.setColor(phaseTwo ? BossBar.Color.PURPLE : BossBar.Color.YELLOW);
    }

    private boolean beginPhaseTwoAttack(ServerWorld world, ServerPlayerEntity target, double distance, long now) {
        if (now >= nextSlamTick && distance <= 18.0 * 18.0 && isOnGround()
                && world.isSpaceEmpty(this, getBoundingBox().stretch(0.0, 3.0, 0.0))) {
            startAttack(world, target, Attack.SLAM_WINDUP, SLAM_WINDUP_TICKS);
            nextSlamTick = now + 20 * 16;
            world.playSound(null, getX(), getY(), getZ(), SoundEvents.BLOCK_BEACON_POWER_SELECT,
                    SoundCategory.HOSTILE, 3.0f, 0.65f);
            return true;
        }
        if (now >= nextThrowTick && distance >= 5.5 * 5.5 && distance <= THROW_RANGE * THROW_RANGE) {
            startAttack(world, target, Attack.BLOCK_THROW, BLOCK_THROW_WINDUP_TICKS);
            nextThrowTick = now + 20 * 6;
            return true;
        }
        if (now >= nextThrustTick && distance <= THRUST_RANGE * THRUST_RANGE) {
            thrustDirection = target.getPos().subtract(getPos()).multiply(1.0, 0.0, 1.0).normalize();
            startAttack(world, target, Attack.THRUST, 13);
            nextThrustTick = now + 20 * 4;
            return true;
        }
        return false;
    }

    private ServerPlayerEntity nearestParticipant(ServerWorld world, long now) {
        participants.values().removeIf(until -> until < now);
        ServerPlayerEntity nearest = null;
        double nearestDistance = ARENA_RADIUS * ARENA_RADIUS;
        for (UUID uuid : participants.keySet()) {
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
                && player.getWorld() == getWorld()
                && (altar == null || altar.isWithinDistance(player.getPos(), ARENA_RADIUS));
    }

    boolean isActiveParticipant(ServerPlayerEntity player) {
        return isAlive() && isEligible(player)
                && participants.getOrDefault(player.getUuid(), -1L) >= getWorld().getTime();
    }

    private void returnToAltar(long now) {
        if (altar != null && !altar.isWithinDistance(getPos(), 3.0)) {
            if (now % 8 == 0) {
                Vec3d home = Vec3d.ofBottomCenter(altar.up());
                getNavigation().startMovingTo(home.x, home.y, home.z, 1.0);
            }
        } else {
            getNavigation().stop();
        }
    }

    private void startAttack(ServerWorld world, ServerPlayerEntity target, Attack type, int windupTicks) {
        getNavigation().stop();
        attackTarget = target.getUuid();
        attack = type;
        attackTicks = windupTicks;
        getLookControl().lookAt(target, 45.0f, 45.0f);
        playSound(SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, 1.0f, type == Attack.SLASH ? 1.1f : 0.65f);
        world.spawnParticles(ParticleTypes.SOUL, getX(), getY() + 1.8, getZ(),
                type == Attack.SLASH ? 5 : 14, 0.42, 0.45, 0.42, 0.025);
        if (type == Attack.THRUST) {
            for (int step = 1; step <= 5; step++) {
                Vec3d point = getPos().add(thrustDirection.multiply(step)).add(0.0, 1.4, 0.0);
                world.spawnParticles(ParticleTypes.END_ROD, point.x, point.y, point.z, 1, 0, 0, 0, 0);
            }
        } else if (type == Attack.BLOCK_THROW) {
            BlockState ground = world.getBlockState(getBlockPos().down());
            world.spawnParticles(new BlockStateParticleEffect(ParticleTypes.BLOCK, ground),
                    getX(), getY() + 0.9, getZ(), 16, 0.40, 0.35, 0.40, 0.10);
            playSound(SoundEvents.BLOCK_STONE_PLACE, 1.2f, 0.65f);
        }
    }

    private void tickAttack(ServerWorld world, long now) {
        PlayerEntity player = world.getPlayerByUuid(attackTarget);
        if (!(player instanceof ServerPlayerEntity target) || !isEligible(target)) {
            finishAttack(now, 15);
            return;
        }
        if (attack == Attack.RUSH) {
            tickRush(target, now);
            return;
        }

        if (attack != Attack.THRUST) {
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
            finishAttack(now, SLASH_RECOVERY_TICKS);
        } else if (attack == Attack.THRUST) {
            thrust(world, target);
            finishAttack(now, 23);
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
        MahoragaThrownBlock projectile = MahoragaRitual.THROWN_BLOCK.create(world);
        if (projectile == null) {
            return;
        }
        BlockPos ground = getBlockPos().down();
        BlockState state = world.getBlockState(ground);
        if (state.isFullCube(world, ground) && !state.hasBlockEntity() && state.getHardness(world, ground) >= 0.0f
                && state.getBlock().asItem() != Items.AIR) {
            projectile.setItem(new ItemStack(state.getBlock()));
        }
        projectile.setOwner(this);
        Vec3d toward = target.getPos().subtract(getPos()).multiply(1.0, 0.0, 1.0).normalize();
        projectile.setPosition(getPos().add(toward.multiply(0.8)).add(0.0, 2.15, 0.0));
        double dx = target.getX() - projectile.getX();
        double dz = target.getZ() - projectile.getZ();
        double distance = Math.sqrt(dx * dx + dz * dz);
        double dy = target.getBodyY(0.55) - projectile.getY() + distance * 0.16;
        projectile.setVelocity(dx, dy, dz, 1.55f, 0.0f);
        if (world.spawnEntity(projectile)) {
            swingHand(Hand.MAIN_HAND);
            playSound(SoundEvents.ENTITY_IRON_GOLEM_ATTACK, 1.2f, 0.60f);
        }
    }

    private void tickSlam(ServerWorld world, long now) {
        if (attack == Attack.SLAM_WINDUP) {
            if (--attackTicks <= 0) {
                slamStartY = getY();
                attack = Attack.SLAM_ASCENT;
                attackTicks = 22;
                setVelocity(0.0, 0.95, 0.0);
            }
            return;
        }
        if (attack == Attack.SLAM_ASCENT) {
            if (--attackTicks <= 0 || getVelocity().y <= 0.12 || verticalCollision && attackTicks < 20) {
                if (getY() - slamStartY < 1.5) {
                    finishAttack(now, 25);
                    return;
                }
                attack = Attack.SLAM_CHARGE;
                attackTicks = SLAM_CHARGE_TICKS;
                setNoGravity(true);
                setVelocity(Vec3d.ZERO);
                world.playSound(null, getX(), getY(), getZ(), SoundEvents.ENTITY_WARDEN_SONIC_CHARGE,
                        SoundCategory.HOSTILE, 2.5f, 0.85f);
            }
            return;
        }
        if (attack == Attack.SLAM_CHARGE) {
            if (attackTicks % 4 == 0) {
                world.spawnParticles(ParticleTypes.SOUL_FIRE_FLAME, getX(), getY() + 1.6, getZ(),
                        20, 0.75, 0.75, 0.75, 0.04);
            }
            setVelocity(Vec3d.ZERO);
            if (--attackTicks <= 0) {
                attack = Attack.SLAM_DIVE;
                attackTicks = 35;
                setNoGravity(false);
                setVelocity(0.0, -SLAM_DIVE_SPEED, 0.0);
            }
            return;
        }
        if (isOnGround()) {
            slamImpact(world);
            finishAttack(now, 46);
        } else if (--attackTicks <= 0) {
            finishAttack(now, 25);
        }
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
        for (ServerPlayerEntity player : world.getPlayers(player -> player.isAlive() && !player.isCreative()
                && !player.isSpectator() && squaredDistanceTo(player) <= SLAM_RADIUS * SLAM_RADIUS)) {
            if (player.damage(getDamageSources().mobAttack(this), 18.0f)) {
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
        }
        attack = Attack.NONE;
        attackTarget = null;
        nextAttackTick = now + cooldown;
    }

    @Override
    public void onDeath(DamageSource source) {
        setNoGravity(false);
        super.onDeath(source);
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
                RitualBattles.get(world).end(altar, getUuid());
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
        nbt.putLong("LastEngagement", lastEngagement);
        nbt.putBoolean("PhaseTwo", phaseTwo);
        NbtList saved = new NbtList();
        participants.forEach((uuid, until) -> {
            NbtCompound entry = new NbtCompound();
            entry.putUuid("Player", uuid);
            entry.putLong("Until", until);
            saved.add(entry);
        });
        nbt.put("Participants", saved);
    }

    @Override
    public void readCustomDataFromNbt(NbtCompound nbt) {
        super.readCustomDataFromNbt(nbt);
        altar = nbt.contains("RitualAltar", NbtElement.LONG_TYPE)
                ? BlockPos.fromLong(nbt.getLong("RitualAltar")) : null;
        lastEngagement = nbt.getLong("LastEngagement");
        phaseTwo = nbt.getBoolean("PhaseTwo");
        setNoGravity(false);
        refreshPhaseBar();
        participants.clear();
        NbtList saved = nbt.getList("Participants", NbtElement.COMPOUND_TYPE);
        for (int i = 0; i < saved.size(); i++) {
            NbtCompound entry = saved.getCompound(i);
            if (entry.containsUuid("Player")) {
                participants.put(entry.getUuid("Player"), entry.getLong("Until"));
            }
        }
    }
}
