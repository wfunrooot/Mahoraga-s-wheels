package com.example.mahoragaswheels.boss;

import java.util.ArrayDeque;
import java.util.IdentityHashMap;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLevelEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.Vec3;

/** Clear the volume in bounded batches. Each sight line stops independently at protected terrain. */
final class SlashWave implements SlashBlockScan.Visitor {
    private static final Map<ServerLevel, ArrayDeque<SlashWave>> ACTIVE = new IdentityHashMap<>();
    private final ServerPlayer owner;
    private final MahoragaCompanion companion;
    private final SlashShape cut;
    private final ServerLevel world;
    private final SlashBlockScan partials;
    private final DamageSource damage;
    private final ArrayDeque<Lane> lanes = new ArrayDeque<>();

    private static final class Lane {
        final Vec3 start;
        final Vec3 direction;
        final double length;
        final LivingEntity victim;
        final BlockPos block;
        final BlockState expected;
        double depth;

        Lane(Vec3 start, Vec3 direction, double length, LivingEntity victim, BlockPos block, BlockState expected) {
            this.start = start;
            this.direction = direction;
            this.length = length;
            this.victim = victim;
            this.block = block;
            this.expected = expected;
        }
    }

    private SlashWave(ServerLevel world, ServerPlayer owner, MahoragaCompanion companion, SlashShape cut) {
        this.owner = owner;
        this.companion = companion;
        this.cut = cut;
        this.world = world;
        this.partials = canBreak(world) ? new SlashBlockScan(cut) : null;
        damage = new DamageSource(world.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(WorldSlash.DAMAGE_TYPE),
                companion, owner);
        for (LivingEntity entity : world.getEntitiesOfClass(LivingEntity.class, cut.bounds(), companion::canHitCommandThrow)) {
            Vec3 contact = cut.contact(entity.getBoundingBox());
            if (contact != null) traceContact(contact, entity, null, null);
        }
        if (partials != null) terrainRays(cut, (start, direction) -> lanes.add(new Lane(start, direction, SlashShape.DEPTH, null, null, null)));
    }

    private void traceContact(Vec3 contact, LivingEntity victim, BlockPos block, BlockState expected) {
        Vec3 delta = contact.subtract(cut.origin());
        Vec3 start = cut.origin().add(cut.normal().scale(delta.dot(cut.normal())));
        Vec3 ray = contact.subtract(start);
        lanes.add(new Lane(start, ray.normalize(), ray.length(), victim, block, expected));
    }

    @Override
    public boolean loadedSection(int x, int y, int z) {
        if (world.isOutsideBuildHeight(y) || !world.getChunkSource().hasChunk(x >> 4, z >> 4)) return false;
        var chunk = world.getChunkSource().getChunk(x >> 4, z >> 4, ChunkStatus.FULL, false);
        return chunk != null && !chunk.getSection(world.getSectionIndex(y)).hasOnlyAir();
    }

    @Override
    public void visit(BlockPos pos) {
        if (!world.getWorldBorder().isWithinBounds(pos) || !world.getChunkSource().hasChunk(pos.getX() >> 4, pos.getZ() >> 4)) return;
        BlockState state = world.getBlockState(pos);
        var shape = SlashBlockScan.partialShape(world, pos, state);
        if (shape == null) return;
        Vec3 contact = SlashBlockScan.contact(cut, shape, pos);
        if (contact != null) traceContact(contact, null, pos, state);
    }

    private boolean scanning() { return partials != null && !partials.finished(); }

    static void terrainRays(SlashShape cut, java.util.function.BiConsumer<Vec3, Vec3> visit) {
        int intervals = Math.max(1, (int)Math.ceil(SlashShape.DEPTH * cut.angle() / 0.65));
        for (int i = 0; i <= intervals; i++) {
            Vec3 direction = cut.direction(i / (double)intervals);
            for (int j = -2; j <= 2; j++) visit.accept(cut.origin().add(cut.normal().scale(j * 0.67)), direction);
        }
    }

