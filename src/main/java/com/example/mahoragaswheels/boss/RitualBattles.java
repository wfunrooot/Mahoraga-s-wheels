package com.example.mahoragaswheels.boss;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.PersistentState;

/** Keeps one battle per altar even when its boss is in an unloaded chunk. */
final class RitualBattles extends PersistentState {
    private static final String SAVE_ID = "mahoragas_wheels_ritual_battles";
    private final Map<BlockPos, UUID> battles = new HashMap<>();

    static RitualBattles get(ServerWorld world) {
        return world.getPersistentStateManager().getOrCreate(RitualBattles::read, RitualBattles::new, SAVE_ID);
    }

    boolean isOccupied(BlockPos altar) {
        return battles.containsKey(altar);
    }

    void start(BlockPos altar, UUID boss) {
        battles.put(altar, boss);
        markDirty();
    }

    void end(BlockPos altar, UUID boss) {
        if (battles.remove(altar, boss)) {
            markDirty();
        }
    }

    private static RitualBattles read(NbtCompound nbt) {
        RitualBattles state = new RitualBattles();
        NbtList entries = nbt.getList("Battles", NbtElement.COMPOUND_TYPE);
        for (int i = 0; i < entries.size(); i++) {
            NbtCompound entry = entries.getCompound(i);
            if (entry.containsUuid("Boss")) {
                state.battles.put(BlockPos.fromLong(entry.getLong("Altar")), entry.getUuid("Boss"));
            }
        }
        return state;
    }

    @Override
    public NbtCompound writeNbt(NbtCompound nbt) {
        NbtList entries = new NbtList();
        battles.forEach((altar, boss) -> {
            NbtCompound entry = new NbtCompound();
            entry.putLong("Altar", altar.asLong());
            entry.putUuid("Boss", boss);
            entries.add(entry);
        });
        nbt.put("Battles", entries);
        return nbt;
    }
}
