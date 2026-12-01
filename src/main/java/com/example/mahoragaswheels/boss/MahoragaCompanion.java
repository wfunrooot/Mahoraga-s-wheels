package com.example.mahoragaswheels.boss;

import com.example.mahoragaswheels.MahoragasWheels;
import java.util.Comparator;
import java.util.UUID;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.ai.control.FlightMoveControl;
import net.minecraft.entity.ai.pathing.BirdNavigation;
import net.minecraft.entity.ai.pathing.EntityNavigation;
import net.minecraft.entity.attribute.DefaultAttributeContainer;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.GameRules;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;

/** A temporary manifestation. Ownership and the victory gate live in CompanionShadows. */
public final class MahoragaCompanion extends PathAwareEntity {
    private static final double NEAR_OWNER = 8.0;
    private static final double THROW_RANGE = 16.0;
    private static final int FOLLOW_SAMPLE_INTERVAL = 10;
    private static final int TICKET_RADIUS = 2;
    private static final ChunkTicketType<UUID> FOLLOW_TICKET = ChunkTicketType.create(
            "mahoragas_wheels_companion_flight", Comparator.<UUID>naturalOrder(), 40);
    private static final TagKey<Block> ESCAPE_BREAKABLE = TagKey.of(
            RegistryKeys.BLOCK, new Identifier(MahoragasWheels.MOD_ID, "companion_escape_breakable"));
    private static final double[] ESCAPE_RAY_HEIGHTS = {0.35, 1.15, 2.05, 2.55};

    private UUID owner;
    private ChunkPos flightTicket;
    private Vec3d previousPosition;
    private double previousOwnerDistance;
    private int lastNearOwner = -1000;
    private int lastOwnerDeparture = -1000;
    private int stalledSamples;
    private Vec3d escapeOrigin;

    public MahoragaCompanion(EntityType<? extends MahoragaCompanion> type, World world) {
        super(type, world);
        moveControl = new FlightMoveControl(this, 55, true);
        setNoGravity(true);
        setPersistent();
    }

    static DefaultAttributeContainer.Builder createAttributes() {
        return createMobAttributes()
                .add(EntityAttributes.GENERIC_MAX_HEALTH, 80.0)
                .add(EntityAttributes.GENERIC_MOVEMENT_SPEED, 0.34)
                .add(EntityAttributes.GENERIC_FLYING_SPEED, 0.66)
                .add(EntityAttributes.GENERIC_FOLLOW_RANGE, 32.0);
    }

    @Override
    protected EntityNavigation createNavigation(World world) {
        BirdNavigation navigation = new BirdNavigation(this, world);
        navigation.setCanEnterOpenDoors(true);
        return navigation;
    }

    void bind(UUID owner) {
        this.owner = owner;
    }

    @Override
    protected void mobTick() {
        super.mobTick();
        if (!(getWorld() instanceof ServerWorld world) || !isAlive()) {
            return;
        }
        ServerPlayerEntity player = findOwner(world);
        if (player == null || player.getWorld() != world || !player.isAlive() || player.isSpectator()) {
            goToShadow();
            return;
        }
        double ownerDistance = distanceTo(player);
        if (ownerDistance <= NEAR_OWNER) {
            lastNearOwner = age;
        }
        keepFlightChunkLoaded(world);
        if (age % FOLLOW_SAMPLE_INTERVAL == 0) {
            checkForTrap(world, player, ownerDistance);
        }
        flyTowards(world, player);
    }

    private ServerPlayerEntity findOwner(ServerWorld world) {
        return owner == null ? null : world.getServer().getPlayerManager().getPlayer(owner);
    }

    private void flyTowards(ServerWorld world, ServerPlayerEntity player) {
        Vec3d toOwner = player.getPos().add(0.0, 0.7, 0.0).subtract(getPos());
        Vec3d flight = flightStep(toOwner);
        if (flight.lengthSquared() == 0.0) {
            getNavigation().stop();
            setVelocity(Vec3d.ZERO);
            return;
        }
        if (world.isSpaceEmpty(this, getBoundingBox().stretch(flight))) {
            getNavigation().stop();
            getLookControl().lookAt(player, 55.0f, 35.0f);
            setVelocity(flight);
            return;
        }
        if (age % FOLLOW_SAMPLE_INTERVAL == 0) {
            Vec3d waypoint = getPos().add(toOwner.normalize().multiply(Math.min(toOwner.length(), 14.0)));
            getNavigation().startMovingTo(waypoint.x, waypoint.y, waypoint.z, 1.0);
        }
        if (getNavigation().isIdle() && world.isSpaceEmpty(this, getBoundingBox().stretch(0.0, 0.65, 0.0))) {
            setVelocity(0.0, 0.65, 0.0);
        }
    }

