package com.example.mahoragaswheels.boss;

import com.example.mahoragaswheels.WheelPacket;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

public final class CompanionBlockThrow {
    public static final net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type<WheelPacket> ACTION = WheelPacket.channel("companion_throw_action", false);
    public static final net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type<WheelPacket> SYNC = WheelPacket.channel("companion_throw_sync", true);
    public static final int MAX_BLOCKS = 5;
    public static final int CHARGE_TICKS = 30;
    public static final double SELECT_REACH = 6.0;
    private static final double COMPANION_REACH = 16.0;
    private static final double RELEASE_REACH = 10.0;
    private static final int TIMEOUT_TICKS = 20 * 30;
    private static final double AIR_DRAG = 0.99f;

    public enum Action {
        BEGIN, PICK, READY, CHARGE, RELEASE, CANCEL
    }

    private final Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
    private Action phase = Action.CANCEL;
    private int selectionId;
    private long expires;
    private long chargeStart;

    static void register() {
        ServerPlayNetworking.registerGlobalReceiver(ACTION, (payload, context) -> {
            var server = context.server();
            var player = context.player();
            var buffer = payload.reader();
            if (buffer.readableBytes() < 1 + Integer.BYTES) {
                return;
            }
            int actionId = buffer.readUnsignedByte();
            Action[] actions = Action.values();
            if (actionId >= actions.length) {
                return;
            }
            Action action = actions[actionId];
            int selectionId = buffer.readInt();
            int payloadBytes = action == Action.PICK || action == Action.RELEASE ? Long.BYTES : 0;
            if (buffer.readableBytes() != payloadBytes) {
                return;
            }
            BlockPos pos = action == Action.PICK ? buffer.readBlockPos() : null;
            Vec3 look = null;
            if (action == Action.RELEASE) {
                float pitch = buffer.readFloat();
                float yaw = buffer.readFloat();
                if (!Float.isFinite(pitch) || !Float.isFinite(yaw) || Math.abs(pitch) > 90.0f) {
                    return;
                }
                look = Vec3.directionFromRotation(pitch, Mth.wrapDegrees(yaw));
            }
            Vec3 releaseLook = look;
            server.execute(() -> CompanionShadows.get(player.level())
                    .useBlockThrow(player, action, selectionId, pos, releaseLook));
        });
    }

    void handle(MahoragaCompanion companion, ServerPlayer player, Action action, int id, BlockPos pos, Vec3 look) {
        ServerLevel world = player.level();
        long now = world.getGameTime();
        if (action == Action.BEGIN) {
            selectionId = id;
        } else if (id != selectionId) {
            return;
        }
        if (action == Action.CANCEL) {
            reset(player);
            return;
        }
        if (!world.getGameRules().get(GameRules.MOB_GRIEFING)) {
            tell(player, "disabled");
            reset(player);
            return;
        }
        if (action == Action.BEGIN) {
            blocks.clear();
            phase = Action.BEGIN;
            expires = now + TIMEOUT_TICKS;
            sync(player, selectionId, false, blocks.keySet());
            return;
        }
        if (phase == Action.CANCEL || now >= expires) {
            reset(player);
            return;
        }
        switch (action) {
            case PICK -> {
                if (phase == Action.BEGIN) {
                    pick(companion, player, world, pos);
                    expires = now + TIMEOUT_TICKS;
                }
            }
            case READY -> {
                if (phase == Action.BEGIN) {
                    if (blocks.isEmpty()) {
                        reset(player);
                    } else {
                        phase = Action.READY;
                        expires = now + TIMEOUT_TICKS;
                    }
                }
            }
            case CHARGE -> {
                if (phase == Action.READY) {
                    phase = Action.CHARGE;
                    chargeStart = now;
                    expires = now + TIMEOUT_TICKS;
                }
            }
            case RELEASE -> {
                if (phase == Action.CHARGE) {
                    release(companion, player, world, chargeFraction(now - chargeStart), look);
                    reset(player);
                }
            }
            default -> { }
        }
    }

    void expire(ServerPlayer player, long now) {
        if (phase != Action.CANCEL && now >= expires) {
            reset(player);
        }
    }

