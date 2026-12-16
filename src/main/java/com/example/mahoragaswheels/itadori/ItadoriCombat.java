package com.example.mahoragaswheels.itadori;

import com.example.mahoragaswheels.MahoragasWheels;
import com.example.mahoragaswheels.WheelPacket;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

public final class ItadoriCombat {
    public static final ResourceKey<DamageType> FIST = ResourceKey.create(Registries.DAMAGE_TYPE,
            Identifier.fromNamespaceAndPath(MahoragasWheels.MOD_ID, "itadori_fist"));
    private static final AttributeModifier SLOW = new AttributeModifier(
            Identifier.fromNamespaceAndPath(MahoragasWheels.MOD_ID, "itadori_charge"), -0.5,
            AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    private static final int LIGHT_DELAY = 5, SERIES_WINDOW = 24, HOLD_TICKS = 6, ECHO_DELAY = 6;
    private static final Map<ServerPlayer, Fight> FIGHTS = new WeakHashMap<>();
    private static final Map<LivingEntity, Long> STAGGER = new WeakHashMap<>();

    private static final class Fight {
        final ServerLevel level;
        long next, expires, charge = -1, echoAt;
        UUID opponent, echo;
        int hits;
        Fight(ServerLevel level) { this.level = level; }
        void breakSeries() { hits = 0; opponent = null; }
    }

    private static long now(ServerPlayer p) { return p.level().getServer().overworld().getGameTime(); }

    static void reset(ServerPlayer player) {
        FIGHTS.remove(player);
        clearSlow(player);
    }

    private static void clearSlow(ServerPlayer p) {
        var attr = p.getAttribute(Attributes.MOVEMENT_SPEED);
        if (attr != null) attr.removeModifier(SLOW.id());
    }

    static void input(ServerPlayer p, Itadori.Input action) {
        if (!ItadoriProgress.ready(p)) return;
        Fight f = FIGHTS.get(p);
        if (f == null || f.level != p.level()) {
            reset(p);
            f = new Fight(p.level());
            FIGHTS.put(p, f);
        }
        long tick = now(p);
        if (action == Itadori.Input.CANCEL) {
            f.charge = -1;
            clearSlow(p);
            return;
        }
        boolean chainSpecial = f.hits == 2 && tick <= f.expires && action != Itadori.Input.LIGHT;
        if (tick < f.next && !chainSpecial) return;
        switch (action) {
            case LIGHT -> {
                if (f.charge < 0) light(p, f, tick);
            }
            case PRESS -> {
                if (f.charge < 0) {
                    f.charge = tick;
                    p.getAttribute(Attributes.MOVEMENT_SPEED).addTransientModifier(SLOW);
                }
            }
            case RELEASE -> {
                if (f.charge < 0) return;
                long held = tick - f.charge;
                f.charge = -1;
                clearSlow(p);
                if (held >= HOLD_TICKS) straight(p, f, tick);
                else if (ItadoriProgress.get(p).series() == ItadoriProgress.REQUIRED) divergent(p, f, tick);
                else p.sendOverlayMessage(Component.translatable("itadori.mahoragas_wheels.hold",
                            ItadoriProgress.get(p).series(), ItadoriProgress.REQUIRED));
            }
            default -> {}
        }
    }

    private static void light(ServerPlayer p, Fight f, long tick) {
        LivingEntity target = aim(p);
        if (target == null || tick > f.expires || !target.getUUID().equals(f.opponent)) f.breakSeries();
        int step = f.hits;
        animate(p, switch (step) { case 1 -> Itadori.Motion.HOOK; case 2 -> Itadori.Motion.KICK; default -> Itadori.Motion.JAB; });
        f.next = tick + (step == 2 ? 10 : LIGHT_DELAY);
        boolean contested = target != null && (target instanceof Mob mob && (mob.getTarget() == p || mob instanceof Enemy && mob.getLastHurtByMob() == p)
                || target instanceof ServerPlayer && (p.getLastHurtByMob() == target || target.getLastHurtByMob() == p));
        if (target == null || !hit(p, target, step == 2 ? 6 : 4)) {
            f.breakSeries();
            return;
        }
        if (step < 2) {
            f.opponent = target.getUUID();
            f.hits++;
            f.expires = tick + SERIES_WINDOW;
            return;
        }
        pushAway(p, target, 0.65);
        f.breakSeries();
        var profile = ItadoriProgress.get(p);
        if (contested && profile.series() < ItadoriProgress.REQUIRED) {
            profile.complete();
            if (profile.series() == ItadoriProgress.REQUIRED) Itadori.notice(p, "unlocked");
            else p.sendOverlayMessage(Component.translatable("itadori.mahoragas_wheels.progress", profile.series(), ItadoriProgress.REQUIRED));
        }
    }

    private static void straight(ServerPlayer p, Fight f, long tick) {
        f.breakSeries();
        f.next = tick + 18;
        LivingEntity near = aim(p);
        double stride = near == null ? 0.9 : Math.clamp(Math.sqrt(near.getBoundingBox().distanceToSqr(p.getEyePosition())) - 0.6, 0, 0.9);
        Vec3 face = p.getLookAngle();
        if (!p.isPassenger() && !p.isFallFlying() && stride > 0) {
            p.move(MoverType.SELF, new Vec3(face.x, 0, face.z).normalize().scale(stride));
            p.connection.teleport(p.getX(), p.getY(), p.getZ(), p.getYRot(), p.getXRot());
        }
        animate(p, Itadori.Motion.STRAIGHT);
        LivingEntity target = aim(p);
        if (target != null && hit(p, target, 10)) pushAway(p, target, 0.55);
    }

    private static void divergent(ServerPlayer p, Fight f, long tick) {
        f.breakSeries();
        f.next = tick + 16;
        animate(p, Itadori.Motion.DIVERGENT);
        LivingEntity target = aim(p);
        if (target != null && hit(p, target, 4) && target.isAlive()) {
            f.echo = target.getUUID();
            f.echoAt = tick + ECHO_DELAY;
        }
    }

    private static LivingEntity aim(ServerPlayer p) {
        Vec3 eye = p.getEyePosition();
        Vec3 end = p.pick(p.entityInteractionRange(), 1, false).getLocation();
        var ray = ProjectileUtil.getEntityHitResult(p, eye, end, p.getBoundingBox().expandTowards(end.subtract(eye)).inflate(1),
                e -> e.isAlive() && e.isPickable() && !e.isSpectator(), eye.distanceToSqr(end));
        if (ray == null || !(ray.getEntity() instanceof LivingEntity target) || !canHit(p, target)) return null;
        return target;
    }

    private static boolean canHit(ServerPlayer p, LivingEntity target) {
        return target.isAlive() && !target.isSpectator() && !p.isAlliedTo(target) && p.canAttack(target)
                && (!(target instanceof ServerPlayer other) || p.canHarmPlayer(other));
    }

    private static DamageSource damage(ServerPlayer p) {
        return new DamageSource(p.level().registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(FIST), p);
    }

    private static boolean hit(ServerPlayer p, LivingEntity target, float amount) {
        float before = target.getHealth() + target.getAbsorptionAmount();
        boolean hurt = target.hurtServer(p.level(), damage(p), amount);
        return hurt && target.getHealth() + target.getAbsorptionAmount() < before;
    }

    private static void pushAway(ServerPlayer p, LivingEntity target, double strength) {
        Vec3 d = p.position().subtract(target.position());
        target.knockback(strength, d.x, d.z, damage(p), 0);
    }

    static boolean interrupted(DamageSource source, LivingEntity target) {
        return source.is(DamageTypes.MOB_ATTACK) && source.getEntity() instanceof Mob mob
                && STAGGER.getOrDefault(mob, -1L) > target.level().getGameTime();
    }

    static void tick(MinecraftServer server) {
        var iter = FIGHTS.entrySet().iterator();
        while (iter.hasNext()) {
            var entry = iter.next();
            ServerPlayer p = entry.getKey();
            Fight f = entry.getValue();
            if (f.level != p.level() || !p.isAlive() || p.isRemoved() || !ItadoriProgress.owns(p)) {
                clearSlow(p);
                iter.remove();
                continue;
            }
            long tick = now(p);
            if (f.charge >= 0 && (!ItadoriProgress.ready(p) || tick - f.charge > 80)) {
                f.charge = -1;
                clearSlow(p);
            }
            if (f.echo != null && tick >= f.echoAt) {
                var target = f.level.getEntity(f.echo);
                f.echo = null;
                if (target instanceof LivingEntity living && canHit(p, living) && hit(p, living, 5)) {
                    f.level.sendParticles(ParticleTypes.CRIT, living.getX(), living.getY(0.55), living.getZ(), 12, 0.18, 0.2, 0.18, 0.12);
                    f.level.playSound(null, living.blockPosition(), SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 0.8f, 0.75f);
                    if (living instanceof Mob mob && mob instanceof Enemy && mob.getMaxHealth() <= 40) {
                        mob.getNavigation().stop();
                        STAGGER.put(mob, f.level.getGameTime() + 6);
                    }
                }
            }
        }
    }

    private static void animate(ServerPlayer p, Itadori.Motion motion) {
        p.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
        var buffer = WheelPacket.buffer();
        buffer.writeVarInt(p.getId());
        buffer.writeByte(motion.ordinal());
        var packet = WheelPacket.finish(Itadori.MOTION, buffer);
        if (ServerPlayNetworking.canSend(p, Itadori.MOTION)) ServerPlayNetworking.send(p, packet);
        for (var watcher : PlayerLookup.tracking(p)) {
            if (ServerPlayNetworking.canSend(watcher, Itadori.MOTION)) ServerPlayNetworking.send(watcher, packet);
        }
    }

    private ItadoriCombat() {}
}