    private static Vec3d flightStep(Vec3d toOwner) {
        double distance = toOwner.length();
        if (distance <= 3.0) {
            return Vec3d.ZERO;
        }
        return toOwner.multiply(Math.min((distance - 3.0) * 0.22, 2.05) / distance);
    }

    private void keepFlightChunkLoaded(ServerWorld world) {
        ChunkPos current = getChunkPos();
        if (current.equals(flightTicket) && age % 15 != 0) {
            return;
        }
        world.getChunkManager().addTicket(FOLLOW_TICKET, current, TICKET_RADIUS, getUuid());
        if (flightTicket != null && !current.equals(flightTicket)) {
            world.getChunkManager().removeTicket(FOLLOW_TICKET, flightTicket, TICKET_RADIUS, getUuid());
        }
        flightTicket = current;
    }

    private void checkForTrap(ServerWorld world, ServerPlayerEntity player, double ownerDistance) {
        Vec3d position = getPos();
        boolean stalled = previousPosition != null && position.squaredDistanceTo(previousPosition) < 0.12;
        if (previousPosition != null && ownerDistance > previousOwnerDistance + 0.35) {
            lastOwnerDeparture = age;
        }
        previousPosition = position;
        previousOwnerDistance = ownerDistance;
        stalledSamples = stalled ? stalledSamples + 1 : 0;
        if (ownerDistance <= NEAR_OWNER || (escapeOrigin != null && position.squaredDistanceTo(escapeOrigin) >= 9.0)) {
            escapeOrigin = null;
        }
        if (ownerDistance <= NEAR_OWNER || !world.getGameRules().getBoolean(GameRules.DO_MOB_GRIEFING)) {
            return;
        }
        if (escapeOrigin == null && (stalledSamples < 2 || age - lastNearOwner > 200
                || age - lastOwnerDeparture > 50 || !isBoxedIn(world))) {
            return;
        }
        Vec3d awayFromPet = player.getPos().subtract(position);
        Vec3d exit = new Vec3d(awayFromPet.x, 0.0, awayFromPet.z).normalize();
        if (exit.lengthSquared() == 0.0) {
            exit = Vec3d.of(getHorizontalFacing().getVector());
        }
        if (world.isSpaceEmpty(this, getBoundingBox().stretch(exit.multiply(1.55)))) {
            escapeOrigin = null;
            return;
        }
        if (breakExitBlock(world, player, exit)) {
            if (escapeOrigin == null) {
                escapeOrigin = position;
            }
        } else {
            escapeOrigin = null;
        }
    }

    private boolean isBoxedIn(ServerWorld world) {
        if (world.isSpaceEmpty(this, getBoundingBox().offset(0.0, 1.1, 0.0))) {
            return false;
        }
        int blockedSides = 0;
        for (Direction side : Direction.Type.HORIZONTAL) {
            if (!world.isSpaceEmpty(this, getBoundingBox().offset(
                    side.getOffsetX() * 1.15, 0.0, side.getOffsetZ() * 1.15))) {
                blockedSides++;
            }
        }
        return blockedSides >= 3;
    }

    private boolean breakExitBlock(ServerWorld world, ServerPlayerEntity player, Vec3d exit) {
        Vec3d side = new Vec3d(-exit.z, 0.0, exit.x).multiply(getWidth() * 0.38);
        for (Vec3d offset : new Vec3d[]{Vec3d.ZERO, side, side.negate()}) {
            for (double height : ESCAPE_RAY_HEIGHTS) {
                Vec3d origin = getPos().add(offset).add(0.0, height, 0.0);
                var hit = world.raycast(new RaycastContext(origin, origin.add(exit.multiply(1.85)),
                        RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, this));
                if (hit.getType() != HitResult.Type.BLOCK) {
                    continue;
                }
                BlockPos pos = hit.getBlockPos();
                BlockState state = world.getBlockState(pos);
                if (!state.isIn(ESCAPE_BREAKABLE) || state.hasBlockEntity() || state.getHardness(world, pos) < 0.0f
                        || state.getBlock().asItem() == Items.AIR || !world.canPlayerModifyAt(player, pos)) {
                    continue;
                }
                if (world.breakBlock(pos, false, this)) {
                    releaseBlock(world, player, new ItemStack(state.getBlock()), exit);
                    return true;
                }
            }
        }
        return false;
    }

