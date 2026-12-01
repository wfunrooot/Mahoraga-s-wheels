package com.example.mahoragaswheels.boss;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ai.goal.SwimGoal;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.boss.BossBar;
import net.minecraft.entity.boss.ServerBossBar;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.mob.HostileEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

public final class MahoragaBossEntity extends HostileEntity {
    private static final double ARENA_RADIUS = 32.0;
    private static final double SLASH_RANGE = 3.6;
    private static final double RUSH_RANGE = 12.0;
    private static final double RUSH_HIT_RANGE = 2.6;
    private static final double RUSH_SPEED = 1.10;
    private static final int RUSH_TICKS = 10;
    private static final int SLASH_RECOVERY_TICKS = 20;
    private static final int RUSH_RECOVERY_TICKS = 34;
    private static final int PARTICIPANT_TICKS = 20 * 45;
    private static final int ABANDONED_TICKS = 20 * 120;
    private static final String PHASE_TITLE = "boss.mahoragas_wheels.phase";

    private final ServerBossBar bossBar = new ServerBossBar(
            Text.translatable(PHASE_TITLE, getDisplayName(), 1), BossBar.Color.YELLOW, BossBar.Style.PROGRESS);
    private final Map<UUID, Long> participants = new HashMap<>();
    private BlockPos altar;
    private long lastEngagement;
    private long nextAttackTick;
    private Attack attack = Attack.NONE;
    private UUID attackTarget;
    private int attackTicks;
    private Vec3d rushDirection = Vec3d.ZERO;

    private enum Attack { NONE, SLASH, RUSH_WINDUP, RUSH }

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
    protected void mobTick() {
        super.mobTick();
        if (!(getWorld() instanceof ServerWorld world) || !isAlive()) {
            return;
        }
        bossBar.setPercent(getHealth() / getMaxHealth());
        long now = world.getTime();
        ServerPlayerEntity target = nearestParticipant(world, now);
        setTarget(target);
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

        getLookControl().lookAt(target, 45.0f, 45.0f);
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
        } else if (squaredDistanceTo(target) <= RUSH_RANGE * RUSH_RANGE && canSee(target)) {
            rushDirection = target.getPos().subtract(getPos()).multiply(1.0, 0.0, 1.0).normalize();
            attack = Attack.RUSH;
            attackTicks = RUSH_TICKS;
            playSound(SoundEvents.ENTITY_IRON_GOLEM_ATTACK, 1.1f, 0.7f);
            tickRush(target, now);
        } else {
            finishAttack(now, 16);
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
        attack = Attack.NONE;
        attackTarget = null;
        nextAttackTick = now + cooldown;
    }

    @Override
    public void onStartedTrackingBy(ServerPlayerEntity player) {
        super.onStartedTrackingBy(player);
        bossBar.setPercent(getHealth() / getMaxHealth());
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
