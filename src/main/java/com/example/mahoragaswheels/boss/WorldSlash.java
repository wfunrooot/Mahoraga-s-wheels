package com.example.mahoragaswheels.boss;

import com.example.mahoragaswheels.DamageCategory;
import com.example.mahoragaswheels.MahoragasWheels;
import com.example.mahoragaswheels.WheelData;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.ToIntFunction;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.BlockState;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameRules;
import net.minecraft.world.RaycastContext;

public final class WorldSlash {
    public static final Identifier ACTIVATE = new Identifier(MahoragasWheels.MOD_ID, "world_slash");
    static final int COOLDOWN_TICKS = 5 * 60 * 20;
    static final double COMPANION_DISTANCE = 12.0;
    private static final double RANGE = 48.0;
    private static final float DAMAGE = 36.0f;
    private static final int BLOCK_LIMIT = 128;
    private static final double SIDE_OFFSET = 1.0;

    private WorldSlash() {}

    static void register() {
        ServerPlayNetworking.registerGlobalReceiver(ACTIVATE, (server, player, handler, buffer, sender) -> {
            if (buffer.readableBytes() != 2 * Float.BYTES) {
                return;
            }
            float pitch = buffer.readFloat();
            float yaw = buffer.readFloat();
            if (!Float.isFinite(pitch) || !Float.isFinite(yaw) || Math.abs(pitch) > 90.0f) {
                return;
            }
            Vec3d look = Vec3d.fromPolar(pitch, MathHelper.wrapDegrees(yaw));
            server.execute(() -> CompanionShadows.get(player.getServerWorld()).useWorldSlash(player, look));
        });
    }

    static boolean hasCompletedWheel(ToIntFunction<String> stageOf) {
        return DamageCategory.fixedCategories().stream()
                .allMatch(category -> stageOf.applyAsInt(category.id) >= WheelData.MAX_STAGE);
    }

    static Text message(String key, Object... args) {
        return Text.translatable("world_slash.mahoragas_wheels." + key, args);
    }

    static void cast(ServerWorld world, ServerPlayerEntity player, MahoragaCompanion companion, Vec3d look) {
        Vec3d origin = new Vec3d(companion.getX(), companion.getBodyY(0.58), companion.getZ());
        Vec3d aim = CompanionBlockThrow.aimPoint(companion, player, world, look, RANGE);
        Vec3d direction = aim.subtract(origin).normalize();
        if (direction.lengthSquared() < 1.0e-8) {
            direction = look;
        }
        Vec3d side = new Vec3d(-direction.z, 0, direction.x).normalize();
        if (side.lengthSquared() < 1.0e-8) {
            side = new Vec3d(1, 0, 0);
        }

        Set<BlockPos> broken = new HashSet<>();
        boolean canBreak = player.canModifyBlocks() && world.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING);
        Vec3d center = cutLane(world, player, companion, origin, direction, RANGE, canBreak, broken);
        double depth = origin.distanceTo(center);
        Set<LivingEntity> damaged = new HashSet<>();
        DamageSource damage = world.getDamageSources().indirectMagic(companion, player);
        hitLane(world, companion, damage, origin, center, damaged);

        for (double offset : new double[]{-SIDE_OFFSET, SIDE_OFFSET}) {
            Vec3d start = origin.add(side.multiply(offset));
            Vec3d end = cutLane(world, player, companion, start, direction, depth, canBreak, broken);
            hitLane(world, companion, damage, start, end, damaged);
            for (double step = 1.0; step < start.distanceTo(end); step += 1.35) {
                Vec3d p = start.add(direction.multiply(step));
                world.spawnParticles(ParticleTypes.END_ROD, p.x, p.y, p.z, 1, 0, 0, 0, 0);
            }
        }

