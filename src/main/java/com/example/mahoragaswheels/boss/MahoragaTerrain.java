package com.example.mahoragaswheels.boss;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.block.BlockState;
import net.minecraft.block.ShapeContext;
import net.minecraft.entity.Entity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.function.BooleanBiFunction;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.shape.VoxelShapes;

final class MahoragaTerrain {
    private MahoragaTerrain() {}

    static List<BlockPos> obstructions(ServerWorld world, Entity entity, Box corridor) {
        var target = VoxelShapes.cuboid(corridor);
        var context = ShapeContext.of(entity);
        List<BlockPos> blocks = new ArrayList<>();
        for (BlockPos pos : BlockPos.iterate(
                new BlockPos(MathHelper.floor(corridor.minX) - 1, MathHelper.floor(corridor.minY) - 1,
                        MathHelper.floor(corridor.minZ) - 1),
                new BlockPos(MathHelper.floor(corridor.maxX) + 1, MathHelper.floor(corridor.maxY) + 1,
                        MathHelper.floor(corridor.maxZ) + 1))) {
            if (!world.isInBuildLimit(pos) || !world.getChunkManager().isChunkLoaded(pos.getX() >> 4, pos.getZ() >> 4)) {
                continue;
            }
            var shape = world.getBlockState(pos).getCollisionShape(world, pos, context);
            if (!shape.isEmpty() && VoxelShapes.matchesAnywhere(target,
                    shape.offset(pos.getX(), pos.getY(), pos.getZ()), BooleanBiFunction.AND)) {
                blocks.add(pos.toImmutable());
            }
        }
        return blocks;
    }

    static boolean canBreak(ServerWorld world, ServerPlayerEntity player, BlockPos pos, BlockState state) {
        float hardness = state.getHardness(world, pos);
        return !state.hasBlockEntity() && hardness >= 0.0f && hardness <= 5.0f
                && world.getWorldBorder().contains(pos) && world.canPlayerModifyAt(player, pos);
    }

    static boolean breakBlock(ServerWorld world, ServerPlayerEntity player, BlockPos pos, boolean drops) {
        BlockState state = world.getBlockState(pos);
        if (!canBreak(world, player, pos, state)) {
            return false;
        }
        if (!PlayerBlockBreakEvents.BEFORE.invoker().beforeBlockBreak(world, player, pos, state, null)) {
            PlayerBlockBreakEvents.CANCELED.invoker().onBlockBreakCanceled(world, player, pos, state, null);
            return false;
        }
        if (!world.getBlockState(pos).equals(state) || !world.breakBlock(pos, drops, player)) {
            return false;
        }
        PlayerBlockBreakEvents.AFTER.invoker().afterBlockBreak(world, player, pos, state, null);
        return true;
    }
}
