package com.example.mahoragaswheels.boss;

import net.minecraft.entity.Entity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.passive.TameableEntity;
import net.minecraft.entity.projectile.ExplosiveProjectileEntity;
import net.minecraft.entity.projectile.FireworkRocketEntity;
import net.minecraft.entity.projectile.LlamaSpitEntity;
import net.minecraft.entity.projectile.PersistentProjectileEntity;
import net.minecraft.entity.projectile.ProjectileEntity;
import net.minecraft.entity.projectile.ShulkerBulletEntity;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

final class CompanionProjectileGuard {
    private static final double DETECTION_RANGE = 14.0;
    private static final double PREDICTION_TICKS = 4.0;
    private static final double SWING_REACH = 2.5;
    private static final double LUNGE_SPEED = 1.15;
    private static final int PARRY_COOLDOWN_TICKS = 6;

    private long nextParryTick;

    boolean guard(MahoragaCompanion companion, ServerWorld world, ServerPlayerEntity owner) {
        long now = world.getTime();
        if (now < nextParryTick || owner.isCreative()) {
            return false;
        }
        Vec3d guardCenter = companion.getBoundingBox().getCenter();
        Box playerHitbox = owner.getBoundingBox().expand(0.35);
        ProjectileEntity threat = null;
        Vec3d intercept = null;
        double interceptTime = 0.0;
        double earliestImpact = Double.POSITIVE_INFINITY;
        for (ProjectileEntity projectile : world.getEntitiesByClass(ProjectileEntity.class,
                playerHitbox.expand(DETECTION_RANGE), candidate -> canIntercept(candidate, companion, owner))) {
            Vec3d start = projectile.getPos();
            Vec3d velocity = projectile.getVelocity();
            Vec3d impact = predictedImpact(start, velocity, playerHitbox);
            if (impact == null) {
                continue;
            }
            double timeToImpact = start.distanceTo(impact) / velocity.length();
            if (timeToImpact >= earliestImpact || !hasClearShot(world, projectile, start, impact)) {
                continue;
            }
            double timeToPoint = MathHelper.clamp(guardCenter.subtract(start).dotProduct(velocity)
                    / velocity.lengthSquared(), 0.0, Math.max(0.0, timeToImpact - 0.10));
            Vec3d point = start.add(velocity.multiply(timeToPoint));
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
        Vec3d offset = intercept.subtract(guardCenter);
        double distance = offset.length();
        if (distance > SWING_REACH) {
            Vec3d step = offset.multiply(Math.min(distance - SWING_REACH + 0.2, LUNGE_SPEED) / distance);
            if (world.getBlockCollisions(companion, companion.getBoundingBox().stretch(step)).iterator().hasNext()) {
                return false;
            }
            companion.getNavigation().stop();
            companion.getLookControl().lookAt(threat, 65.0f, 50.0f);
            companion.setVelocity(step);
        } else if (interceptTime <= 1.15) {
            parry(companion, world, owner, threat, intercept);
            nextParryTick = now + PARRY_COOLDOWN_TICKS;
        } else {
            companion.getNavigation().stop();
            companion.getLookControl().lookAt(threat, 65.0f, 50.0f);
            companion.setVelocity(Vec3d.ZERO);
        }
        return true;
    }

    private static Vec3d predictedImpact(Vec3d start, Vec3d velocity, Box target) {
        if (velocity.lengthSquared() < 0.0064) {
            return null;
        }
        if (target.contains(start)) {
            return start;
        }
        return target.raycast(start, start.add(velocity.multiply(PREDICTION_TICKS))).orElse(null);
    }

    private static boolean canIntercept(ProjectileEntity projectile, MahoragaCompanion companion,
                                        ServerPlayerEntity owner) {
        if (!(projectile instanceof PersistentProjectileEntity || projectile instanceof ExplosiveProjectileEntity
                || projectile instanceof ShulkerBulletEntity || projectile instanceof LlamaSpitEntity
                || projectile instanceof MahoragaThrownBlock
                || (projectile instanceof FireworkRocketEntity rocket && rocket.wasShotAtAngle()))) {
            return false;
        }
        Entity shooter = projectile.getOwner();
        if (shooter == owner || shooter == companion || (shooter != null && owner.isTeammate(shooter))
                || (shooter instanceof TameableEntity tameable && tameable.isOwner(owner))) {
            return false;
        }
        if (shooter instanceof ServerPlayerEntity player) {
            return MahoragaCompanion.canThrowAt(owner, player);
        }
        if (shooter instanceof MahoragaBossEntity boss) {
            return boss.isActiveParticipant(owner);
        }
        if (shooter instanceof MahoragaCompanion other) {
            return other.canThrowAt(owner);
        }
        return shooter == null || shooter instanceof MobEntity;
    }

    private static boolean hasClearShot(ServerWorld world, Entity entity, Vec3d from, Vec3d to) {
        return world.raycast(new RaycastContext(from, to, RaycastContext.ShapeType.COLLIDER,
                RaycastContext.FluidHandling.NONE, entity)).getType() == HitResult.Type.MISS;
    }

    private static void parry(MahoragaCompanion companion, ServerWorld world, ServerPlayerEntity owner,
                              ProjectileEntity projectile, Vec3d intercept) {
        companion.getLookControl().lookAt(projectile, 65.0f, 50.0f);
        companion.swingHand(Hand.MAIN_HAND);
        if (projectile instanceof PersistentProjectileEntity) {
            Vec3d relative = projectile.getPos().subtract(owner.getPos());
            Vec3d away = new Vec3d(relative.x, 0.0, relative.z).normalize();
            if (away.lengthSquared() == 0.0) {
                away = new Vec3d(1.0, 0.0, 0.0);
            }
            projectile.setVelocity(away.x * 0.45 - away.z, 0.55, away.z * 0.45 + away.x, 1.25f, 0.0f);
            projectile.velocityModified = true;
        } else {
            projectile.discard();
        }
        world.spawnParticles(ParticleTypes.SWEEP_ATTACK, intercept.x, intercept.y, intercept.z, 1, 0, 0, 0, 0);
        companion.playSound(SoundEvents.ITEM_SHIELD_BLOCK, 0.85f, 1.15f);
    }
}
