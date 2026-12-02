package com.example.mahoragaswheels.boss;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.gen.structure.Structure;

final class CompanionBehavior {
    private static final int OWNER_PATH_RANGE = 24;
    private static final int OWNER_PATH_NODES = 1900;
    private static final double ENTRANCE_ROAM_RADIUS = 4.0;
    private static final double CALM_ROAM_RADIUS = 10.0;

    private BlockPos entrance;
    private int nextOwnerPathCheck;
    private MobEntity watchedMob;
    private BlockPos watchedBlock;
    private BlockPos lastExamined;
    private BlockPos openedChest;
    private BlockPos destination;
    private int nextInspection;
    private int inspectUntil;
    private int turnsLeft;
    private Direction viewpoint;

    boolean waitAtEntrance(MahoragaCompanion companion, ServerWorld world, ServerPlayerEntity owner, Vec3d offset) {
        double distance = offset.length();
        if (distance < 3.75) {
            entrance = null;
            return false;
        }
        Vec3d step = offset.multiply(Math.min(distance, 3.0) / distance);
        Box ahead = companion.getBoundingBox().contract(1.0e-5).stretch(step);
        if (!world.getBlockCollisions(companion, ahead).iterator().hasNext()) {
            entrance = null;
            return false;
        }
        if (distance <= OWNER_PATH_RANGE && companion.age >= nextOwnerPathCheck) {
            recheckEntrance(companion, world, owner);
        }
        return entrance != null;
    }

    boolean recheckEntrance(MahoragaCompanion companion, ServerWorld world, ServerPlayerEntity owner) {
        if (companion.squaredDistanceTo(owner) > OWNER_PATH_RANGE * OWNER_PATH_RANGE) {
            return entrance != null;
        }
        nextOwnerPathCheck = companion.age + 12;
        if (ownerCanWalkTo(world, owner.getBlockPos(), companion.getBoundingBox())) {
            if (entrance == null) {
                entrance = companion.getBlockPos();
            }
        } else {
            entrance = null;
        }
        return entrance != null;
    }

    private static boolean ownerCanWalkTo(ServerWorld world, BlockPos start, Box target) {
        return hasPlayerPath(start, target, feet -> walkableForPlayer(world, feet),
                pos -> fullBlock(world, pos), pos -> climbable(world, pos));
    }

    private static boolean hasPlayerPath(BlockPos start, Box target, Predicate<BlockPos> walkable,
                                         Predicate<BlockPos> solid, Predicate<BlockPos> climbable) {
        BlockPos first = walkable.test(start) ? start : start.up();
        if (!walkable.test(first)) {
            return false;
        }
        Box approach = target.expand(0.65, 0.75, 0.65);
        var open = new ArrayDeque<BlockPos>();
        Set<BlockPos> visited = new HashSet<>();
        open.add(first);
        visited.add(first);
        while (!open.isEmpty() && visited.size() <= OWNER_PATH_NODES) {
            BlockPos pos = open.removeFirst();
            if (approach.contains(Vec3d.ofBottomCenter(pos))
                    && hasNoSolidWall(solid, Vec3d.ofBottomCenter(pos).add(0, 0.9, 0), target)) {
                return true;
            }
            for (Direction side : Direction.Type.HORIZONTAL) {
                BlockPos horizontal = pos.offset(side);
                for (int dy = -1; dy <= 1; dy++) {
                    BlockPos next = horizontal.add(0, dy, 0);
                    if (Math.abs(next.getY() - first.getY()) > 8
                            || Math.abs(next.getX() - first.getX()) > OWNER_PATH_RANGE
                            || Math.abs(next.getZ() - first.getZ()) > OWNER_PATH_RANGE
                            || (dy > 0 && solid.test(pos.up(2)))
                            || (dy < 0 && solid.test(horizontal.up()))
                            || visited.contains(next) || !walkable.test(next)) {
                        continue;
                    }
                    visited.add(next);
                    open.addLast(next);
                }
            }
            if (climbable.test(pos) || climbable.test(pos.down())) {
                for (int dy : new int[]{-1, 1}) {
                    var next = pos.up(dy);
                    if (Math.abs(next.getY() - first.getY()) <= 8 && walkable.test(next) && visited.add(next)) {
                        open.addLast(next);
                    }
                }
            }
        }
        return false;
    }

    private static boolean walkableForPlayer(ServerWorld world, BlockPos feet) {
        return world.isInBuildLimit(feet.up()) && chunkLoaded(world, feet)
                && !fullBlock(world, feet) && !fullBlock(world, feet.up())
                && (climbable(world, feet) || climbable(world, feet.down())
                    || !world.getBlockState(feet.down()).getCollisionShape(world, feet.down()).isEmpty());
    }

    private static boolean fullBlock(ServerWorld world, BlockPos pos) {
        return !chunkLoaded(world, pos) || world.getBlockState(pos).isFullCube(world, pos);
    }

    private static boolean climbable(ServerWorld world, BlockPos pos) {
        return chunkLoaded(world, pos) && world.getBlockState(pos).isIn(BlockTags.CLIMBABLE);
    }

