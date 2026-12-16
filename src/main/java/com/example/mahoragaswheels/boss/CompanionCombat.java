package com.example.mahoragaswheels.boss;

import com.example.mahoragaswheels.boss.MahoragaBossEntity.Motion;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

final class CompanionCombat {
    private enum Move { IDLE, CUT, PIERCE, ARC, COMBO, THROW, RUSH_LOAD, RAM_LOAD, RUSH, RAM,
        SLAM_LOAD, RISE, DIVE, SKY_LOAD, LEAP, REACH, PIN }
    private Move move = Move.IDLE;
    private LivingEntity target, pushed;
    private Vec3 direction = Vec3.ZERO, previous, pin, impactDirection, impactPrevious;
    private int time, ready, specialReady, skyReady, combo, impactUntil;
    private boolean directHit;

    void cancel(MahoragaCompanion pet) {
        if (move == Move.IDLE) return;
        pet.pin(null);
        pet.combatItem(ItemStack.EMPTY);
        target = null;
        move = Move.IDLE;
        ready = pet.tickCount + 7;
        directHit = false;
    }

    private void start(MahoragaCompanion pet, Move next, Motion pose, int ticks) {
        move = next;
        time = ticks;
        pet.getNavigation().stop();
        pet.gesture(pose, ticks);
    }

    void fight(MahoragaCompanion pet, ServerLevel world, ServerPlayer owner, LivingEntity enemy) {
        if (move != Move.IDLE && target != enemy) cancel(pet);
        target = enemy;
        pet.getLookControl().setLookAt(enemy, 65, 50);
        if (move != Move.IDLE) {
            tickMove(pet, world, owner);
            return;
        }
        double gap = pet.distanceTo(enemy);
        double rise = enemy.getY() - pet.getY();
        if (pet.tickCount >= ready && pet.hasLineOfSight(enemy)) {
            if (rise > 5.05 && pet.onGround() && pet.tickCount >= skyReady && gap < 28
                    && world.noCollision(pet, pet.getBoundingBox().expandTowards(0, 2, 0))) {
                pet.useWalking(true);
                skyReady = pet.tickCount + 80;
                start(pet, Move.SKY_LOAD, Motion.BRACE, 8);
                return;
            }
            if (Math.abs(rise) < pet.getBbHeight() + 1 && (pet.onGround() || pet.isInWater())) {
                pet.useWalking(true);
                if (choose(pet, world, gap)) return;
            } else if (gap < pet.getBbWidth() + 2.2 && !pet.isWalking()) {
                start(pet, Move.CUT, Motion.CUT, 5);
                return;
            }
        }
        pet.approach(world, enemy, 1.25, true);
    }

    private boolean choose(MahoragaCompanion pet, ServerLevel world, double gap) {
        int roll = pet.getRandom().nextInt(100);
        boolean special = pet.tickCount >= specialReady;
        direction = target.position().subtract(pet.position()).multiply(1, 0, 1).normalize();
        if (direction.horizontalDistanceSqr() > 0.01) {
            float yaw = (float)Math.toDegrees(Math.atan2(-direction.x, direction.z));
            pet.setYRot(yaw);
            pet.setYBodyRot(yaw);
            pet.setYHeadRot(yaw);
        }
        double close = pet.getBbWidth() * 0.5 + target.getBbWidth() * 0.5 + 2;
        if (gap <= close) {
            if (special && roll < 17 && target.onGround() && !target.isPassenger() && target.getBbWidth() < pet.getBbWidth() * 1.7) {
                start(pet, Move.REACH, Motion.REACH, 6);
            } else if (special && roll < 42) {
                combo = 3;
                start(pet, Move.COMBO, Motion.CUT, 5);
            } else {
                start(pet, roll < 65 ? Move.PIERCE : Move.CUT, roll < 65 ? Motion.PIERCE : Motion.CUT, 5);
                return true;
            }
        } else if (gap <= 6.5 && (!special || roll >= 30)) {
            start(pet, Move.ARC, Motion.ARC, 8);
            return true;
        } else if (special && gap <= 12 && roll < 28 && world.noCollision(pet, pet.getBoundingBox().expandTowards(0, 5.8, 0))) {
            start(pet, Move.SLAM_LOAD, Motion.BRACE, 8);
        } else if (special && gap <= 18 && roll < 72) {
            boolean ram = roll % 2 == 0;
            start(pet, ram ? Move.RAM_LOAD : Move.RUSH_LOAD, ram ? Motion.RAM_LOAD : Motion.BRACE, 8);
        } else if (special && gap <= 24) {
            BlockState floor = world.getBlockState(pet.getOnPos());
            var block = floor.hasBlockEntity() || floor.getBlock().asItem() == Items.AIR ? Items.COBBLESTONE : floor.getBlock().asItem();
            pet.combatItem(new ItemStack(block));
            start(pet, Move.THROW, Motion.THROW, 9);
        } else return false;
        specialReady = pet.tickCount + 40 + pet.getRandom().nextInt(31);
        return true;
    }

