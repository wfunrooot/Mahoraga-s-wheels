package com.example.mahoragaswheels.boss;

import java.util.UUID;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ai.goal.SwimGoal;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

/** A temporary manifestation. Ownership and the victory gate live in CompanionShadows. */
public final class MahoragaCompanion extends PathAwareEntity {
    private UUID owner;

    public MahoragaCompanion(EntityType<? extends MahoragaCompanion> type, World world) {
        super(type, world);
        setPersistent();
    }

    static DefaultAttributeContainer.Builder createAttributes() {
        return createMobAttributes()
                .add(EntityAttributes.GENERIC_MAX_HEALTH, 80.0)
                .add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.34)
                .add(EntityAttributes.GENERIC_FOLLOW_RANGE, 32.0);
    }

    @Override
    protected void initGoals() {
        goalSelector.add(0, new SwimGoal(this));
    }

    void bind(UUID owner) {
        this.owner = owner;
    }

    @Override
    protected void mobTick() {
        super.mobTick();
        if (!(getWorld() instanceof ServerWorld world) || !isAlive()) {
            return;
        }
        ServerPlayerEntity player = owner == null ? null : world.getServer().getPlayerManager().getPlayer(owner);
        if (player == null || player.getWorld() != world || !player.isAlive() || player.isSpectator()) {
            goToShadow();
            return;
        }
        double distance = squaredDistanceTo(player);
        if (distance <= 9.0) {
            getNavigation().stop();
        } else if (age % 10 == 0) {
            if (distance >= 16.0 * 16.0 && positionNear(world, player)) {
                getNavigation().stop();
                setVelocity(Vec3d.ZERO);
            } else {
                getNavigation().startMovingTo(player, 1.1);
            }
        }
    }

    boolean positionNear(ServerWorld world, ServerPlayerEntity player) {
        Direction side = player.getHorizontalFacing().getOpposite();
        for (int i = 0; i < 4; i++, side = side.rotateYClockwise()) {
            BlockPos base = player.getBlockPos().offset(side, 3);
            for (int dy = 0; dy <= 2; dy++) {
                BlockPos feet = base.add(0, dy == 2 ? -1 : dy, 0);
                BlockPos floor = feet.down();
                if (!world.isInBuildLimit(feet.up(3)) || !world.getWorldBorder().contains(feet)
                        || !world.getBlockState(floor).isSideSolidFullSquare(world, floor, Direction.UP)) {
                    continue;
                }
                Vec3d position = Vec3d.ofBottomCenter(feet);
                var box = getBoundingBox().offset(position.subtract(getPos()));
                if (world.isSpaceEmpty(this, box) && world.getOtherEntities(this, box,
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
    public void remove(RemovalReason reason) {
        if (owner != null && getWorld() instanceof ServerWorld world) {
            CompanionShadows.get(world).clearActive(owner, this);
        }
        super.remove(reason);
    }
}
