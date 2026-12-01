package com.example.mahoragaswheels.boss;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.damage.DamageTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.PersistentState;

/** Keeps one battle per altar even when its boss is in an unloaded chunk. */
final class RitualBattles extends PersistentState {
    private static final String SAVE_ID = "mahoragas_wheels_ritual_battles";
    private static final ChunkTicketType<UUID> PURSUIT_TICKET =
            ChunkTicketType.create("mahoragas_wheels_pursuit", Comparator.<UUID>naturalOrder(), 40);
    private static final int TICKET_RADIUS = 2;
    private static final double RETURN_RADIUS = 96.0;
    private final Map<BlockPos, Battle> battles = new HashMap<>();
    private final Map<UUID, AirStrike> airStrikes = new HashMap<>();

    private record Battle(UUID boss, ChunkPos chunk, Set<UUID> remaining, Set<UUID> fallen, long returnUntil) {}
    private record AirStrike(UUID boss, long expires) {}

    static RitualBattles get(ServerWorld world) {
        return world.getPersistentStateManager().getOrCreate(RitualBattles::read, RitualBattles::new, SAVE_ID);
    }

    boolean isOccupied(BlockPos altar) {
        return battles.containsKey(altar);
    }

    void start(BlockPos altar, UUID boss, ChunkPos chunk, Set<UUID> participants) {
        battles.put(altar, new Battle(boss, chunk, Set.copyOf(participants), Set.of(), 0L));
        markDirty();
    }

    void track(ServerWorld world, BlockPos altar, UUID boss, ChunkPos chunk, Set<UUID> remaining,
               Set<UUID> fallen, long returnUntil, boolean pursuing) {
        Battle old = battles.get(altar);
        if (old == null || !old.boss().equals(boss)) {
            return;
        }
        if (!chunk.equals(old.chunk())) {
            if (pursuing) {
                world.getChunkManager().addTicket(PURSUIT_TICKET, chunk, TICKET_RADIUS, boss);
            }
            world.getChunkManager().removeTicket(PURSUIT_TICKET, old.chunk(), TICKET_RADIUS, boss);
        }
        if (!chunk.equals(old.chunk()) || !old.remaining().equals(remaining) || !old.fallen().equals(fallen)
                || old.returnUntil() != returnUntil) {
            battles.put(altar, new Battle(boss, chunk, Set.copyOf(remaining), Set.copyOf(fallen), returnUntil));
            markDirty();
        }
    }

    static boolean insideReturnRadius(BlockPos altar, Vec3d position) {
        return position.squaredDistanceTo(Vec3d.ofCenter(altar)) <= RETURN_RADIUS * RETURN_RADIUS;
    }

    void end(ServerWorld world, BlockPos altar, UUID boss) {
        Battle battle = battles.get(altar);
        if (battle != null && battle.boss().equals(boss)) {
            battles.remove(altar);
            world.getChunkManager().removeTicket(PURSUIT_TICKET, battle.chunk(), TICKET_RADIUS, boss);
            markDirty();
        }
    }

    void tick(ServerWorld world) {
        long now = world.getTime();
        if (now % 10 == 0) {
            for (var entry : battles.entrySet()) {
                Battle battle = entry.getValue();
                // Allow a dormant boss to finish the return window even if nobody is online.
                boolean waitingForReturn = battle.returnUntil() > 0 && now <= battle.returnUntil() + 100;
                boolean online = waitingForReturn || !battle.remaining().isEmpty()
                        && world.getPlayers().stream().anyMatch(player -> player.isAlive()
                        && !player.isCreative() && !player.isSpectator()
                        && (battle.remaining().contains(player.getUuid()) || battle.fallen().contains(player.getUuid())
                            && insideReturnRadius(entry.getKey(), player.getPos())));
                if (online) {
                    world.getChunkManager().addTicket(PURSUIT_TICKET, battle.chunk(), TICKET_RADIUS, battle.boss());
                }
            }
        }
        airStrikes.entrySet().removeIf(entry -> {
            if (now >= entry.getValue().expires()
                    || !(world.getPlayerByUuid(entry.getKey()) instanceof ServerPlayerEntity player)
                    || !player.isAlive() || player.isOnGround() || player.isTouchingWater()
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

    static Set<UUID> readRoster(NbtCompound nbt, String key) {
        Set<UUID> players = new HashSet<>();
        NbtList roster = nbt.getList(key, NbtElement.COMPOUND_TYPE);
        for (int i = 0; i < roster.size(); i++) {
            NbtCompound player = roster.getCompound(i);
            if (player.containsUuid("Player")) {
                players.add(player.getUuid("Player"));
            }
        }
        return players;
    }

    static NbtList writeRoster(Set<UUID> players) {
        NbtList roster = new NbtList();
        for (UUID uuid : players) {
            NbtCompound player = new NbtCompound();
            player.putUuid("Player", uuid);
            roster.add(player);
        }
        return roster;
    }

    void pinFlight(ServerWorld world, ServerPlayerEntity player, UUID boss) {
        airStrikes.put(player.getUuid(), new AirStrike(boss, world.getTime() + 20 * 8));
        player.stopFallFlying();
        driveDown(player);
    }

    private static void driveDown(ServerPlayerEntity player) {
        Vec3d speed = player.getVelocity();
        player.setVelocity(speed.x * 0.3, Math.min(-2.2, speed.y), speed.z * 0.3);
        player.velocityModified = true;
    }

    void onPlayerDeath(ServerWorld world, ServerPlayerEntity player, DamageSource source) {
        AirStrike strike = airStrikes.remove(player.getUuid());
        if (source.getAttacker() instanceof MahoragaBossEntity boss) {
            boss.defeatParticipant(player);
        } else if (strike != null && strike.expires() > world.getTime()
                && (source.isOf(DamageTypes.FALL) || source.isOf(DamageTypes.FLY_INTO_WALL))
                && world.getEntity(strike.boss()) instanceof MahoragaBossEntity boss) {
            boss.defeatParticipant(player);
        }
    }

    private static RitualBattles read(NbtCompound nbt) {
        RitualBattles state = new RitualBattles();
        NbtList entries = nbt.getList("Battles", NbtElement.COMPOUND_TYPE);
        for (int i = 0; i < entries.size(); i++) {
            NbtCompound entry = entries.getCompound(i);
            if (entry.containsUuid("Boss")) {
                BlockPos altar = BlockPos.fromLong(entry.getLong("Altar"));
                ChunkPos chunk = entry.contains("Chunk", NbtElement.LONG_TYPE)
                        ? new ChunkPos(entry.getLong("Chunk")) : new ChunkPos(altar);
                state.battles.put(altar, new Battle(entry.getUuid("Boss"), chunk,
                        Set.copyOf(readRoster(entry, "Remaining")), Set.copyOf(readRoster(entry, "Fallen")),
                        entry.getLong("ReturnUntil")));
            }
        }
        return state;
    }

    @Override
    public NbtCompound writeNbt(NbtCompound nbt) {
        NbtList entries = new NbtList();
        battles.forEach((altar, battle) -> {
            NbtCompound entry = new NbtCompound();
            entry.putLong("Altar", altar.asLong());
            entry.putUuid("Boss", battle.boss());
            entry.putLong("Chunk", battle.chunk().toLong());
            entry.put("Remaining", writeRoster(battle.remaining()));
            entry.put("Fallen", writeRoster(battle.fallen()));
            entry.putLong("ReturnUntil", battle.returnUntil());
            entries.add(entry);
        });
        nbt.put("Battles", entries);
        return nbt;
    }
}
