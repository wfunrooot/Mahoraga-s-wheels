package com.example.mahoragaswheels.boss;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;

/** Keeps one battle per altar even when its boss is in an unloaded chunk. */
final class RitualBattles extends SavedData {
    private static final String SAVE_ID = "mahoragas_wheels_ritual_battles";
    private static final net.minecraft.world.level.saveddata.SavedDataType<RitualBattles> TYPE =
            new net.minecraft.world.level.saveddata.SavedDataType<>(net.minecraft.resources.Identifier.withDefaultNamespace(SAVE_ID),
                    RitualBattles::new, CompoundTag.CODEC.xmap(RitualBattles::read, state -> state.save(new CompoundTag())), null);
    private static final int TICKET_RADIUS = 2;
    private static final double RETURN_RADIUS = 96.0;
    private final Map<BlockPos, Battle> battles = new HashMap<>();
    private final Map<UUID, AirStrike> airStrikes = new HashMap<>();

    static final long COOLDOWN = 10 * 60 * 20;
    private final Map<BlockPos, Long> cooldowns = new HashMap<>();

    long remaining(BlockPos altar, long now) {
        return Math.max(0L, cooldowns.getOrDefault(altar, 0L) - now);
    }

    void recordSummon(BlockPos altar, long now) {
        cooldowns.put(altar.immutable(), now + COOLDOWN);
        setDirty();
    }

    private record Battle(UUID boss, ChunkPos chunk, Set<UUID> remaining, Set<UUID> fallen, long returnUntil) {}
    private record AirStrike(UUID boss, long expires) {}

    static RitualBattles get(ServerLevel world) {
        return world.getDataStorage().computeIfAbsent(TYPE);
    }

    boolean isOccupied(BlockPos altar) {
        return battles.containsKey(altar);
    }

    void start(BlockPos altar, UUID boss, ChunkPos chunk, Set<UUID> participants) {
        battles.put(altar, new Battle(boss, chunk, Set.copyOf(participants), Set.of(), 0L));
        setDirty();
    }

    void track(ServerLevel world, BlockPos altar, UUID boss, ChunkPos chunk, Set<UUID> remaining,
               Set<UUID> fallen, long returnUntil, boolean pursuing) {
        Battle old = battles.get(altar);
        if (old == null || !old.boss().equals(boss)) {
            return;
        }
        if (!chunk.equals(old.chunk())) {
            if (pursuing) {
                world.getChunkSource().addTicketWithRadius(MahoragaRitual.PURSUIT_TICKET, chunk, TICKET_RADIUS);
            }
        }
        if (!chunk.equals(old.chunk()) || !old.remaining().equals(remaining) || !old.fallen().equals(fallen)
                || old.returnUntil() != returnUntil) {
            battles.put(altar, new Battle(boss, chunk, Set.copyOf(remaining), Set.copyOf(fallen), returnUntil));
            setDirty();
        }
    }

    static boolean insideReturnRadius(BlockPos altar, Vec3 position) {
        return position.distanceToSqr(Vec3.atCenterOf(altar)) <= RETURN_RADIUS * RETURN_RADIUS;
    }

    void end(ServerLevel world, BlockPos altar, UUID boss) {
        Battle battle = battles.get(altar);
        if (battle != null && battle.boss().equals(boss)) {
            battles.remove(altar);
            setDirty();
        }
    }

    void tick(ServerLevel world) {
        long now = world.getGameTime();
        if (now % 200 == 0 && cooldowns.values().removeIf(end -> end <= now)) setDirty();
        if (now % 10 == 0) {
            for (var entry : battles.entrySet()) {
                Battle battle = entry.getValue();
                // Allow a dormant boss to finish the return window even if nobody is online.
                boolean waitingForReturn = battle.returnUntil() > 0 && now <= battle.returnUntil() + 100;
                boolean online = waitingForReturn || !battle.remaining().isEmpty()
                        && world.players().stream().anyMatch(player -> player.isAlive()
                        && !player.isCreative() && !player.isSpectator()
                        && (battle.remaining().contains(player.getUUID()) || battle.fallen().contains(player.getUUID())
                            && insideReturnRadius(entry.getKey(), player.position())));
                if (online) {
                    world.getChunkSource().addTicketWithRadius(MahoragaRitual.PURSUIT_TICKET, battle.chunk(), TICKET_RADIUS);
                }
            }
        }
        airStrikes.entrySet().removeIf(entry -> {
            if (now >= entry.getValue().expires()
                    || !(world.getPlayerByUUID(entry.getKey()) instanceof ServerPlayer player)
                    || !player.isAlive() || player.onGround() || player.isInWater()
                    || player.isCreative() || player.isSpectator()) {
                return true;
            }
            boolean gliding = player.isFallFlying();
            if (gliding) {
                player.stopFallFlying();
                driveDown(player);
            }
            return false;
        });
    }