    private static boolean chunkLoaded(ServerWorld world, BlockPos pos) {
        return world.getChunkManager().isChunkLoaded(pos.getX() >> 4, pos.getZ() >> 4);
    }

    private static boolean hasNoSolidWall(Predicate<BlockPos> solid, Vec3d from, Box target) {
        Vec3d to = new Vec3d((target.minX + target.maxX) * 0.5,
                Math.max(target.minY + 0.125, Math.min(target.maxY - 0.125, from.y)),
                (target.minZ + target.maxZ) * 0.5);
        int samples = Math.max(1, (int) Math.ceil(from.distanceTo(to) * 4.0));
        for (int i = 1; i < samples; i++) {
            if (solid.test(BlockPos.ofFloored(from.lerp(to, (double) i / samples)))) {
                return false;
            }
        }
        return true;
    }

    boolean explore(MahoragaCompanion companion, ServerWorld world, ServerPlayerEntity owner, boolean waiting) {
        BlockPos anchor = waiting ? entrance : owner.getBlockPos();
        double radius = waiting ? ENTRANCE_ROAM_RADIUS : CALM_ROAM_RADIUS;
        if (!companion.isOnGround()) {
            if (walkSpot(companion, world, companion.getBlockPos(), 4) == null) {
                return false;
            }
            companion.useWalking(true);
            return true;
        }
        companion.useWalking(true);
        if ((watchedMob != null && (!watchedMob.isAlive() || watchedMob.getWorld() != world
                || watchedMob.squaredDistanceTo(Vec3d.ofCenter(anchor)) > radius * radius))
                || (destination != null && !withinRange(destination, anchor, radius))) {
            interrupt(companion, world);
        }
        if (destination != null) {
            Vec3d look = watchedMob == null
                    ? watchedBlock == null ? Vec3d.ofCenter(destination) : Vec3d.ofCenter(watchedBlock)
                    : watchedMob.getEyePos();
            if (watchedBlock != null || watchedMob != null) {
                companion.getLookControl().lookAt(look.x, look.y, look.z, 45.0f, 35.0f);
            }
            if (companion.squaredDistanceTo(Vec3d.ofBottomCenter(destination)) <= 2.25) {
                companion.getNavigation().stop();
                if (inspectUntil == 0) {
                    inspectUntil = companion.age + 20 + companion.getRandom().nextInt(24);
                    maybeOpenChest(companion, world);
                }
                if (companion.age >= inspectUntil) {
                    if (watchedMob != null && turnsLeft > 0 && walkAroundMob(companion, world, anchor, radius)) {
                        turnsLeft--;
                    } else {
                        interrupt(companion, world);
                        nextInspection = companion.age + 20 + companion.getRandom().nextInt(48);
                    }
                }
            } else if (companion.getNavigation().isIdle()) {
                interrupt(companion, world);
                nextInspection = companion.age + 12;
            }
            return true;
        }
        if (companion.age < nextInspection) {
            return true;
        }
        nextInspection = companion.age + 30;
        if (companion.getRandom().nextInt(3) == 0 && noticeMob(companion, world, anchor, radius)) {
            return true;
        }
        if (!noticeBlock(companion, world, anchor, radius)) {
            for (int i = 0; i < 4; i++) {
                if (walkTo(companion, world, randomPosition(companion, anchor, (int) radius), anchor, radius)) {
                    break;
                }
            }
        }
        return true;
    }

    private boolean noticeMob(MahoragaCompanion companion, ServerWorld world, BlockPos anchor, double radius) {
        var mobs = world.getEntitiesByClass(MobEntity.class, new Box(anchor).expand(radius),
                mob -> mob != companion && mob.isAlive() && mob.getTarget() == null
                        && withinRange(mob.getBlockPos(), anchor, radius));
        if (mobs.isEmpty()) {
            return false;
        }
        watchedMob = mobs.get(companion.getRandom().nextInt(mobs.size()));
        viewpoint = companion.getHorizontalFacing();
        turnsLeft = 1 + companion.getRandom().nextInt(2);
        if (walkAroundMob(companion, world, anchor, radius)) {
            return true;
        }
        watchedMob = null;
        return false;
    }

    private boolean walkAroundMob(MahoragaCompanion companion, ServerWorld world, BlockPos anchor, double radius) {
        var focus = watchedMob.getBlockPos();
        for (int i = 0; i < 3; i++) {
            viewpoint = viewpoint.rotateYClockwise();
            if (walkTo(companion, world, focus.offset(viewpoint, (int) Math.ceil(companion.getWidth() + 1.5)),
                    anchor, radius)) {
                return true;
            }
        }
        return false;
    }

