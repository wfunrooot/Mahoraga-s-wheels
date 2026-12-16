package com.example.mahoragaswheels.boss;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.hurtingprojectile.AbstractHurtingProjectile;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.entity.projectile.LlamaSpit;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ShulkerBullet;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

final class CompanionProjectileGuard {
    private static final double DETECTION_RANGE = 14.0;
    private static final double PREDICTION_TICKS = 4.0;
    private static final double SWING_REACH = 2.5;
    private static final double LUNGE_SPEED = 1.15;
    private static final int PARRY_COOLDOWN_TICKS = 6;

    private long nextParryTick;

    boolean guard(MahoragaCompanion companion, ServerLevel world, ServerPlayer owner) {
        long now = world.getGameTime();
        if (now < nextParryTick || owner.isCreative()) {
            return false;
        }
        Vec3 guardCenter = companion.getBoundingBox().getCenter();
        AABB playerHitbox = owner.getBoundingBox().inflate(0.35);
        Projectile threat = null;
        Vec3 intercept = null;
        double interceptTime = 0.0;
        double earliestImpact = Double.POSITIVE_INFINITY;
        for (Projectile projectile : world.getEntitiesOfClass(Projectile.class,
                playerHitbox.inflate(DETECTION_RANGE), candidate -> canIntercept(candidate, companion, owner))) {
            Vec3 start = projectile.position();
            Vec3 velocity = projectile.getDeltaMovement();
            Vec3 impact = predictedImpact(start, velocity, playerHitbox);
            if (impact == null) {
                continue;
            }
            double timeToImpact = start.distanceTo(impact) / velocity.length();
            if (timeToImpact >= earliestImpact || !hasClearShot(world, projectile, start, impact)) {
                continue;
            }
            double timeToPoint = Math.clamp(guardCenter.subtract(start).dot(velocity)
                    / velocity.lengthSqr(), 0.0, Math.max(0.0, timeToImpact - 0.10));
            Vec3 point = start.add(velocity.scale(timeToPoint));
            double gap = guardCenter.distanceTo(point) - SWING_REACH;
            if (gap > Math.floor(timeToPoint) * LUNGE_SPEED || !hasClearShot(world, companion, guardCenter, point)) {
                continue;
            }
            threat = projectile;
            intercept = point;
            interceptTime = timeToPoint;
            earliestImpact = timeToImpact;
        }
        if (threat == null) {
            return false;
        }
        Vec3 offset = intercept.subtract(guardCenter);
        double distance = offset.length();
        if (distance > SWING_REACH) {
            Vec3 step = offset.scale(Math.min(distance - SWING_REACH + 0.2, LUNGE_SPEED) / distance);
            if (world.getBlockCollisions(companion, companion.getBoundingBox().expandTowards(step)).iterator().hasNext()) {
                return false;
            }
            companion.getNavigation().stop();
            companion.getLookControl().setLookAt(threat, 65.0f, 50.0f);
            companion.setDeltaMovement(step);
        } else if (interceptTime <= 1.15) {
            parry(companion, world, owner, threat, intercept);
            nextParryTick = now + PARRY_COOLDOWN_TICKS;
        } else {
            companion.getNavigation().stop();
            companion.getLookControl().setLookAt(threat, 65.0f, 50.0f);
            companion.setDeltaMovement(Vec3.ZERO);
        }
        return true;
    }

    private static Vec3 predictedImpact(Vec3 start, Vec3 velocity, AABB target) {
        if (velocity.lengthSqr() < 0.0064) {
            return null;
        }
        if (target.contains(start)) {
            return start;
        }
        return target.clip(start, start.add(velocity.scale(PREDICTION_TICKS))).orElse(null);
    }

    private static boolean canIntercept(Projectile projectile, MahoragaCompanion companion,
                                        ServerPlayer owner) {
        if (!(projectile instanceof AbstractArrow || projectile instanceof AbstractHurtingProjectile
                || projectile instanceof ShulkerBullet || projectile instanceof LlamaSpit
                || projectile instanceof MahoragaThrownBlock
                || (projectile instanceof FireworkRocketEntity rocket && rocket.isShotAtAngle()))) {
            return false;
        }
        Entity shooter = projectile.getOwner();
        if (shooter == owner || shooter == companion || (shooter != null && owner.isAlliedTo(shooter))
                || (shooter instanceof TamableAnimal tameable && tameable.isOwnedBy(owner))) {
            return false;
        }
        if (shooter instanceof ServerPlayer player) {
            return MahoragaCompanion.canThrowAt(owner, player);
        }
        if (shooter instanceof MahoragaBossEntity boss) {
            return boss.isActiveParticipant(owner);
        }
        if (shooter instanceof MahoragaCompanion other) {
            return other.canThrowAt(owner);
        }
        return shooter == null || shooter instanceof Mob;
    }

    private static boolean hasClearShot(ServerLevel world, Entity entity, Vec3 from, Vec3 to) {
        return world.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, entity)).getType() == HitResult.Type.MISS;
    }

    private static void parry(MahoragaCompanion companion, ServerLevel world, ServerPlayer owner,
                              Projectile projectile, Vec3 intercept) {
        companion.getLookControl().setLookAt(projectile, 65.0f, 50.0f);
        companion.gesture(MahoragaBossEntity.Motion.GUARD, 9);
        companion.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT);
        if (projectile instanceof AbstractArrow) {
            Vec3 relative = projectile.position().subtract(owner.position());
            Vec3 away = new Vec3(relative.x, 0.0, relative.z).normalize();
            if (away.lengthSqr() == 0.0) {
                away = new Vec3(1.0, 0.0, 0.0);
            }
            projectile.shoot(away.x * 0.45 - away.z, 0.55, away.z * 0.45 + away.x, 1.25f, 0.0f);
            projectile.needsSync = true;
        } else {
            projectile.discard();
        }
        world.sendParticles(ParticleTypes.SWEEP_ATTACK, intercept.x, intercept.y, intercept.z, 1, 0, 0, 0, 0);
        companion.playSound(SoundEvents.SHIELD_BLOCK, 0.85f, 1.15f);
    }
}
