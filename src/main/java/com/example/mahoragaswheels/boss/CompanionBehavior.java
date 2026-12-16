package com.example.mahoragaswheels.boss;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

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

    private final SimpleContainer carriedItems = new SimpleContainer(4);
    private BlockPos entrance;
    private int nextOwnerPathCheck;
    private Mob watchedMob;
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
    private int nextItemCheck;
    private ItemEntity offeredItem;
    private ItemStack heldItem = ItemStack.EMPTY;
    private int assessAt;

    boolean waitAtEntrance(MahoragaCompanion companion, ServerLevel world, ServerPlayer owner, Vec3 offset) {
        double distance = offset.length();
        if (distance < 3.75 || distance > OWNER_PATH_RANGE) {
            entrance = null;
            return false;
        }
        Vec3 step = offset.scale(Math.min(distance, 3.0) / distance);
        AABB ahead = companion.getBoundingBox().deflate(1.0e-5).expandTowards(step);
        if (!world.getBlockCollisions(companion, ahead).iterator().hasNext()) {
            entrance = null;
            return false;
        }
        if (distance <= OWNER_PATH_RANGE && companion.tickCount >= nextOwnerPathCheck) {
            recheckEntrance(companion, world, owner);
        }
        return entrance != null;
    }

    boolean recheckEntrance(MahoragaCompanion companion, ServerLevel world, ServerPlayer owner) {
        if (companion.distanceToSqr(owner) > OWNER_PATH_RANGE * OWNER_PATH_RANGE) {
            entrance = null;
            return false;
        }
        nextOwnerPathCheck = companion.tickCount + 12;
        // A step or bend can block the straight line even when this particular body fits the path.
        if (companion.isWalking()) {
            var route = companion.getNavigation().createPath(owner.blockPosition(), 1);
            if (route != null && route.canReach()) {
                entrance = null;
                return false;
            }
        }
        if (ownerCanWalkTo(world, owner.blockPosition(), companion.getBoundingBox())) {
            if (entrance == null) {
                entrance = companion.blockPosition();
            }
        } else {
            entrance = null;
        }
        return entrance != null;
    }

    static boolean ownerCanWalkTo(ServerLevel world, BlockPos start, AABB target) {
        return hasPlayerPath(start, target, feet -> walkableForPlayer(world, feet),
                pos -> fullBlock(world, pos), pos -> climbable(world, pos));
    }

    private static boolean hasPlayerPath(BlockPos start, AABB target, Predicate<BlockPos> walkable,
                                         Predicate<BlockPos> solid, Predicate<BlockPos> climbable) {
        BlockPos first = walkable.test(start) ? start : start.above();
        if (!walkable.test(first)) {
            return false;
        }
        AABB approach = target.inflate(0.65, 0.75, 0.65);
        var open = new ArrayDeque<BlockPos>();
        Set<BlockPos> visited = new HashSet<>();
        open.add(first);
        visited.add(first);
        while (!open.isEmpty() && visited.size() <= OWNER_PATH_NODES) {
            BlockPos pos = open.removeFirst();
            if (approach.contains(Vec3.atBottomCenterOf(pos))
                    && hasNoSolidWall(solid, Vec3.atBottomCenterOf(pos).add(0, 0.9, 0), target)) {
                return true;
            }
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockPos horizontal = pos.relative(side);
                for (int dy = -1; dy <= 1; dy++) {
                    BlockPos next = horizontal.offset(0, dy, 0);
                    if (Math.abs(next.getY() - first.getY()) > 8
                            || Math.abs(next.getX() - first.getX()) > OWNER_PATH_RANGE
                            || Math.abs(next.getZ() - first.getZ()) > OWNER_PATH_RANGE
                            || (dy > 0 && solid.test(pos.above(2)))
                            || (dy < 0 && solid.test(horizontal.above()))
                            || visited.contains(next) || !walkable.test(next)) {
                        continue;
                    }
                    visited.add(next);
                    open.addLast(next);
                }
            }
            if (climbable.test(pos) || climbable.test(pos.below())) {
                for (int dy : new int[]{-1, 1}) {
                    var next = pos.above(dy);
                    if (Math.abs(next.getY() - first.getY()) <= 8 && walkable.test(next) && visited.add(next)) {
                        open.addLast(next);
                    }
                }
            }
        }
        return false;
    }

    private static boolean walkableForPlayer(ServerLevel world, BlockPos feet) {
        return world.isInWorldBounds(feet.above()) && chunkLoaded(world, feet)
                && !fullBlock(world, feet) && !fullBlock(world, feet.above())
                && (climbable(world, feet) || climbable(world, feet.below())
                    || !world.getBlockState(feet.below()).getCollisionShape(world, feet.below()).isEmpty());
    }

    private static boolean fullBlock(ServerLevel world, BlockPos pos) {
        return !chunkLoaded(world, pos) || world.getBlockState(pos).isCollisionShapeFullBlock(world, pos);
    }

    private static boolean climbable(ServerLevel world, BlockPos pos) {
        return chunkLoaded(world, pos) && world.getBlockState(pos).is(BlockTags.CLIMBABLE);
    }

    private static boolean chunkLoaded(ServerLevel world, BlockPos pos) {
        return world.getChunkSource().hasChunk(pos.getX() >> 4, pos.getZ() >> 4);
    }

    private static boolean hasNoSolidWall(Predicate<BlockPos> solid, Vec3 from, AABB target) {
        Vec3 to = new Vec3((target.minX + target.maxX) * 0.5,
                Math.max(target.minY + 0.125, Math.min(target.maxY - 0.125, from.y)),
                (target.minZ + target.maxZ) * 0.5);
        int samples = Math.max(1, (int) Math.ceil(from.distanceTo(to) * 4.0));
        for (int i = 1; i < samples; i++) {
            if (solid.test(BlockPos.containing(from.lerp(to, (double) i / samples)))) {
                return false;
            }
        }
        return true;
    }

    void explore(MahoragaCompanion companion, ServerLevel world, ServerPlayer owner,
                 boolean waiting) {
        companion.useWalking(true);
        if (!companion.onGround() && !companion.isInWater()) {
            return;
        }
        BlockPos anchor = waiting ? entrance : owner.blockPosition();
        double radius = waiting ? ENTRANCE_ROAM_RADIUS : CALM_ROAM_RADIUS;
        if (companion.tickCount >= activityUntil) {
            interrupt(companion, world);
            activity = switch (activity) {
                case WALK -> Activity.INSPECT;
                case INSPECT -> Activity.LOOK;
                case LOOK -> Activity.WALK;
            };
            activityUntil = companion.tickCount + MIN_ACTIVITY_TICKS
                    + companion.getRandom().nextInt(MAX_ACTIVITY_TICKS - MIN_ACTIVITY_TICKS + 1);
            nextInspection = companion.tickCount;
        }
        if (checkOfferedItems(companion, world, owner, anchor, radius)) {
            return;
        }
        if (companion.tickCount % 40 == 0) {
            eatIfHurt(companion);
        }
        if ((watchedMob != null && (!watchedMob.isAlive() || watchedMob.level() != world
                || watchedMob.distanceToSqr(Vec3.atCenterOf(anchor)) > radius * radius))
                || (destination != null && !withinRange(destination, anchor, radius))) {
            interrupt(companion, world);
        }
        if (destination != null) {
            Vec3 look = watchedMob == null
                    ? watchedBlock == null ? Vec3.atCenterOf(destination) : Vec3.atCenterOf(watchedBlock)
                    : watchedMob.getEyePosition();
            if (watchedBlock != null || watchedMob != null) {
                companion.getLookControl().setLookAt(look.x, look.y, look.z, 45.0f, 35.0f);
            }
            if (companion.distanceToSqr(Vec3.atBottomCenterOf(destination)) <= 2.25) {
                companion.getNavigation().stop();
                if (inspectUntil == 0) {
                    inspectUntil = companion.tickCount + 20 + companion.getRandom().nextInt(24);
                    maybeOpenChest(companion, world);
                }
                if (watchedBlock == null && watchedMob == null) {
                    lookAround(companion);
                }
                if (companion.tickCount >= inspectUntil) {
                    if (watchedMob != null && turnsLeft > 0 && walkAroundMob(companion, world, anchor, radius)) {
                        turnsLeft--;
                    } else {
                        interrupt(companion, world);
                        nextInspection = companion.tickCount + 20 + companion.getRandom().nextInt(48);
                    }
                }
            } else if (companion.getNavigation().isDone()) {
                interrupt(companion, world);
                nextInspection = companion.tickCount + 12;
            }
            return;
        }
        if (companion.getNavigation().isDone()) {
            lookAround(companion);
        }
        if (activity == Activity.LOOK) {
            return;
        }
        if (companion.tickCount < nextInspection) {
            return;
        }
        nextInspection = companion.tickCount + 30;
        if (activity == Activity.INSPECT
                && ((companion.getRandom().nextBoolean() && noticeMob(companion, world, anchor, radius))
                    || noticeBlock(companion, world, anchor, radius)
                    || noticeMob(companion, world, anchor, radius))) {
            return;
        }
        for (int i = 0; i < 8; i++) {
            BlockPos requested = randomPosition(companion, anchor, (int) radius);
            if (companion.distanceToSqr(Vec3.atBottomCenterOf(requested)) > 4.0
                    && walkTo(companion, world, requested, anchor, radius)) {
                break;
            }
        }
    }

    private void lookAround(MahoragaCompanion companion) {
        if (companion.tickCount >= nextGlance) {
            int side = companion.getRandom().nextBoolean() ? 1 : -1;
            glanceYaw = companion.getYRot() + side * (35 + companion.getRandom().nextInt(101));
            glancePitch = companion.getRandom().nextInt(36) - 18;
            nextGlance = companion.tickCount + 32 + companion.getRandom().nextInt(21);
        }
        float delta = Mth.wrapDegrees(glanceYaw - companion.getYRot());
        companion.setYRot(companion.getYRot() + Math.clamp(delta, -6.0f, 6.0f));
        companion.setYBodyRot(companion.getYRot());
        Vec3 look = companion.getEyePosition().add(Vec3.directionFromRotation(glancePitch, glanceYaw).scale(5.0));
        companion.getLookControl().setLookAt(look.x, look.y, look.z, 45.0f, 35.0f);
    }

    MahoragaBossEntity.Motion currentMotion() {
        if (!heldItem.isEmpty()) return MahoragaBossEntity.Motion.HOLD;
        if (openedChest != null) return MahoragaBossEntity.Motion.CHEST;
        if (watchedBlock != null) return MahoragaBossEntity.Motion.STUDY;
        if (watchedMob != null) return MahoragaBossEntity.Motion.WATCH;
        return MahoragaBossEntity.Motion.IDLE;
    }

    ItemStack heldItem() { return heldItem; }

    private boolean checkOfferedItems(MahoragaCompanion companion, ServerLevel world, ServerPlayer owner,
                                     BlockPos anchor, double radius) {
        if (!heldItem.isEmpty()) {
            if (companion.tickCount < assessAt) {
                companion.getLookControl().setLookAt(companion.getX(), companion.getY(0.35), companion.getZ(),
                        35.0f, 35.0f);
            } else {
                ItemStack remainder = isUsefulFood(heldItem) ? carriedItems.addItem(heldItem) : heldItem;
                dropItem(companion, world, remainder);
                heldItem = ItemStack.EMPTY;
                eatIfHurt(companion);
            }
            return true;
        }
        if (offeredItem != null) {
            if (isOffered(offeredItem, owner, anchor, radius)) {
                var pos = offeredItem.position();
                companion.getLookControl().setLookAt(pos.x, pos.y, pos.z, 45.0f, 35.0f);
                if (companion.distanceToSqr(offeredItem) <= 2.25
                        && world.clip(new ClipContext(companion.getEyePosition(), pos, ClipContext.Block.COLLIDER,
                            ClipContext.Fluid.NONE, companion)).getType() == HitResult.Type.MISS) {
                    heldItem = offeredItem.getItem().copy();
                    companion.gesture(MahoragaBossEntity.Motion.PICKUP, 6);
                    companion.take(offeredItem, heldItem.getCount());
                    offeredItem.discard();
                    offeredItem = null;
                    assessAt = companion.tickCount + 14;
                    companion.getNavigation().stop();
                    return true;
                }
                if (!companion.getNavigation().isDone()) {
                    return true;
                }
            }
            offeredItem = null;
            companion.getNavigation().stop();
        }
        if (companion.tickCount < nextItemCheck) {
            return false;
        }
        nextItemCheck = companion.tickCount + 20;
        var offers = new ArrayList<>(world.getEntitiesOfClass(ItemEntity.class, companion.getBoundingBox().inflate(6),
                item -> isOffered(item, owner, anchor, radius)));
        offers.sort(Comparator.comparingDouble(companion::distanceToSqr));
        for (ItemEntity offer : offers) {
            boolean close = companion.distanceToSqr(offer) <= 2.25;
            if (close || walkTo(companion, world, offer.blockPosition(), anchor, radius)) {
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

    private static boolean isOffered(ItemEntity item, ServerPlayer owner, BlockPos anchor, double radius) {
        return item.isAlive() && !item.hasPickUpDelay() && item.getOwner() == owner
                && withinRange(item.blockPosition(), anchor, radius);
    }

    private static boolean isUsefulFood(ItemStack stack) {
        var food = stack.get(net.minecraft.core.component.DataComponents.FOOD);
        return food != null && food.nutrition() > 0 && stack.getOrDefault(net.minecraft.core.component.DataComponents.CONSUMABLE, net.minecraft.world.item.component.Consumables.DEFAULT_FOOD).onConsumeEffects().isEmpty();
    }

    private void eatIfHurt(MahoragaCompanion companion) {
        for (int slot = 0; slot < carriedItems.getContainerSize(); slot++) {
            var stack = carriedItems.getItem(slot);
            if (!stack.isEmpty()) {
                float healing = stack.get(net.minecraft.core.component.DataComponents.FOOD).nutrition();
                if (companion.getMaxHealth() - companion.getHealth() >= healing) {
                    carriedItems.removeItem(slot, 1);
                    companion.gesture(MahoragaBossEntity.Motion.EAT, 14);
                    companion.heal(healing);
                    companion.playSound(SoundEvents.GENERIC_EAT, 0.6f, 0.9f);
                    return;
                }
            }
        }
    }

    void dropCarriedItems(MahoragaCompanion companion, ServerLevel world) {
        dropItem(companion, world, heldItem);
        heldItem = ItemStack.EMPTY;
        for (int slot = 0; slot < carriedItems.getContainerSize(); slot++) {
            dropItem(companion, world, carriedItems.removeItemNoUpdate(slot));
        }
    }

    private static void dropItem(MahoragaCompanion companion, ServerLevel world, ItemStack stack) {
        if (stack.isEmpty()) {
            return;
        }
        Vec3 forward = Vec3.directionFromRotation(0, companion.getYRot());
        var drop = new ItemEntity(world, companion.getX(), companion.getY(0.42), companion.getZ(),
                stack, forward.x * 0.28, 0.20, forward.z * 0.28);
        drop.setThrower(companion);
        drop.setDefaultPickUpDelay();
        world.addFreshEntity(drop);
        companion.gesture(MahoragaBossEntity.Motion.TOSS, 7);
        companion.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT);
    }

    private boolean noticeMob(MahoragaCompanion companion, ServerLevel world, BlockPos anchor, double radius) {
        var mobs = world.getEntitiesOfClass(Mob.class, new AABB(anchor).inflate(radius),
                mob -> mob != companion && mob.isAlive() && mob.getTarget() == null
                        && withinRange(mob.blockPosition(), anchor, radius));
        if (mobs.isEmpty()) {
            return false;
        }
        watchedMob = mobs.get(companion.getRandom().nextInt(mobs.size()));
        viewpoint = companion.getDirection();
        turnsLeft = 1 + companion.getRandom().nextInt(2);
        if (walkAroundMob(companion, world, anchor, radius)) {
            return true;
        }
        watchedMob = null;
        return false;
    }

    private boolean walkAroundMob(MahoragaCompanion companion, ServerLevel world, BlockPos anchor, double radius) {
        var focus = watchedMob.blockPosition();
        for (int i = 0; i < 3; i++) {
            viewpoint = viewpoint.getClockWise();
            if (walkTo(companion, world, focus.relative(viewpoint, (int) Math.ceil(companion.getBbWidth() + 1.5)),
                    anchor, radius)) {
                return true;
            }
        }
        return false;
    }

    private boolean noticeBlock(MahoragaCompanion companion, ServerLevel world, BlockPos anchor, double radius) {
        for (int i = 0; i < 18; i++) {
            BlockPos focus = randomPosition(companion, anchor, (int) radius)
                    .above(companion.getRandom().nextInt(5) - 1);
            if (focus.equals(lastExamined) || !withinRange(focus, anchor, radius) || !noteworthy(world, focus)) {
                continue;
            }
            Direction side = Direction.Plane.HORIZONTAL.getRandomDirection(companion.getRandom());
            for (int j = 0; j < 3; j++, side = side.getClockWise()) {
                if (walkTo(companion, world, focus.relative(side, (int) Math.ceil(companion.getBbWidth() * 0.5 + 1.25)),
                        anchor, radius)) {
                    watchedBlock = focus;
                    lastExamined = focus;
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean noteworthy(ServerLevel world, BlockPos pos) {
        if (!chunkLoaded(world, pos)) {
            return false;
        }
        BlockState state = world.getBlockState(pos);
        if (state.isAir()) {
            return false;
        }
        if (state.getBlock() instanceof ChestBlock || state.is(BlockTags.LOGS) || state.is(BlockTags.LEAVES)
                || state.is(BlockTags.FLOWERS) || state.is(BlockTags.CROPS) || state.is(BlockTags.SAPLINGS)
                || state.is(BlockTags.PLANKS) || state.is(BlockTags.STAIRS) || state.is(BlockTags.WALLS)
                || state.is(Blocks.BRICKS) || state.is(Blocks.STONE_BRICKS) || state.is(Blocks.COBBLESTONE)
                || state.is(Blocks.GLASS)) {
            return true;
        }
        if (!fullBlock(world, pos)) {
            return false;
        }
        var structures = world.structureManager();
        for (Structure structure : structures.getAllStructuresAt(pos).keySet()) {
            if (structures.getStructureWithPieceAt(pos.getX(), pos.getY(), pos.getZ(), structure) != null) {
                return true;
            }
        }
        return false;
    }

    private boolean walkTo(MahoragaCompanion companion, ServerLevel world, BlockPos requested, BlockPos anchor,
                           double radius) {
        BlockPos spot = walkSpot(companion, world, requested.above(2), 5);
        if (spot == null || !withinRange(spot, anchor, radius)) {
            return false;
        }
        var path = companion.getNavigation().createPath(spot, 0);
        if (path == null || !path.canReach() || !companion.getNavigation().moveTo(path, 0.80)) {
            return false;
        }
        destination = spot;
        inspectUntil = 0;
        return true;
    }

    private static BlockPos walkSpot(MahoragaCompanion companion, ServerLevel world, BlockPos start, int depth) {
        for (int i = 0; i <= depth; i++) {
            BlockPos pos = start.below(i);
            if (!world.isInWorldBounds(pos) || !chunkLoaded(world, pos)) {
                continue;
            }
            var floor = pos.below();
            if (!world.getBlockState(floor).isFaceSturdy(world, floor, Direction.UP)) {
                continue;
            }
            AABB atPos = companion.getDimensions(companion.getPose()).makeBoundingBox(Vec3.atBottomCenterOf(pos));
            if (atPos.maxY < world.getMaxY() && world.getWorldBorder().isWithinBounds(atPos)
                    && !world.getBlockCollisions(companion, atPos.deflate(1.0e-5)).iterator().hasNext()) {
                return pos;
            }
        }
        return null;
    }

    private static BlockPos randomPosition(MahoragaCompanion companion, BlockPos center, int radius) {
        var random = companion.getRandom();
        return center.offset(random.nextInt(2 * radius + 1) - radius, 0, random.nextInt(2 * radius + 1) - radius);
    }

    private static boolean withinRange(BlockPos pos, BlockPos anchor, double radius) {
        return pos.distSqr(anchor) <= radius * radius;
    }

    private void maybeOpenChest(MahoragaCompanion companion, ServerLevel world) {
        if (watchedBlock != null && companion.getRandom().nextInt(3) == 0) {
            var block = world.getBlockState(watchedBlock).getBlock();
            if (block instanceof ChestBlock && !fullBlock(world, watchedBlock.above())
                    && ChestBlockEntity.getOpenCount(world, watchedBlock) == 0
                    && world.clip(new ClipContext(companion.getEyePosition(), Vec3.atCenterOf(watchedBlock),
                        ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, companion))
                        .getBlockPos().equals(watchedBlock)) {
                world.blockEvent(watchedBlock, block, 1, 1);
                openedChest = watchedBlock;
            }
        }
    }

    void interrupt(MahoragaCompanion companion, ServerLevel world) {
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

    private void closeChest(ServerLevel world) {
        if (openedChest != null) {
            var block = world.getBlockState(openedChest).getBlock();
            if (block instanceof ChestBlock && ChestBlockEntity.getOpenCount(world, openedChest) == 0) {
                world.blockEvent(openedChest, block, 1, 0);
            }
            openedChest = null;
        }
    }
}