    private boolean noticeBlock(MahoragaCompanion companion, ServerWorld world, BlockPos anchor, double radius) {
        for (int i = 0; i < 18; i++) {
            BlockPos focus = randomPosition(companion, anchor, (int) radius)
                    .up(companion.getRandom().nextInt(5) - 1);
            if (focus.equals(lastExamined) || !withinRange(focus, anchor, radius) || !noteworthy(world, focus)) {
                continue;
            }
            Direction side = Direction.Type.HORIZONTAL.random(companion.getRandom());
            for (int j = 0; j < 3; j++, side = side.rotateYClockwise()) {
                if (walkTo(companion, world, focus.offset(side, (int) Math.ceil(companion.getWidth() * 0.5 + 1.25)),
                        anchor, radius)) {
                    watchedBlock = focus;
                    lastExamined = focus;
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean noteworthy(ServerWorld world, BlockPos pos) {
        if (!chunkLoaded(world, pos)) {
            return false;
        }
        BlockState state = world.getBlockState(pos);
        if (state.isAir()) {
            return false;
        }
        if (state.getBlock() instanceof ChestBlock || state.isIn(BlockTags.LOGS) || state.isIn(BlockTags.LEAVES)
                || state.isIn(BlockTags.FLOWERS) || state.isIn(BlockTags.CROPS) || state.isIn(BlockTags.SAPLINGS)
                || state.isIn(BlockTags.PLANKS) || state.isIn(BlockTags.STAIRS) || state.isIn(BlockTags.WALLS)
                || state.isOf(Blocks.BRICKS) || state.isOf(Blocks.STONE_BRICKS) || state.isOf(Blocks.COBBLESTONE)
                || state.isOf(Blocks.GLASS)) {
            return true;
        }
        if (!fullBlock(world, pos)) {
            return false;
        }
        var structures = world.getStructureAccessor();
        for (Structure structure : structures.getStructureReferences(pos).keySet()) {
            if (structures.getStructureContaining(pos, structure).hasChildren()) {
                return true;
            }
        }
        return false;
    }

    private boolean walkTo(MahoragaCompanion companion, ServerWorld world, BlockPos requested, BlockPos anchor,
                           double radius) {
        BlockPos spot = walkSpot(companion, world, requested.up(2), 5);
        if (spot == null || !withinRange(spot, anchor, radius)) {
            return false;
        }
        var path = companion.getNavigation().findPathTo(spot, 0);
        if (path == null || !path.reachesTarget() || !companion.getNavigation().startMovingAlong(path, 0.80)) {
            return false;
        }
        destination = spot;
        inspectUntil = 0;
        return true;
    }

    private static BlockPos walkSpot(MahoragaCompanion companion, ServerWorld world, BlockPos start, int depth) {
        for (int i = 0; i <= depth; i++) {
            BlockPos pos = start.down(i);
            if (!world.isInBuildLimit(pos) || !chunkLoaded(world, pos)) {
                continue;
            }
            var floor = pos.down();
            if (!world.getBlockState(floor).isSideSolidFullSquare(world, floor, Direction.UP)) {
                continue;
            }
            Box atPos = companion.getDimensions(companion.getPose()).getBoxAt(Vec3d.ofBottomCenter(pos));
            if (atPos.maxY < world.getTopY() && world.getWorldBorder().contains(atPos)
                    && !world.getBlockCollisions(companion, atPos.contract(1.0e-5)).iterator().hasNext()) {
                return pos;
            }
        }
        return null;
    }

    private static BlockPos randomPosition(MahoragaCompanion companion, BlockPos center, int radius) {
        var random = companion.getRandom();
        return center.add(random.nextInt(2 * radius + 1) - radius, 0, random.nextInt(2 * radius + 1) - radius);
    }

    private static boolean withinRange(BlockPos pos, BlockPos anchor, double radius) {
        return pos.getSquaredDistance(anchor) <= radius * radius;
    }

    private void maybeOpenChest(MahoragaCompanion companion, ServerWorld world) {
        if (watchedBlock != null && companion.getRandom().nextInt(3) == 0) {
            var block = world.getBlockState(watchedBlock).getBlock();
            if (block instanceof ChestBlock && !fullBlock(world, watchedBlock.up())
                    && ChestBlockEntity.getPlayersLookingInChestCount(world, watchedBlock) == 0
                    && world.raycast(new RaycastContext(companion.getEyePos(), Vec3d.ofCenter(watchedBlock),
                        RaycastContext.ShapeType.OUTLINE, RaycastContext.FluidHandling.NONE, companion))
                        .getBlockPos().equals(watchedBlock)) {
                world.addSyncedBlockEvent(watchedBlock, block, 1, 1);
                openedChest = watchedBlock;
            }
        }
    }

    void interrupt(MahoragaCompanion companion, ServerWorld world) {
        if (destination != null && companion.isWalking()) {
            companion.getNavigation().stop();
        }
        if (openedChest != null) {
            var block = world.getBlockState(openedChest).getBlock();
            if (block instanceof ChestBlock && ChestBlockEntity.getPlayersLookingInChestCount(world, openedChest) == 0) {
                world.addSyncedBlockEvent(openedChest, block, 1, 0);
            }
            openedChest = null;
        }
        destination = null;
        watchedMob = null;
        watchedBlock = null;
        inspectUntil = 0;
    }
}
