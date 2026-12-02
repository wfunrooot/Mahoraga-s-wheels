package com.example.mahoragaswheels.boss;

import net.minecraft.block.Block;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.projectile.thrown.ThrownItemEntity;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.particle.BlockStateParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

public final class MahoragaThrownBlock extends ThrownItemEntity {
    private static final float IMPACT_DAMAGE = 17.0f;
    static final float FLIGHT_GRAVITY = 0.045f;
    private float damage = IMPACT_DAMAGE;
    private Vec3d commandOrigin;
    private double commandRangeSquared;

    public MahoragaThrownBlock(EntityType<? extends MahoragaThrownBlock> type, World world) {
        super(type, world);
    }

    @Override
    protected Item getDefaultItem() {
        return Items.COBBLESTONE;
    }

    @Override
    protected float getGravity() {
        return FLIGHT_GRAVITY;
    }

    void setCommandThrow(Vec3d origin, double range, float damage) {
        commandOrigin = origin;
        commandRangeSquared = range * range;
        this.damage = damage;
    }

    @Override
    protected boolean canHit(Entity entity) {
        if (!super.canHit(entity)) {
            return false;
        }
        Entity thrower = getOwner();
        if (commandOrigin != null && thrower instanceof MahoragaCompanion companion) {
            return companion.canHitCommandThrow(entity);
        }
        if (!(entity instanceof ServerPlayerEntity player)) {
            return false;
        }
        return (thrower instanceof MahoragaBossEntity boss && boss.isActiveParticipant(player))
                || (thrower instanceof MahoragaCompanion companion && companion.canThrowAt(player));
    }

    @Override
    protected void onEntityHit(EntityHitResult hit) {
        super.onEntityHit(hit);
        if (getWorld() instanceof ServerWorld && canHit(hit.getEntity())) {
            hit.getEntity().damage(getDamageSources().thrown(this, getOwner()), damage);
        }
    }

    @Override
    protected void onCollision(HitResult hit) {
        if (commandOrigin != null && hit.getPos().squaredDistanceTo(commandOrigin) > commandRangeSquared) {
            discard();
            return;
        }
        super.onCollision(hit);
        if (getWorld() instanceof ServerWorld world) {
            var state = Block.getBlockFromItem(getStack().getItem()).getDefaultState();
            world.spawnParticles(new BlockStateParticleEffect(ParticleTypes.BLOCK, state),
                    getX(), getY(), getZ(), 16, 0.25, 0.25, 0.25, 0.15);
            playSound(SoundEvents.BLOCK_STONE_BREAK, 1.0f, 0.65f);
            discard();
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (!getWorld().isClient && (age >= 70 || (commandOrigin != null
                && getPos().squaredDistanceTo(commandOrigin) > commandRangeSquared))) {
            discard();
        }
    }
}