    private void tickMove(MahoragaCompanion pet, ServerLevel world, ServerPlayer owner) {
        --time;
        switch (move) {
            case CUT, PIERCE, COMBO, ARC -> {
                if (time > 0) return;
                if (move == Move.ARC) {
                    for (LivingEntity e : world.getEntitiesOfClass(LivingEntity.class, pet.getBoundingBox().inflate(6.5),
                            e -> pet.canDefendAgainst(world, owner, e) && pet.hasLineOfSight(e) && pet.distanceToSqr(e) <= 42.25
                                    && e.position().subtract(pet.position()).normalize().dot(direction) >= -0.12))
                        pet.doHurtTarget((ServerLevel) pet.level(), e);
                } else if (pet.hasLineOfSight(target)) {
                    Vec3 delta = target.position().subtract(pet.position());
                    boolean connects;
                    if (move == Move.PIERCE) {
                        double reach = delta.dot(direction);
                        double side = Math.abs(delta.x * direction.z - delta.z * direction.x);
                        connects = reach >= 0 && reach <= 4.5 && side <= target.getBbWidth() / 2 + 0.75
                                && Math.abs(delta.y) <= pet.getBbHeight();
                    } else connects = pet.getBoundingBox().inflate(2.3, 1, 2.3).intersects(target.getBoundingBox());
                    if (connects) pet.doHurtTarget((ServerLevel) pet.level(), target);
                }
                pet.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT);
                if (move == Move.COMBO && --combo > 0 && target.isAlive() && pet.guardTarget(target)) {
                    start(pet, Move.COMBO, combo == 2 ? Motion.PIERCE : Motion.ARC, 11);
                    return;
                }
            }
            case THROW -> {
                if (time > 0) return;
                if (pet.hasLineOfSight(target)) throwBlock(pet, world);
            }
            case RUSH_LOAD, RAM_LOAD -> {
                if (time > 0) return;
                boolean ram = move == Move.RAM_LOAD;
                start(pet, ram ? Move.RAM : Move.RUSH, ram ? Motion.RAM_HIT : Motion.RUSH, 10);
                previous = pet.position();
                charge(pet, ram ? 1.85 : 1.45);
                return;
            }
            case RUSH, RAM -> {
                Vec3 now = pet.position();
                if (sweptHit(pet) && pet.hasLineOfSight(target)) {
                    if (pet.doHurtTarget((ServerLevel) pet.level(), target) && move == Move.RAM && target.isAlive() && pet.guardTarget(target)) {
                        target.setDeltaMovement(direction.scale(1.55).add(0, 0.28, 0));
                        target.needsSync = true;
                        pushed = target;
                        impactUntil = pet.tickCount + 12;
                        impactPrevious = target.position();
                        impactDirection = direction;
                    }
                } else if (time > 0 && (!pet.horizontalCollision || now.subtract(previous).dot(direction) > 0.08)) {
                    previous = now;
                    charge(pet, move == Move.RAM ? 1.85 : 1.45);
                    return;
                }
                pet.setDeltaMovement(0, pet.getDeltaMovement().y, 0);
            }
            case SLAM_LOAD, SKY_LOAD -> {
                if (time > 0) return;
                boolean sky = move == Move.SKY_LOAD;
                start(pet, sky ? Move.LEAP : Move.RISE, sky ? Motion.LEAP : Motion.RISE, sky ? 18 : 20);
                previous = pet.position();
                Vec3 jump = sky ? target.getBoundingBox().getCenter().subtract(previous).normalize().scale(2.5)
                        : direction.scale(0.38).add(0, 1.06, 0);
                pet.setDeltaMovement(jump);
                return;
            }
            case LEAP -> {
                if (sweptHit(pet) && pet.hasLineOfSight(target)) {
                    if (pet.doHurtTarget((ServerLevel) pet.level(), target) && target.isFallFlying() && pet.guardTarget(target)) {
                        if (target instanceof ServerPlayer player) player.stopFallFlying();
                        target.setDeltaMovement(0, -0.7, 0);
                        target.needsSync = true;
                    }
                } else if (time > 0 && !pet.horizontalCollision && !pet.verticalCollision) {
                    previous = pet.position();
                    pet.setDeltaMovement(target.getBoundingBox().getCenter().subtract(previous).normalize().scale(2.5));
                    return;
                }
            }
            case RISE -> {
                if (pet.getDeltaMovement().y > 0.05 && time > 0) return;
                start(pet, Move.DIVE, Motion.DIVE, 25);
                previous = pet.position();
                Vec3 delta = target.position().subtract(previous);
                direction = new Vec3(delta.x, Math.min(-1, delta.y), delta.z).normalize();
                pet.setDeltaMovement(direction.scale(1.9));
                return;
            }
            case DIVE -> {
                if (!directHit && sweptHit(pet) && pet.hasLineOfSight(target)) directHit = pet.doHurtTarget((ServerLevel) pet.level(), target);
                if (pet.onGround()) {
                    for (LivingEntity e : world.getEntitiesOfClass(LivingEntity.class, pet.getBoundingBox().inflate(8),
                            e -> (!directHit || e != target) && pet.canDefendAgainst(world, owner, e) && pet.distanceToSqr(e) <= 64)) {
                        if (pet.doHurtTarget((ServerLevel) pet.level(), e) && e instanceof Mob && e.isAlive()) e.push(0, 0.55, 0);
                    }
                    world.sendParticles(ParticleTypes.CLOUD, pet.getX(), pet.getY() + 0.1, pet.getZ(), 22, 1.8, 0.12, 1.8, 0.08);
                    pet.gesture(Motion.IMPACT, 8);
                } else if (time > 0) {
                    previous = pet.position();
                    pet.setDeltaMovement(pet.horizontalCollision ? new Vec3(0, -1.65, 0) : direction.scale(1.9));
                    return;
                }
            }
            case REACH -> {
                if (time > 0) return;
                if (pet.hasLineOfSight(target) && pet.distanceTo(target) <= pet.getBbWidth() + 2 && target.onGround()
                        && (pin = MahoragaBossEntity.pinPoint(world, pet, target)) != null) {
                    pet.pin(target);
                    start(pet, Move.PIN, Motion.PIN, 27);
                    return;
                }
            }
            case PIN -> {
                if (!target.isPassenger() && target.distanceToSqr(pin) < 16 && pet.distanceToSqr(pin) < 25
                        && MahoragaBossEntity.clearPinPath(world, target, pin)) {
                    if (target.distanceToSqr(pin) > 0.006) target.teleportTo(pin.x, pin.y, pin.z);
                    target.setDeltaMovement(Vec3.ZERO);
                    target.needsSync = true;
                    target.fallDistance = 0;
                    if (time == 20 || time == 7) pet.doHurtTarget((ServerLevel) pet.level(), target);
                    if (time > 0 && pet.guardTarget(target)) return;
                    if (time <= 0 && pet.guardTarget(target)) {
                        target.setDeltaMovement(-direction.z * 1.25, 0.38, direction.x * 1.25);
                        target.needsSync = true;
                        pet.gesture(Motion.TOSS, 8);
                    }
                }
            }
            default -> { }
        }
        cancel(pet);
    }

    private void charge(MahoragaCompanion pet, double speed) {
        pet.setDeltaMovement(direction.scale(speed).add(0, Math.min(0, pet.getDeltaMovement().y), 0));
    }

    private boolean sweptHit(MahoragaCompanion pet) {
        AABB box = target.getBoundingBox().inflate(pet.getBbWidth() * 0.55, 0.75, pet.getBbWidth() * 0.55);
        double y = Math.min(1, target.getBbHeight() * 0.45);
        Vec3 a = previous.add(0, y, 0), b = pet.position().add(0, y, 0);
        return box.contains(b) || box.clip(a, b).isPresent();
    }

    private void throwBlock(MahoragaCompanion pet, ServerLevel world) {
        var projectile = MahoragaRitual.THROWN_BLOCK.create(world, net.minecraft.world.entity.EntitySpawnReason.TRIGGERED);
        if (projectile == null) return;
        Vec3 start = pet.position().add(direction.scale(pet.getBbWidth() * 0.63)).add(0, pet.getBbHeight() * 0.55, 0);
        Vec3 aim = target.getBoundingBox().getCenter().subtract(start);
        projectile.setOwner(pet);
        projectile.setItem(pet.combatItem());
        projectile.setPos(start);
        projectile.setGuardianThrow(start, 32);
        projectile.shoot(aim.x, aim.y + aim.horizontalDistance() * 0.12, aim.z, 1.65f, 0);
        world.addFreshEntity(projectile);
        pet.playSound(SoundEvents.IRON_GOLEM_ATTACK, 1, 0.78f);
    }

    void checkImpact(MahoragaCompanion pet, ServerLevel world, ServerPlayer owner) {
        if (pushed == null) return;
        if (pet.tickCount > impactUntil || !pet.canDefendAgainst(world, owner, pushed) || pushed.distanceToSqr(impactPrevious) > 49) {
            pushed = null;
            return;
        }
        if (pushed.position().subtract(impactPrevious).dot(impactDirection) < -0.12) pushed = null;
        else if (world.getBlockCollisions(pushed, pushed.getBoundingBox().deflate(0.015, 0.12, 0.015)
                .expandTowards(impactDirection.scale(0.13))).iterator().hasNext()) {
            pushed.hurtOrSimulate(new DamageSource(world.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.DAMAGE_TYPE)
                    .getOrThrow(MahoragaBossEntity.RAM_IMPACT), pet), 8);
            pushed = null;
        } else impactPrevious = pushed.position();
    }

    boolean dodge(MahoragaCompanion pet, ServerLevel world, DamageSource source) {
        if (move != Move.IDLE || source.getDirectEntity() == null) return false;
        Vec3 shot = source.getDirectEntity().getDeltaMovement();
        Vec3 step = new Vec3(-shot.z, 0, shot.x).normalize().scale(pet.getRandom().nextBoolean() ? 1.25 : -1.25);
        if (step.lengthSqr() < 0.1 || !world.noCollision(pet, pet.getBoundingBox().expandTowards(step))) return false;
        Vec3 before = pet.position();
        pet.move(MoverType.SELF, step);
        if (pet.position().distanceToSqr(before) < 0.25) return false;
        Vec3 face = Vec3.directionFromRotation(0, pet.getYRot());
        pet.gesture(step.dot(new Vec3(face.z, 0, -face.x)) > 0 ? Motion.STEP_LEFT : Motion.STEP_RIGHT, 9);
        return true;
    }
}