    static Set<UUID> readRoster(CompoundTag nbt, String key) {
        Set<UUID> players = new HashSet<>();
        ListTag roster = nbt.getListOrEmpty(key);
        for (int i = 0; i < roster.size(); i++) {
            CompoundTag player = roster.getCompoundOrEmpty(i);
            if (player.read("Player", net.minecraft.core.UUIDUtil.CODEC).isPresent()) {
                players.add(player.read("Player", net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
            }
        }
        return players;
    }

    static ListTag writeRoster(Set<UUID> players) {
        ListTag roster = new ListTag();
        for (UUID uuid : players) {
            CompoundTag player = new CompoundTag();
            player.store("Player", net.minecraft.core.UUIDUtil.CODEC, uuid);
            roster.add(player);
        }
        return roster;
    }

    void pinFlight(ServerLevel world, ServerPlayer player, UUID boss) {
        airStrikes.put(player.getUUID(), new AirStrike(boss, world.getGameTime() + 20 * 8));
        player.stopFallFlying();
        driveDown(player);
    }

    private static void driveDown(ServerPlayer player) {
        Vec3 speed = player.getDeltaMovement();
        player.setDeltaMovement(speed.x * 0.3, Math.min(-2.2, speed.y), speed.z * 0.3);
        player.needsSync = true;
    }

    void onPlayerDeath(ServerLevel world, ServerPlayer player, DamageSource source) {
        AirStrike strike = airStrikes.remove(player.getUUID());
        if (source.getEntity() instanceof MahoragaBossEntity boss) {
            boss.defeatParticipant(player);
        } else if (strike != null && strike.expires() > world.getGameTime()
                && (source.is(DamageTypes.FALL) || source.is(DamageTypes.FLY_INTO_WALL))
                && world.getEntity(strike.boss()) instanceof MahoragaBossEntity boss) {
            boss.defeatParticipant(player);
        }
    }

    private static RitualBattles read(CompoundTag nbt) {
        RitualBattles state = new RitualBattles();
        ListTag entries = nbt.getListOrEmpty("Battles");
        for (int i = 0; i < entries.size(); i++) {
            CompoundTag entry = entries.getCompoundOrEmpty(i);
            if (entry.read("Boss", net.minecraft.core.UUIDUtil.CODEC).isPresent()) {
                BlockPos altar = BlockPos.of(entry.getLongOr("Altar", 0L));
                ChunkPos chunk = entry.contains("Chunk")
                        ? ChunkPos.unpack(entry.getLongOr("Chunk", 0L)) : ChunkPos.containing(altar);
                state.battles.put(altar, new Battle(entry.read("Boss", net.minecraft.core.UUIDUtil.CODEC).orElseThrow(), chunk,
                        Set.copyOf(readRoster(entry, "Remaining")), Set.copyOf(readRoster(entry, "Fallen")),
                        entry.getLongOr("ReturnUntil", 0L)));
            }
        }
        ListTag timers = nbt.getListOrEmpty("Cooldowns");
        for (int i = 0; i < timers.size(); i++) {
            CompoundTag timer = timers.getCompoundOrEmpty(i);
            state.cooldowns.put(BlockPos.of(timer.getLongOr("Altar", 0L)), timer.getLongOr("Until", 0L));
        }
        return state;
    }

    public CompoundTag save(CompoundTag nbt) {
        ListTag entries = new ListTag();
        battles.forEach((altar, battle) -> {
            CompoundTag entry = new CompoundTag();
            entry.putLong("Altar", altar.asLong());
            entry.store("Boss", net.minecraft.core.UUIDUtil.CODEC, battle.boss());
            entry.putLong("Chunk", battle.chunk().pack());
            entry.put("Remaining", writeRoster(battle.remaining()));
            entry.put("Fallen", writeRoster(battle.fallen()));
            entry.putLong("ReturnUntil", battle.returnUntil());
            entries.add(entry);
        });
        nbt.put("Battles", entries);
        ListTag timers = new ListTag();
        cooldowns.forEach((altar, until) -> {
            CompoundTag timer = new CompoundTag();
            timer.putLong("Altar", altar.asLong());
            timer.putLong("Until", until);
            timers.add(timer);
        });
        nbt.put("Cooldowns", timers);
        return nbt;
    }
}
