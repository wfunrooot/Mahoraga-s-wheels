package com.example.mahoragaswheels.boss;

import com.example.mahoragaswheels.MahoragasWheels;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.entity.projectile.ProjectileUtil;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameRules;
import net.minecraft.world.RaycastContext;

public final class CompanionBlockThrow {
    public static final Identifier ACTION = new Identifier(MahoragasWheels.MOD_ID, "companion_throw_action");
    public static final Identifier SYNC = new Identifier(MahoragasWheels.MOD_ID, "companion_throw_sync");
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
        ServerPlayNetworking.registerGlobalReceiver(ACTION, (server, player, handler, buffer, sender) -> {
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
            Vec3d look = null;
            if (action == Action.RELEASE) {
                float pitch = buffer.readFloat();
                float yaw = buffer.readFloat();
                if (!Float.isFinite(pitch) || !Float.isFinite(yaw) || Math.abs(pitch) > 90.0f) {
                    return;
                }
                look = Vec3d.fromPolar(pitch, MathHelper.wrapDegrees(yaw));
            }
            Vec3d releaseLook = look;
            server.execute(() -> CompanionShadows.get(player.getServerWorld())
                    .useBlockThrow(player, action, selectionId, pos, releaseLook));
        });
    }

    void handle(MahoragaCompanion companion, ServerPlayerEntity player, Action action, int id, BlockPos pos, Vec3d look) {
        ServerWorld world = player.getServerWorld();
        long now = world.getTime();
        if (action == Action.BEGIN) {
            selectionId = id;
        } else if (id != selectionId) {
            return;
        }
        if (action == Action.CANCEL) {
            reset(player);
            return;
        }
        if (!world.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING)) {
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

    void expire(ServerPlayerEntity player, long now) {
        if (phase != Action.CANCEL && now >= expires) {
            reset(player);
        }
    }

    void reset(ServerPlayerEntity player) {
        blocks.clear();
        phase = Action.CANCEL;
        sync(player, selectionId, true, List.of());
    }

    void cancelIfActive(ServerPlayerEntity player) {
        if (phase != Action.CANCEL) {
            reset(player);
        }
    }

    static void sync(ServerPlayerEntity player, int selectionId, boolean reset, Collection<BlockPos> blocks) {
        if (player == null || !ServerPlayNetworking.canSend(player, SYNC)) {
            return;
        }
        var buf = PacketByteBufs.create();
        buf.writeInt(selectionId);
        buf.writeBoolean(reset);
        buf.writeByte(blocks.size());
        blocks.forEach(buf::writeBlockPos);
        ServerPlayNetworking.send(player, SYNC, buf);
    }

    static void tell(ServerPlayerEntity player, String message) {
        player.sendMessage(Text.translatable("throw.mahoragas_wheels." + message), true);
    }

    private void pick(MahoragaCompanion companion, ServerPlayerEntity player, ServerWorld world, BlockPos pos) {
        Vec3d center = Vec3d.ofCenter(pos);
        if (player.getEyePos().squaredDistanceTo(center) > (SELECT_REACH + 0.5) * (SELECT_REACH + 0.5)) {
            return;
        }
        var hit = world.raycast(new RaycastContext(player.getEyePos(), center,
                RaycastContext.ShapeType.OUTLINE, RaycastContext.FluidHandling.NONE, player));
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
        if (companion.squaredDistanceTo(center) > COMPANION_REACH * COMPANION_REACH
                || !world.isInBuildLimit(pos) || !world.getWorldBorder().contains(pos)
                || !world.canPlayerModifyAt(player, pos)) {
            tell(player, "unreachable");
            return;
        }
        BlockState state = world.getBlockState(pos);
        if (!isThrowable(world, pos, state)) {
            tell(player, "unsuitable");
            return;
        }
        blocks.put(pos.toImmutable(), state);
        sync(player, selectionId, false, blocks.keySet());
    }

    private static boolean isThrowable(ServerWorld world, BlockPos pos, BlockState state) {
        float hardness = state.getHardness(world, pos);
        return state.isFullCube(world, pos) && hardness >= 0.0f && hardness <= 5.0f
                && !state.hasBlockEntity() && state.getBlock().asItem() != Items.AIR;
    }

    private void release(MahoragaCompanion companion, ServerPlayerEntity player, ServerWorld world,
                         float strength, Vec3d look) {
        double range = throwRange(strength);
        float speed = throwSpeed(strength);
        float damage = throwDamage(strength);
        Vec3d origin = new Vec3d(companion.getX(), companion.getBodyY(0.60), companion.getZ());
        Vec3d aim = aimPoint(companion, player, world, look, range);
        Vec3d towardsAim = aim.subtract(origin);
        if (towardsAim.lengthSquared() < 1.0e-8) {
            towardsAim = look.multiply(range);
        }
        Vec3d launch = launchVelocity(towardsAim, speed);
        int launched = 0;
        for (var entry : blocks.entrySet()) {
            BlockPos pos = entry.getKey();
            Vec3d center = Vec3d.ofCenter(pos);
            if (player.squaredDistanceTo(center) > RELEASE_REACH * RELEASE_REACH
                    || companion.squaredDistanceTo(center) > COMPANION_REACH * COMPANION_REACH
                    || !world.isInBuildLimit(pos) || !world.getWorldBorder().contains(pos)
                    || !world.canPlayerModifyAt(player, pos)) {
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
            MahoragaThrownBlock projectile = MahoragaRitual.THROWN_BLOCK.create(world);
            if (projectile == null || !world.breakBlock(pos, false, player)) {
                continue;
            }
            PlayerBlockBreakEvents.AFTER.invoker().afterBlockBreak(world, player, pos, state, null);
            ItemStack item = new ItemStack(state.getBlock());
            projectile.setOwner(companion);
            projectile.setItem(item);
            projectile.setPosition(origin);
            projectile.setCommandThrow(origin, range, damage);
            projectile.setVelocity(launch.x, launch.y, launch.z, speed, 0.0f);
            if (world.spawnEntity(projectile)) {
                launched++;
            } else {
                Block.dropStack(world, pos, item);
            }
        }
        if (launched == 0) {
            tell(player, "lost_selection");
        } else {
            companion.getLookControl().lookAt(aim.x, aim.y, aim.z, 65.0f, 50.0f);
            companion.swingHand(Hand.MAIN_HAND);
            companion.playSound(SoundEvents.ENTITY_SNOWBALL_THROW, 1.1f, 0.8f - strength * 0.2f);
        }
    }

    private static Vec3d aimPoint(MahoragaCompanion companion, ServerPlayerEntity player, ServerWorld world,
                                 Vec3d look, double range) {
        Vec3d eye = player.getEyePos();
        Vec3d travel = look.multiply(range);
        Vec3d blockAim = world.raycast(new RaycastContext(eye, eye.add(travel), RaycastContext.ShapeType.COLLIDER,
                RaycastContext.FluidHandling.NONE, player)).getPos();
        var entityAim = ProjectileUtil.raycast(player, eye, blockAim, player.getBoundingBox().stretch(travel).expand(1.0),
                companion::canHitCommandThrow, eye.squaredDistanceTo(blockAim));
        return entityAim == null ? blockAim : entityAim.getPos();
    }

    private static Vec3d launchVelocity(Vec3d displacement, float speed) {
        double speedSquared = (double) speed * speed;
        Vec3d closest = displacement;
        double leastRequired = Double.POSITIVE_INFINITY;
        for (int tick = 1; tick <= 70; tick++) {
            Vec3d required = velocityForArrival(displacement, tick);
            double requiredSpeed = required.lengthSquared();
            if (requiredSpeed < leastRequired) {
                leastRequired = requiredSpeed;
                closest = required;
            }
            if (requiredSpeed <= speedSquared) {
                double lower = tick - 1;
                double upper = tick;
                for (int step = 0; step < 16; step++) {
                    double time = (lower + upper) * 0.5;
                    if (velocityForArrival(displacement, time).lengthSquared() > speedSquared) {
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

    private static Vec3d velocityForArrival(Vec3d displacement, double time) {
        // ThrownEntity advances by its current velocity before applying drag and gravity.
        int ticks = (int) time;
        double partialTick = time - ticks;
        double drag = Math.pow(AIR_DRAG, ticks);
        double travel = (1.0 - drag) / (1.0 - AIR_DRAG);
        double fall = MahoragaThrownBlock.FLIGHT_GRAVITY
                * ((ticks - travel) / (1.0 - AIR_DRAG) + partialTick * travel);
        return displacement.add(0, fall, 0).multiply(1.0 / (travel + partialTick * drag));
    }

    private static float chargeFraction(long elapsed) {
        return MathHelper.clamp(elapsed / (float) CHARGE_TICKS, 0.0f, 1.0f);
    }

    private static double throwRange(float strength) {
        return MathHelper.lerp(strength, 12.0, 42.0);
    }

    private static float throwSpeed(float strength) {
        return MathHelper.lerp(strength, 0.85f, 2.35f);
    }

    private static float throwDamage(float strength) {
        return MathHelper.lerp(strength, 5.0f, 18.0f);
    }
}
