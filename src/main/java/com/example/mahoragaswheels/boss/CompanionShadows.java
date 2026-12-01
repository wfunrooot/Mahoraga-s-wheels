package com.example.mahoragaswheels.boss;

import com.example.mahoragaswheels.DamageCategory;
import com.example.mahoragaswheels.MahoragasWheels;
import com.example.mahoragaswheels.WheelData;
import com.example.mahoragaswheels.WheelManager;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.ToIntFunction;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.world.PersistentState;

public final class CompanionShadows extends PersistentState {
    public static final Identifier TOGGLE = new Identifier(MahoragasWheels.MOD_ID, "companion_toggle");
    private static final String SAVE_ID = "mahoragas_wheels_companions";
    private static final int REQUIRED_STAGE = 3;
    private final Set<UUID> victors = new HashSet<>();
    private final Map<UUID, MahoragaCompanion> active = new HashMap<>();
    private final Map<UUID, Long> nextToggle = new HashMap<>();

    static CompanionShadows get(ServerWorld world) {
        return world.getServer().getOverworld().getPersistentStateManager()
                .getOrCreate(CompanionShadows::read, CompanionShadows::new, SAVE_ID);
    }

    static void register() {
        ServerPlayNetworking.registerGlobalReceiver(TOGGLE, (server, player, handler, buffer, sender) ->
                server.execute(() -> get(player.getServerWorld()).toggle(player)));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            CompanionShadows state = get(handler.player.getServerWorld());
            UUID uuid = handler.player.getUuid();
            MahoragaCompanion companion = state.active.remove(uuid);
            if (companion != null) {
                companion.goToShadow();
            }
            state.forgetAttacker(uuid);
            state.nextToggle.remove(uuid);
        });
    }

    void recordVictory(Set<UUID> participants) {
        if (victors.addAll(participants)) {
            markDirty();
        }
    }

    public static void recordOwnerDamage(ServerPlayerEntity owner, ServerPlayerEntity attacker, float lost) {
        if (owner == attacker || lost <= 0.0f) {
            return;
        }
        MahoragaCompanion companion = get(owner.getServerWorld()).active.get(owner.getUuid());
        if (companion != null) {
            companion.recordPlayerThreat(owner, attacker, lost);
        }
    }

    void forgetAttacker(UUID uuid) {
        active.values().forEach(companion -> companion.forgetPlayer(uuid));
    }

    static boolean hasRequiredStages(ToIntFunction<String> stageOf) {
        return DamageCategory.fixedCategories().stream()
                .allMatch(category -> stageOf.applyAsInt(category.id) >= REQUIRED_STAGE);
    }

    private void toggle(ServerPlayerEntity player) {
        if (!player.isAlive() || player.isSpectator()) {
            return;
        }
        ServerWorld world = player.getServerWorld();
        UUID owner = player.getUuid();
        long now = world.getServer().getOverworld().getTime();
        if (now < nextToggle.getOrDefault(owner, 0L)) {
            return;
        }
        nextToggle.put(owner, now + 12);
        MahoragaCompanion current = active.get(owner);
        if (current != null && !current.isRemoved()) {
            current.goToShadow();
            tell(player, "hidden");
            return;
        }
        if (!victors.contains(owner)) {
            tell(player, "need_victory");
            return;
        }
        var wheel = WheelManager.findWheel(player);
        if (wheel == null || !hasRequiredStages(key -> WheelData.getStage(wheel, key))) {
            tell(player, "need_wheel");
            return;
        }
        MahoragaCompanion companion = MahoragaRitual.COMPANION.create(world);
        if (companion == null || !companion.positionNear(world, player)) {
            tell(player, "blocked");
            return;
        }
        companion.bind(owner);
        if (!world.spawnEntity(companion)) {
            tell(player, "blocked");
            return;
        }
        active.put(owner, companion);
        companion.showSummon();
        tell(player, "summoned");
    }

    void clearActive(UUID owner, MahoragaCompanion companion) {
        active.remove(owner, companion);
    }

    private static void tell(ServerPlayerEntity player, String key) {
        player.sendMessage(Text.translatable("companion.mahoragas_wheels." + key), true);
    }

    private static CompanionShadows read(NbtCompound nbt) {
        CompanionShadows state = new CompanionShadows();
        state.victors.addAll(RitualBattles.readRoster(nbt, "Victors"));
        return state;
    }

    @Override
    public NbtCompound writeNbt(NbtCompound nbt) {
        nbt.put("Victors", RitualBattles.writeRoster(victors));
        return nbt;
    }
}
