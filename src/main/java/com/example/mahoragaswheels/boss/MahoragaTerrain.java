package com.example.mahoragaswheels.boss;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;

final class MahoragaTerrain {
    private MahoragaTerrain() {}

    static List<BlockPos> obstructions(ServerLevel world, Entity entity, AABB corridor) {
        var target = Shapes.create(corridor);
        var context = CollisionContext.of(entity);
        List<BlockPos> blocks = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(
                new BlockPos(Mth.floor(corridor.minX) - 1, Mth.floor(corridor.minY) - 1,
                        Mth.floor(corridor.minZ) - 1),
                new BlockPos(Mth.floor(corridor.maxX) + 1, Mth.floor(corridor.maxY) + 1,
                        Mth.floor(corridor.maxZ) + 1))) {
            if (!world.isInWorldBounds(pos) || !world.getChunkSource().hasChunk(pos.getX() >> 4, pos.getZ() >> 4)) {
                continue;
            }
            var shape = world.getBlockState(pos).getCollisionShape(world, pos, context);
            if (!shape.isEmpty() && Shapes.joinIsNotEmpty(target,
                    shape.move(pos.getX(), pos.getY(), pos.getZ()), BooleanOp.AND)) {
                blocks.add(pos.immutable());
            }
        }
        return blocks;
    }

    static boolean canBreak(ServerLevel world, ServerPlayer player, BlockPos pos, BlockState state) {
        return !state.hasBlockEntity() && mayBreakMaterial(world, player, pos, state);
    }

    private static boolean mayBreakMaterial(ServerLevel world, ServerPlayer player, BlockPos pos, BlockState state) {
        float hardness = state.getDestroySpeed(world, pos);
        return hardness >= 0.0f && hardness <= 5.0f
                && world.getWorldBorder().isWithinBounds(pos) && world.mayInteract(player, pos);
    }

    static boolean breakBlock(ServerLevel world, ServerPlayer player, BlockPos pos, boolean drops) {
        BlockState state = world.getBlockState(pos);
        return canBreak(world, player, pos, state) && remove(world, player, pos, state, drops);
    }

    static boolean breakSlashBlock(ServerLevel world, ServerPlayer player, BlockPos pos, BlockState state) {
        return mayBreakMaterial(world, player, pos, state)
                && (!state.hasBlockEntity() || SlashBlockScan.partialShape(world, pos, state) != null)
                && remove(world, player, pos, state, true);
    }

    private static boolean remove(ServerLevel world, ServerPlayer player, BlockPos pos, BlockState state, boolean drops) {
        var blockEntity = state.hasBlockEntity() ? world.getBlockEntity(pos) : null;
        if (!PlayerBlockBreakEvents.BEFORE.invoker().beforeBlockBreak(world, player, pos, state, blockEntity)) {
            PlayerBlockBreakEvents.CANCELED.invoker().onBlockBreakCanceled(world, player, pos, state, blockEntity);
            return false;
        }
        if (!world.getBlockState(pos).equals(state) || state.hasBlockEntity() && world.getBlockEntity(pos) != blockEntity
                || !world.destroyBlock(pos, drops, player)) {
            return false;
        }
        PlayerBlockBreakEvents.AFTER.invoker().afterBlockBreak(world, player, pos, state, blockEntity);
        return true;
    }
}