        Vec3d facing = origin.add(direction.multiply(5.0));
        companion.getLookControl().lookAt(facing.x, facing.y, facing.z, 90.0f, 90.0f);
        companion.swingHand(Hand.MAIN_HAND);
        companion.playSound(SoundEvents.ENTITY_WARDEN_SONIC_BOOM, 1.2f, 0.75f);
        companion.playSound(SoundEvents.ENTITY_PLAYER_ATTACK_SWEEP, 1.6f, 0.7f);
        for (double step = 0.6; step < depth; step += 2.0) {
            Vec3d p = origin.add(direction.multiply(step));
            world.spawnParticles(ParticleTypes.SWEEP_ATTACK, p.x, p.y, p.z, 1, 0, 0, 0, 0);
        }
    }

    private static Vec3d cutLane(ServerWorld world, ServerPlayerEntity player, MahoragaCompanion companion,
                                Vec3d start, Vec3d direction, double range, boolean canBreak, Set<BlockPos> broken) {
        Vec3d end = start;
        for (double t = 0; t <= range; t += 0.5) {
            Vec3d p = start.add(direction.multiply(t));
            BlockPos pos = BlockPos.ofFloored(p);
            if (!world.isInBuildLimit(pos) || !world.getWorldBorder().contains(pos)
                    || !world.getChunkManager().isChunkLoaded(pos.getX() >> 4, pos.getZ() >> 4)) {
                break;
            }
            end = p;
        }
        if (start.squaredDistanceTo(end) < 1.0e-8) {
            return start;
        }
        Vec3d cursor = start;
        while (true) {
            var hit = world.raycast(new RaycastContext(cursor, end, RaycastContext.ShapeType.COLLIDER,
                    RaycastContext.FluidHandling.NONE, companion));
            if (hit.getType() == HitResult.Type.MISS) {
                return end;
            }
            BlockPos pos = hit.getBlockPos();
            if (!canBreak || broken.size() >= BLOCK_LIMIT || broken.contains(pos)
                    || !breakBlock(world, player, pos)) {
                return hit.getPos();
            }
            broken.add(pos);
            cursor = hit.getPos();
        }
    }

    private static boolean breakBlock(ServerWorld world, ServerPlayerEntity player, BlockPos pos) {
        BlockState state = world.getBlockState(pos);
        float hardness = state.getHardness(world, pos);
        if (state.hasBlockEntity() || hardness < 0.0f || hardness > 5.0f
                || !world.canPlayerModifyAt(player, pos)) {
            return false;
        }
        if (!PlayerBlockBreakEvents.BEFORE.invoker().beforeBlockBreak(world, player, pos, state, null)) {
            PlayerBlockBreakEvents.CANCELED.invoker().onBlockBreakCanceled(world, player, pos, state, null);
            return false;
        }
        if (!world.getBlockState(pos).equals(state) || !world.breakBlock(pos, true, player)) {
            return false;
        }
        PlayerBlockBreakEvents.AFTER.invoker().afterBlockBreak(world, player, pos, state, null);
        return true;
    }

    private static void hitLane(ServerWorld world, MahoragaCompanion companion, DamageSource damage,
                                Vec3d start, Vec3d end, Set<LivingEntity> damaged) {
        if (start.squaredDistanceTo(end) < 1.0e-8) {
            return;
        }
        Box search = new Box(start, end).expand(1.0);
        List<LivingEntity> targets = world.getEntitiesByClass(LivingEntity.class, search, companion::canHitCommandThrow);
        for (LivingEntity target : targets) {
            if (damaged.contains(target)) {
                continue;
            }
            Vec3d contact = contactPoint(target.getBoundingBox(), start, end);
            Vec3d body = target.getBoundingBox().getCenter();
            if (contact != null && world.raycast(new RaycastContext(contact, body, RaycastContext.ShapeType.COLLIDER,
                    RaycastContext.FluidHandling.NONE, companion)).getType() == HitResult.Type.MISS) {
                damaged.add(target);
                target.damage(damage, DAMAGE);
            }
        }
    }

    private static Vec3d contactPoint(Box box, Vec3d start, Vec3d end) {
        Box margin = box.expand(0.45, 0.65, 0.45);
        return margin.contains(start) ? start : margin.raycast(start, end).orElse(null);
    }
}