    boolean canThrowAt(ServerPlayerEntity player) {
        if (!(getWorld() instanceof ServerWorld world)) {
            return false;
        }
        ServerPlayerEntity playerOwner = findOwner(world);
        return playerOwner != null && canThrowAt(playerOwner, player);
    }

    private static boolean canThrowAt(ServerPlayerEntity playerOwner, ServerPlayerEntity player) {
        return player != playerOwner && player.isAlive() && !player.isSpectator() && !player.isCreative()
                && playerOwner.shouldDamagePlayer(player);
    }

    private void releaseBlock(ServerWorld world, ServerPlayerEntity playerOwner, ItemStack block, Vec3d exit) {
        ServerPlayerEntity target = null;
        double closest = THROW_RANGE * THROW_RANGE;
        for (ServerPlayerEntity player : world.getPlayers()) {
            double distance = squaredDistanceTo(player);
            if (distance <= closest && canThrowAt(playerOwner, player)) {
                target = player;
                closest = distance;
            }
        }
        Vec3d origin = new Vec3d(getX(), getBodyY(0.52), getZ());
        if (target != null) {
            MahoragaThrownBlock projectile = MahoragaRitual.THROWN_BLOCK.create(world);
            if (projectile != null) {
                double dx = target.getX() - origin.x;
                double dz = target.getZ() - origin.z;
                double dy = target.getBodyY(0.52) - origin.y + Math.hypot(dx, dz) * 0.15;
                projectile.setOwner(this);
                projectile.setItem(block);
                projectile.setPosition(origin);
                projectile.setVelocity(dx, dy, dz, 1.55f, 0.0f);
                if (world.spawnEntity(projectile)) {
                    return;
                }
            }
        }
        ItemEntity dropped = new ItemEntity(world, origin.x, origin.y, origin.z, block,
                exit.x * 0.20, 0.16, exit.z * 0.20);
        dropped.setToDefaultPickupDelay();
        world.spawnEntity(dropped);
    }

    boolean positionNear(ServerWorld world, ServerPlayerEntity player) {
        Direction side = player.getHorizontalFacing().getOpposite();
        for (int i = 0; i < 4; i++, side = side.rotateYClockwise()) {
            BlockPos base = player.getBlockPos().offset(side, 3);
            for (int dy = 0; dy <= 2; dy++) {
                BlockPos feet = base.add(0, dy == 2 ? -1 : dy, 0);
                BlockPos floor = feet.down();
                if (!world.isInBuildLimit(feet.up(3)) || !world.getWorldBorder().contains(feet)
                        || !world.getBlockState(floor).isSideSolidFullSquare(world, floor, Direction.UP)) {
                    continue;
                }
                Vec3d position = Vec3d.ofBottomCenter(feet);
                var box = getBoundingBox().offset(position.subtract(getPos()));
                if (world.isSpaceEmpty(this, box) && world.getOtherEntities(this, box,
                        entity -> entity.isAlive() && entity.isCollidable()).isEmpty()) {
                    refreshPositionAndAngles(position.x, position.y, position.z, player.getYaw(), 0.0f);
                    return true;
                }
            }
        }
        return false;
    }

    void showSummon() {
        if (getWorld() instanceof ServerWorld world) {
            world.spawnParticles(ParticleTypes.SOUL, getX(), getY() + 0.65, getZ(),
                    30, 0.50, 0.65, 0.50, 0.04);
            world.playSound(null, getX(), getY(), getZ(), SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME,
                    SoundCategory.NEUTRAL, 1.0f, 0.75f);
        }
    }

    void goToShadow() {
        if (!isRemoved() && getWorld() instanceof ServerWorld world) {
            world.spawnParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 0.65, getZ(),
                    26, 0.50, 0.65, 0.50, 0.04);
            discard();
        }
    }

    @Override
    public boolean canUsePortals() {
        return false;
    }

    @Override
    public boolean handleFallDamage(float fallDistance, float damageMultiplier, DamageSource source) {
        return false;
    }

    @Override
    public void remove(RemovalReason reason) {
        if (owner != null && getWorld() instanceof ServerWorld world) {
            if (flightTicket != null) {
                world.getChunkManager().removeTicket(FOLLOW_TICKET, flightTicket, TICKET_RADIUS, getUuid());
                flightTicket = null;
            }
            CompanionShadows.get(world).clearActive(owner, this);
        }
        super.remove(reason);
    }
}
