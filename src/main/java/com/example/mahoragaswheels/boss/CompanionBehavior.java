package com.example.mahoragaswheels.boss;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.inventory.SimpleInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.gen.structure.Structure;

final class CompanionBehavior {
    private static final int OWNER_PATH_RANGE = 24;
    private static final int OWNER_PATH_NODES = 1900;
    private static final double ENTRANCE_ROAM_RADIUS = 4.0;
    private static final double CALM_ROAM_RADIUS = 10.0;
    private static final int MIN_ACTIVITY_TICKS = 15 * 20;
    private static final int MAX_ACTIVITY_TICKS = 20 * 20;
    private enum Activity {
        WALK, INSPECT, LOOK
    }

    private final SimpleInventory carriedItems = new SimpleInventory(4);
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
    private Activity activity = Activity.LOOK;
    private int activityUntil;
    private int nextGlance;
    private float glanceYaw;
    private float glancePitch;
    private int nextFollow;
    private boolean followingOwner;
    private int nextItemCheck;
    private ItemEntity offeredItem;
    private ItemStack heldItem = ItemStack.EMPTY;
    private int assessAt;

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

    void explore(MahoragaCompanion companion, ServerWorld world, ServerPlayerEntity owner, boolean waiting) {
        companion.useWalking(true);
        if (!companion.isOnGround() && !companion.isTouchingWater()) {
            return;
        }
        BlockPos anchor = waiting ? entrance : owner.getBlockPos();
        double radius = waiting ? ENTRANCE_ROAM_RADIUS : CALM_ROAM_RADIUS;
        if (!waiting && companion.squaredDistanceTo(owner) > 144.0) {
            interrupt(companion, world);
            followingOwner = true;
            if (companion.age >= nextFollow) {
                nextFollow = companion.age + 16;
                companion.getNavigation().startMovingTo(owner, 1.12);
            }
            if (companion.getNavigation().isIdle()) {
                lookAround(companion);
            }
            return;
        }
        if (followingOwner) {
            companion.getNavigation().stop();
            followingOwner = false;
        }
        if (companion.age >= activityUntil) {
            interrupt(companion, world);
            activity = switch (activity) {
                case WALK -> Activity.INSPECT;
                case INSPECT -> Activity.LOOK;
                case LOOK -> Activity.WALK;
            };
            activityUntil = companion.age + MIN_ACTIVITY_TICKS
                    + companion.getRandom().nextInt(MAX_ACTIVITY_TICKS - MIN_ACTIVITY_TICKS + 1);
            nextInspection = companion.age;
        }
        if (checkOfferedItems(companion, world, owner, anchor, radius)) {
            return;
        }
        if (companion.age % 40 == 0) {
            eatIfHurt(companion);
        }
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
                if (watchedBlock == null && watchedMob == null) {
                    lookAround(companion);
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
            return;
        }
        if (companion.getNavigation().isIdle()) {
            lookAround(companion);
        }
        if (activity == Activity.LOOK) {
            return;
        }
        if (companion.age < nextInspection) {
            return;
        }
        nextInspection = companion.age + 30;
        if (activity == Activity.INSPECT
                && ((companion.getRandom().nextBoolean() && noticeMob(companion, world, anchor, radius))
                    || noticeBlock(companion, world, anchor, radius)
                    || noticeMob(companion, world, anchor, radius))) {
            return;
        }
        for (int i = 0; i < 8; i++) {
            BlockPos requested = randomPosition(companion, anchor, (int) radius);
            if (companion.squaredDistanceTo(Vec3d.ofBottomCenter(requested)) > 4.0
                    && walkTo(companion, world, requested, anchor, radius)) {
                break;
            }
        }
    }

    private void lookAround(MahoragaCompanion companion) {
        if (companion.age >= nextGlance) {
            int side = companion.getRandom().nextBoolean() ? 1 : -1;
            glanceYaw = companion.getYaw() + side * (35 + companion.getRandom().nextInt(101));
            glancePitch = companion.getRandom().nextInt(36) - 18;
            nextGlance = companion.age + 32 + companion.getRandom().nextInt(21);
        }
        float delta = MathHelper.wrapDegrees(glanceYaw - companion.getYaw());
        companion.setYaw(companion.getYaw() + MathHelper.clamp(delta, -6.0f, 6.0f));
        companion.setBodyYaw(companion.getYaw());
        Vec3d look = companion.getEyePos().add(Vec3d.fromPolar(glancePitch, glanceYaw).multiply(5.0));
        companion.getLookControl().lookAt(look.x, look.y, look.z, 45.0f, 35.0f);
    }

