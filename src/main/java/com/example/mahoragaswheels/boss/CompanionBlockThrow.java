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
            if (buffer.readableBytes() != (action == Action.PICK ? Long.BYTES : 0)) {
                return;
            }
            BlockPos pos = action == Action.PICK ? buffer.readBlockPos() : null;
            server.execute(() -> CompanionShadows.get(player.getServerWorld())
                    .useBlockThrow(player, action, selectionId, pos));
        });
    }

    void handle(MahoragaCompanion companion, ServerPlayerEntity player, Action action, int id, BlockPos pos) {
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
                    release(companion, player, world, chargeFraction(now - chargeStart));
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

    private void release(MahoragaCompanion companion, ServerPlayerEntity player, ServerWorld world, float strength) {
        double range = throwRange(strength);
        float speed = throwSpeed(strength);
        float damage = throwDamage(strength);
        Vec3d origin = new Vec3d(companion.getX(), companion.getBodyY(0.60), companion.getZ());
        Vec3d aim = aimPoint(companion, player, range);
        Vec3d towardsAim = aim.subtract(origin);
        if (towardsAim.lengthSquared() < 0.25) {
            towardsAim = player.getRotationVec(1.0f).multiply(range);
        }
        double horizontalTime = Math.min(range, towardsAim.horizontalLength()) / speed;
        double lift = Math.min(7.0, 0.0225 * horizontalTime * horizontalTime);
        Vec3d launch = towardsAim.add(0, lift, 0);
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
            projectile.setVelocity(launch.x, launch.y, launch.z, speed, blocks.size() > 1 ? 2.4f : 0.0f);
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

    private static Vec3d aimPoint(MahoragaCompanion companion, ServerPlayerEntity player, double range) {
        Vec3d eye = player.getEyePos();
        Vec3d travel = player.getRotationVec(1.0f).multiply(range);
        Vec3d blockAim = player.raycast(range, 1.0f, false).getPos();
        var entityAim = ProjectileUtil.raycast(player, eye, blockAim, player.getBoundingBox().stretch(travel).expand(1.0),
                companion::canHitCommandThrow, eye.squaredDistanceTo(blockAim));
        return entityAim == null ? blockAim : entityAim.getPos();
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