    static void register() {
        ServerLevelEvents.UNLOAD.register((server, world) -> ACTIVE.remove(world));
        ServerTickEvents.END_LEVEL_TICK.register(world -> {
            var queue = ACTIVE.get(world);
            if (queue == null) return;
            int[] broken = {0};
            for (int steps = 0; steps < 192 && broken[0] < 128 && !queue.isEmpty(); steps++) {
                SlashWave wave = queue.removeFirst();
                if (wave.owner.level() != world || wave.owner.isRemoved()) continue;
                for (int i = 0; i < 16 && wave.scanning(); i++) wave.partials.step(wave);
                if (!wave.lanes.isEmpty()) wave.advance(world, broken);
                if (!wave.lanes.isEmpty() || wave.scanning()) queue.addLast(wave);
            }
            if (queue.isEmpty()) ACTIVE.remove(world);
        });
    }

    static void cast(ServerLevel world, ServerPlayer owner, MahoragaCompanion companion, SlashShape cut) {
        SlashWave wave = new SlashWave(world, owner, companion, cut);
        if (!wave.lanes.isEmpty() || wave.scanning()) ACTIVE.computeIfAbsent(world, w -> new ArrayDeque<>()).add(wave);
        companion.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT);
        companion.playSound(SoundEvents.WARDEN_SONIC_BOOM, 1.2f, 0.75f);
        companion.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.6f, 0.7f);
        for (double d = 0; d <= SlashShape.DEPTH; d += 8) {
            for (int j = 0; j <= 4; j++) {
                Vec3 p = cut.point(j / 4.0, 0, d);
                world.sendParticles(ParticleTypes.END_ROD, p.x, p.y, p.z, 1, 0, 0, 0, 0);
            }
        }
    }

    private boolean canBreak(ServerLevel world) {
        return owner.mayBuild() && world.getGameRules().get(GameRules.MOB_GRIEFING);
    }

    private void advance(ServerLevel world, int[] broken) {
        Lane lane = lanes.removeFirst();
        if (lane.block != null && (!world.getChunkSource().hasChunk(lane.block.getX() >> 4, lane.block.getZ() >> 4)
                || world.getBlockState(lane.block) != lane.expected)) return;
        double next = Math.min(lane.length, lane.depth + 12);
        Vec3 a = lane.start.add(lane.direction.scale(lane.depth));
        Vec3 b = lane.start.add(lane.direction.scale(next));
        boolean breakBlocks = canBreak(world);
        boolean blocked = BlockGetter.traverseBlocks(a, b, world, (w, pos) -> {
            if (!w.isInWorldBounds(pos) || !w.getWorldBorder().isWithinBounds(pos)
                    || !w.getChunkSource().hasChunk(pos.getX() >> 4, pos.getZ() >> 4)) return Boolean.TRUE;
            BlockState state = w.getBlockState(pos);
            if (state.isAir() || pos.equals(lane.block)) return null;
            var collision = state.getCollisionShape(w, pos);
            if (collision.isEmpty() || collision.clip(a, b, pos) == null) return null;
            if (!breakBlocks || !MahoragaTerrain.breakSlashBlock(w, owner, pos, state)) return Boolean.TRUE;
            broken[0]++;
            return null;
        }, w -> Boolean.FALSE);
        if (blocked) return;
        lane.depth = next;
        if (next < lane.length) {
            if (lane.victim != null || lane.block != null) lanes.addFirst(lane);
            else lanes.addLast(lane);
        } else if (lane.block != null && breakBlocks && world.getBlockState(lane.block) == lane.expected) {
            if (MahoragaTerrain.breakSlashBlock(world, owner, lane.block, lane.expected)) broken[0]++;
        } else if (lane.victim != null && lane.victim.level() == world && companion.canHitCommandThrow(lane.victim)
                && cut.contact(lane.victim.getBoundingBox()) != null) {
            lane.victim.hurtOrSimulate(damage, WorldSlash.DAMAGE);
        }
    }
}