    private boolean checkOfferedItems(MahoragaCompanion companion, ServerWorld world, ServerPlayerEntity owner,
                                     BlockPos anchor, double radius) {
        if (!heldItem.isEmpty()) {
            if (companion.age < assessAt) {
                companion.getLookControl().lookAt(companion.getX(), companion.getBodyY(0.35), companion.getZ(),
                        35.0f, 35.0f);
            } else {
                ItemStack remainder = isUsefulFood(heldItem) ? carriedItems.addStack(heldItem) : heldItem;
                dropItem(companion, world, remainder);
                heldItem = ItemStack.EMPTY;
                eatIfHurt(companion);
            }
            return true;
        }
        if (offeredItem != null) {
            if (isOffered(offeredItem, owner, anchor, radius)) {
                var pos = offeredItem.getPos();
                companion.getLookControl().lookAt(pos.x, pos.y, pos.z, 45.0f, 35.0f);
                if (companion.squaredDistanceTo(offeredItem) <= 2.25
                        && world.raycast(new RaycastContext(companion.getEyePos(), pos, RaycastContext.ShapeType.COLLIDER,
                            RaycastContext.FluidHandling.NONE, companion)).getType() == HitResult.Type.MISS) {
                    heldItem = offeredItem.getStack().copy();
                    companion.sendPickup(offeredItem, heldItem.getCount());
                    offeredItem.discard();
                    offeredItem = null;
                    assessAt = companion.age + 14;
                    companion.getNavigation().stop();
                    return true;
                }
                if (!companion.getNavigation().isIdle()) {
                    return true;
                }
            }
            offeredItem = null;
            companion.getNavigation().stop();
        }
        if (companion.age < nextItemCheck) {
            return false;
        }
        nextItemCheck = companion.age + 20;
        var offers = new ArrayList<>(world.getEntitiesByClass(ItemEntity.class, companion.getBoundingBox().expand(6),
                item -> isOffered(item, owner, anchor, radius)));
        offers.sort(Comparator.comparingDouble(companion::squaredDistanceTo));
        for (ItemEntity offer : offers) {
            boolean close = companion.squaredDistanceTo(offer) <= 2.25;
            if (close || walkTo(companion, world, offer.getBlockPos(), anchor, radius)) {
                if (close) {
                    interrupt(companion, world);
                } else {
                    closeChest(world);
                    destination = null;
                    watchedMob = null;
                    watchedBlock = null;
                }
                offeredItem = offer;
                return true;
            }
        }
        return false;
    }

    private static boolean isOffered(ItemEntity item, ServerPlayerEntity owner, BlockPos anchor, double radius) {
        return item.isAlive() && !item.cannotPickup() && item.getOwner() == owner
                && withinRange(item.getBlockPos(), anchor, radius);
    }

    private static boolean isUsefulFood(ItemStack stack) {
        var food = stack.getItem().getFoodComponent();
        return food != null && food.getHunger() > 0 && food.getStatusEffects().isEmpty();
    }

    private void eatIfHurt(MahoragaCompanion companion) {
        for (int slot = 0; slot < carriedItems.size(); slot++) {
            var stack = carriedItems.getStack(slot);
            if (!stack.isEmpty()) {
                float healing = stack.getItem().getFoodComponent().getHunger();
                if (companion.getMaxHealth() - companion.getHealth() >= healing) {
                    carriedItems.removeStack(slot, 1);
                    companion.heal(healing);
                    companion.playSound(SoundEvents.ENTITY_GENERIC_EAT, 0.6f, 0.9f);
                    return;
                }
            }
        }
    }

    void dropCarriedItems(MahoragaCompanion companion, ServerWorld world) {
        dropItem(companion, world, heldItem);
        heldItem = ItemStack.EMPTY;
        for (int slot = 0; slot < carriedItems.size(); slot++) {
            dropItem(companion, world, carriedItems.removeStack(slot));
        }
    }

    private static void dropItem(MahoragaCompanion companion, ServerWorld world, ItemStack stack) {
        if (stack.isEmpty()) {
            return;
        }
        Vec3d forward = Vec3d.fromPolar(0, companion.getYaw());
        var drop = new ItemEntity(world, companion.getX(), companion.getBodyY(0.42), companion.getZ(),
                stack, forward.x * 0.28, 0.20, forward.z * 0.28);
        drop.setThrower(companion.getUuid());
        drop.setToDefaultPickupDelay();
        world.spawnEntity(drop);
        companion.swingHand(Hand.MAIN_HAND);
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
        if ((destination != null || offeredItem != null) && companion.isWalking()) {
            companion.getNavigation().stop();
        }
        closeChest(world);
        offeredItem = null;
        destination = null;
        watchedMob = null;
        watchedBlock = null;
        inspectUntil = 0;
    }

    private void closeChest(ServerWorld world) {
        if (openedChest != null) {
            var block = world.getBlockState(openedChest).getBlock();
            if (block instanceof ChestBlock && ChestBlockEntity.getPlayersLookingInChestCount(world, openedChest) == 0) {
                world.addSyncedBlockEvent(openedChest, block, 1, 0);
            }
            openedChest = null;
        }
    }
}
