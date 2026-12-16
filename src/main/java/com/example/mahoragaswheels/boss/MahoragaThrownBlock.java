package com.example.mahoragaswheels.boss;

import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public final class MahoragaThrownBlock extends ThrowableItemProjectile {
    private static final float IMPACT_DAMAGE = 17.0f;
    static final float FLIGHT_GRAVITY = 0.045f;
    private float damage = IMPACT_DAMAGE;
    private boolean guardianAttack;
    private Vec3 commandOrigin;
    private double commandRangeSquared;

    public MahoragaThrownBlock(EntityType<? extends MahoragaThrownBlock> type, Level world) {
        super(type, world);
    }

    @Override
    protected Item getDefaultItem() {
        return Items.COBBLESTONE;
    }

    @Override
    protected double getDefaultGravity() {
        return FLIGHT_GRAVITY;
    }

    void setCommandThrow(Vec3 origin, double range, float damage) {
        commandOrigin = origin;
        commandRangeSquared = range * range;
        this.damage = damage;
    }

    void setGuardianThrow(Vec3 origin, float power) {
        setCommandThrow(origin, 32, power);
        guardianAttack = true;
    }

    @Override
    protected boolean canHitEntity(Entity entity) {
        if (!super.canHitEntity(entity)) {
            return false;
        }
        Entity thrower = getOwner();
        if (guardianAttack) return thrower instanceof MahoragaCompanion companion
                && entity instanceof net.minecraft.world.entity.LivingEntity living && companion.guardTarget(living);
        if (commandOrigin != null && thrower instanceof MahoragaCompanion companion) {
            return companion.canHitCommandThrow(entity);
        }
        if (!(entity instanceof ServerPlayer player)) {
            return false;
        }
        return (thrower instanceof MahoragaBossEntity boss && boss.isActiveParticipant(player))
                || (thrower instanceof MahoragaCompanion companion && companion.canThrowAt(player));
    }

    @Override
    protected void onHitEntity(EntityHitResult hit) {
        super.onHitEntity(hit);
        if (level() instanceof ServerLevel && canHitEntity(hit.getEntity())) {
            var source = guardianAttack && getOwner() instanceof MahoragaCompanion pet
                    ? damageSources().mobAttack(pet) : damageSources().thrown(this, getOwner());
            hit.getEntity().hurtOrSimulate(source, damage);
        }
    }

    @Override
    protected void onHit(HitResult hit) {
        if (commandOrigin != null && hit.getLocation().distanceToSqr(commandOrigin) > commandRangeSquared) {
            discard();
            return;
        }
        super.onHit(hit);
        if (level() instanceof ServerLevel world) {
            var state = Block.byItem(getItem().getItem()).defaultBlockState();
            world.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state),
                    getX(), getY(), getZ(), 16, 0.25, 0.25, 0.25, 0.15);
            playSound(SoundEvents.STONE.breakSound().orElseThrow().value(), 1.0f, 0.65f);
            discard();
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide() && (tickCount >= 70 || (commandOrigin != null
                && position().distanceToSqr(commandOrigin) > commandRangeSquared))) {
            discard();
        }
    }
}