    void reset(ServerPlayer player) {
        blocks.clear();
        phase = Action.CANCEL;
        sync(player, selectionId, true, List.of());
    }

    void cancelIfActive(ServerPlayer player) {
        if (phase != Action.CANCEL) {
            reset(player);
        }
    }

    static void sync(ServerPlayer player, int selectionId, boolean reset, Collection<BlockPos> blocks) {
        if (player == null || !ServerPlayNetworking.canSend(player, SYNC)) {
            return;
        }
        var buf = WheelPacket.buffer();
        buf.writeInt(selectionId);
        buf.writeBoolean(reset);
        buf.writeByte(blocks.size());
        blocks.forEach(buf::writeBlockPos);
        ServerPlayNetworking.send(player, WheelPacket.finish(SYNC, buf));
    }

    static void tell(ServerPlayer player, String message) {
        player.sendOverlayMessage(Component.translatable("throw.mahoragas_wheels." + message));
    }

    private void pick(MahoragaCompanion companion, ServerPlayer player, ServerLevel world, BlockPos pos) {
        Vec3 center = Vec3.atCenterOf(pos);
        if (player.getEyePosition().distanceToSqr(center) > (SELECT_REACH + 0.5) * (SELECT_REACH + 0.5)) {
            return;
        }
        var hit = world.clip(new ClipContext(player.getEyePosition(), center,
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
        if (hit.getType() != HitResult.Type.BLOCK || !hit.getBlockPos().equals(pos)) {
            return;
        }
        if (blocks.remove(pos) != null) {
            sync(player, selectionId, false, blocks.keySet());
            return;
        }
        if (blocks.size() == MAX_BLOCKS) {
            tell(player, "full");
            return;
        }
        if (companion.distanceToSqr(center) > COMPANION_REACH * COMPANION_REACH
                || !world.isInWorldBounds(pos) || !world.getWorldBorder().isWithinBounds(pos)
                || !world.mayInteract(player, pos)) {
            tell(player, "unreachable");
            return;
        }
        BlockState state = world.getBlockState(pos);
        if (!isThrowable(world, pos, state)) {
            tell(player, "unsuitable");
            return;
        }
        blocks.put(pos.immutable(), state);
        sync(player, selectionId, false, blocks.keySet());
    }

    private static boolean isThrowable(ServerLevel world, BlockPos pos, BlockState state) {
        float hardness = state.getDestroySpeed(world, pos);
        return state.isCollisionShapeFullBlock(world, pos) && hardness >= 0.0f && hardness <= 5.0f
                && !state.hasBlockEntity() && state.getBlock().asItem() != Items.AIR;
    }

    private void release(MahoragaCompanion companion, ServerPlayer player, ServerLevel world,
                         float strength, Vec3 look) {
        double range = throwRange(strength);
        float speed = throwSpeed(strength);
        float damage = throwDamage(strength);
        Vec3 origin = new Vec3(companion.getX(), companion.getY(0.60), companion.getZ());
        Vec3 aim = aimPoint(companion, player, world, look, range);
        Vec3 towardsAim = aim.subtract(origin);
        if (towardsAim.lengthSqr() < 1.0e-8) {
            towardsAim = look.scale(range);
        }
        Vec3 launch = launchVelocity(towardsAim, speed);
        int launched = 0;
        for (var entry : blocks.entrySet()) {
            BlockPos pos = entry.getKey();
            Vec3 center = Vec3.atCenterOf(pos);
            if (player.distanceToSqr(center) > RELEASE_REACH * RELEASE_REACH
                    || companion.distanceToSqr(center) > COMPANION_REACH * COMPANION_REACH
                    || !world.isInWorldBounds(pos) || !world.getWorldBorder().isWithinBounds(pos)
                    || !world.mayInteract(player, pos)) {
                continue;
            }
            BlockState state = world.getBlockState(pos);
            if (!state.equals(entry.getValue()) || !isThrowable(world, pos, state)) {
                continue;
            }
            if (!PlayerBlockBreakEvents.BEFORE.invoker().beforeBlockBreak(world, player, pos, state, null)) {
                PlayerBlockBreakEvents.CANCELED.invoker().onBlockBreakCanceled(world, player, pos, state, null);
                continue;
            }
            if (!world.getBlockState(pos).equals(state)) {
                continue;
            }
            MahoragaThrownBlock projectile = MahoragaRitual.THROWN_BLOCK.create(world, net.minecraft.world.entity.EntitySpawnReason.TRIGGERED);
            if (projectile == null || !world.destroyBlock(pos, false, player)) {
                continue;
            }
            PlayerBlockBreakEvents.AFTER.invoker().afterBlockBreak(world, player, pos, state, null);
            ItemStack item = new ItemStack(state.getBlock());
            projectile.setOwner(companion);
            projectile.setItem(item);
            projectile.setPos(origin);
            projectile.setCommandThrow(origin, range, damage);
            projectile.shoot(launch.x, launch.y, launch.z, speed, 0.0f);
            if (world.addFreshEntity(projectile)) {
                launched++;
            } else {
                Block.popResource(world, pos, item);
            }
        }
        if (launched == 0) {
            tell(player, "lost_selection");
        } else {
            companion.getLookControl().setLookAt(aim.x, aim.y, aim.z, 65.0f, 50.0f);
            companion.gesture(MahoragaBossEntity.Motion.THROW, 8);
            companion.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT);
            companion.playSound(SoundEvents.SNOWBALL_THROW, 1.1f, 0.8f - strength * 0.2f);
        }
    }

    static Vec3 aimPoint(MahoragaCompanion companion, ServerPlayer player, ServerLevel world,
                          Vec3 look, double range) {
        Vec3 eye = player.getEyePosition();
        Vec3 travel = look.scale(range);
        Vec3 blockAim = world.clip(new ClipContext(eye, eye.add(travel), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, player)).getLocation();
        var entityAim = ProjectileUtil.getEntityHitResult(player, eye, blockAim, player.getBoundingBox().expandTowards(travel).inflate(1.0),
                companion::canHitCommandThrow, eye.distanceToSqr(blockAim));
        return entityAim == null ? blockAim : entityAim.getLocation();
    }

    private static Vec3 launchVelocity(Vec3 displacement, float speed) {
        double speedSquared = (double) speed * speed;
        Vec3 closest = displacement;
        double leastRequired = Double.POSITIVE_INFINITY;
        for (int tick = 1; tick <= 70; tick++) {
            Vec3 required = velocityForArrival(displacement, tick);
            double requiredSpeed = required.lengthSqr();
            if (requiredSpeed < leastRequired) {
                leastRequired = requiredSpeed;
                closest = required;
            }
            if (requiredSpeed <= speedSquared) {
                double lower = tick - 1;
                double upper = tick;
                for (int step = 0; step < 16; step++) {
                    double time = (lower + upper) * 0.5;
                    if (velocityForArrival(displacement, time).lengthSqr() > speedSquared) {
                        lower = time;
                    } else {
                        upper = time;
                    }
                }
                return velocityForArrival(displacement, upper);
            }
        }
        return closest;
    }

    private static Vec3 velocityForArrival(Vec3 displacement, double time) {
        // ThrownEntity advances by its current velocity before applying drag and gravity.
        int ticks = (int) time;
        double partialTick = time - ticks;
        double drag = Math.pow(AIR_DRAG, ticks);
        double travel = (1.0 - drag) / (1.0 - AIR_DRAG);
        double fall = MahoragaThrownBlock.FLIGHT_GRAVITY
                * ((ticks - travel) / (1.0 - AIR_DRAG) + partialTick * travel);
        return displacement.add(0, fall, 0).scale(1.0 / (travel + partialTick * drag));
    }

    private static float chargeFraction(long elapsed) {
        return Math.clamp(elapsed / (float) CHARGE_TICKS, 0.0f, 1.0f);
    }

    private static double throwRange(float strength) {
        return Mth.lerp(strength, 12.0, 42.0);
    }

    private static float throwSpeed(float strength) {
        return Mth.lerp(strength, 0.85f, 2.35f);
    }

    private static float throwDamage(float strength) {
        return Mth.lerp(strength, 5.0f, 18.0f);
    }
}
