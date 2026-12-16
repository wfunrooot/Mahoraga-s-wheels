package com.example.mahoragaswheels.boss;

import java.util.ArrayDeque;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Visit partial blocks between the terrain rays, including the two rims of the blade. */
final class SlashBlockScan {
    interface Visitor {
        boolean loadedSection(int x, int y, int z);
        void visit(BlockPos pos);
    }

    private record Region(int x, int y, int z, int size) {}
    private final ArrayDeque<Region> pending = new ArrayDeque<>();
    private final SlashShape cut;
    private final Vec3 endPlane;

    SlashBlockScan(SlashShape cut) {
        this.cut = cut;
        endPlane = cut.direction(1).cross(cut.normal());
        AABB limits = cut.bounds();
        int x = Mth.floor(limits.minX) & ~15, y = Mth.floor(limits.minY) & ~15, z = Mth.floor(limits.minZ) & ~15;
        int size = 16;
        while (x + size <= limits.maxX || y + size <= limits.maxY || z + size <= limits.maxZ) size *= 2;
        pending.push(new Region(x, y, z, size));
    }

    boolean finished() { return pending.isEmpty(); }

    // One call costs at most one spatial subdivision or one block lookup.
    void step(Visitor visitor) {
        Region region = pending.pop();
        double half = region.size * 0.5;
        Vec3 center = new Vec3(region.x + half, region.y + half, region.z + half).subtract(cut.origin());
        double maxRadius = Math.hypot(SlashShape.DEPTH, SlashShape.HALF_THICKNESS) + Math.sqrt(3) * half;
        if (center.lengthSqr() > maxRadius * maxRadius
                || Math.abs(center.dot(cut.normal())) > SlashShape.HALF_THICKNESS + support(cut.normal(), half)
                || center.dot(cut.tangent()) < -support(cut.tangent(), half)
                || center.dot(endPlane) < -support(endPlane, half)) return;
        if (region.size == 16 && !visitor.loadedSection(region.x, region.y, region.z)) return;
        if (region.size == 1) {
            visitor.visit(new BlockPos(region.x, region.y, region.z));
            return;
        }
        int side = region.size / 2;
        for (int i = 0; i < 8; i++) pending.push(new Region(region.x + ((i & 1) != 0 ? side : 0),
                region.y + ((i & 2) != 0 ? side : 0), region.z + ((i & 4) != 0 ? side : 0), side));
    }

    private static double support(Vec3 axis, double half) {
        return half * (Math.abs(axis.x) + Math.abs(axis.y) + Math.abs(axis.z));
    }

    static VoxelShape partialShape(BlockGetter world, BlockPos pos, BlockState state) {
        if (state.isAir() || state.getBlock() instanceof LiquidBlock) return null;
        VoxelShape outline = state.getShape(world, pos);
        VoxelShape collision = state.getCollisionShape(world, pos);
        if (outline.isEmpty()) return collision.isEmpty() || Block.isShapeFullBlock(collision) ? null : collision;
        return Block.isShapeFullBlock(outline) && Block.isShapeFullBlock(collision) ? null : outline;
    }

    static Vec3 contact(SlashShape cut, VoxelShape shape, BlockPos pos) {
        for (AABB piece : shape.toAabbs()) {
            Vec3 hit = cut.contact(piece.move(pos));
            if (hit != null) return hit;
        }
        return null;
    }
}
