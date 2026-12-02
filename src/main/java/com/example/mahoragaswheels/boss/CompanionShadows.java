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
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.PersistentState;

public final class CompanionShadows extends PersistentState {
    public static final Identifier TOGGLE = new Identifier(MahoragasWheels.MOD_ID, "companion_toggle");
    private static final String SAVE_ID = "mahoragas_wheels_companions";
    private static final int REQUIRED_STAGE = 3;
    private final Set<UUID> victors = new HashSet<>();
    private final Map<UUID, MahoragaCompanion> active = new HashMap<>();
    private final Map<UUID, CompanionAdaptation> profiles = new HashMap<>();
    private final Map<UUID, Long> nextToggle = new HashMap<>();

    static CompanionShadows get(ServerWorld world) {
        return world.getServer().getOverworld().getPersistentStateManager()
                .getOrCreate(CompanionShadows::read, CompanionShadows::new, SAVE_ID);
    }

    static void register() {
        CompanionBlockThrow.register();
        WorldSlash.register();
        ServerPlayNetworking.registerGlobalReceiver(TOGGLE, (server, player, handler, buffer, sender) ->
                server.execute(() -> get(player.getServerWorld()).toggle(player)));
        ServerPlayNetworking.registerGlobalReceiver(CompanionAdaptation.REQUEST, (server, player, handler, buffer, sender) ->
                server.execute(() -> {
                    if (WheelManager.findWheel(player) != null) {
                        get(player.getServerWorld()).sendProfile(player, false);
                    }
                }));
        ServerPlayNetworking.registerGlobalReceiver(CompanionAdaptation.STAGE, (server, player, handler, buffer, sender) -> {
            int branch = buffer.readUnsignedByte();
            int stage = buffer.readUnsignedByte();
            server.execute(() -> get(player.getServerWorld()).changeStage(player, branch, stage));
        });
        ServerPlayNetworking.registerGlobalReceiver(CompanionAdaptation.HEIGHT, (server, player, handler, buffer, sender) -> {
            int height = buffer.readUnsignedByte();
            server.execute(() -> get(player.getServerWorld()).changeHeight(player, height));
        });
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

    void useWorldSlash(ServerPlayerEntity player, Vec3d look) {
        if (!player.isAlive() || player.isSpectator()) {
            return;
        }
        var wheel = WheelManager.findWheel(player);
        if (wheel == null || !WorldSlash.hasCompletedWheel(key -> WheelData.getStage(wheel, key))) {
            player.sendMessage(WorldSlash.message("need_wheel"), true);
            return;
        }
        UUID owner = player.getUuid();
        MahoragaCompanion companion = active.get(owner);
        if (companion == null || !companion.isAlive() || companion.getWorld() != player.getWorld()
                || companion.squaredDistanceTo(player) > WorldSlash.COMPANION_DISTANCE * WorldSlash.COMPANION_DISTANCE) {
            player.sendMessage(WorldSlash.message("need_companion"), true);
            return;
        }
        var profile = profile(owner);
        if (!profile.hasCompletedAdaptation()) {
            player.sendMessage(WorldSlash.message("need_adaptation"), true);
            return;
        }
        ServerWorld world = player.getServerWorld();
        long now = world.getServer().getOverworld().getTime();
        long remaining = profile.nextWorldSlash() - now;
        if (remaining > 0) {
            player.sendMessage(WorldSlash.message("cooldown", (remaining + 19L) / 20L), true);
            return;
        }
        profile.startWorldSlashCooldown(now);
        markDirty();
        WorldSlash.cast(world, player, companion, look);
        player.sendMessage(WorldSlash.message("used"), true);
    }

    void useBlockThrow(ServerPlayerEntity player, CompanionBlockThrow.Action action, int id, BlockPos pos, Vec3d look) {
        MahoragaCompanion companion = active.get(player.getUuid());
        if (companion == null || !companion.isAlive() || companion.getWorld() != player.getWorld()
                || !player.isAlive() || player.isSpectator() || !player.canModifyBlocks()
                || WheelManager.findWheel(player) == null) {
            if (companion != null) {
                companion.blockThrow().cancelIfActive(player);
            }
            if (action == CompanionBlockThrow.Action.BEGIN) {
                CompanionBlockThrow.tell(player, "need_companion");
            }
            CompanionBlockThrow.sync(player, id, true, Set.of());
            return;
        }
        companion.blockThrow().handle(companion, player, action, id, pos, look);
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

    CompanionAdaptation profile(UUID uuid) {
        return profiles.computeIfAbsent(uuid, ignored -> new CompanionAdaptation());
    }

    void adaptationChanged(ServerPlayerEntity player) {
        markDirty();
        if (player != null && WheelManager.findWheel(player) != null) {
            sendProfile(player, false);
        }
    }

    private boolean mayEditProfile(ServerPlayerEntity player) {
        return player.isAlive() && !player.isSpectator() && victors.contains(player.getUuid())
                && WheelManager.findWheel(player) != null;
    }

    private void changeStage(ServerPlayerEntity player, int branch, int stage) {
        if (mayEditProfile(player) && CompanionAdaptation.hasBranch(branch)) {
            profile(player.getUuid()).setActive(branch, stage);
            adaptationChanged(player);
        }
    }

    private void changeHeight(ServerPlayerEntity player, int height) {
        if (!mayEditProfile(player) || !CompanionAdaptation.validHeight(height)) {
            return;
        }
        UUID uuid = player.getUuid();
        MahoragaCompanion companion = active.get(uuid);
        if (companion != null && !companion.isRemoved() && !companion.trySetHeight(height)) {
            sendProfile(player, true);
            return;
        }
        profile(uuid).setHeight(height);
        adaptationChanged(player);
    }

    private void sendProfile(ServerPlayerEntity player, boolean blocked) {
        if (!ServerPlayNetworking.canSend(player, CompanionAdaptation.SYNC)) {
            return;
        }
        boolean unlocked = victors.contains(player.getUuid());
        var buf = PacketByteBufs.create();
        buf.writeBoolean(unlocked).writeBoolean(blocked);
        if (unlocked) {
            profile(player.getUuid()).writeView(buf, MahoragasWheels.CONFIG);
        }
        ServerPlayNetworking.send(player, CompanionAdaptation.SYNC, buf);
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
        if (companion == null) {
            tell(player, "blocked");
            return;
        }
        companion.bind(owner, profile(owner));
        if (!companion.positionNear(world, player)) {
            tell(player, "blocked");
            return;
        }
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
        var profiles = nbt.getList("Profiles", NbtElement.COMPOUND_TYPE);
        for (int i = 0; i < profiles.size(); i++) {
            var entry = profiles.getCompound(i);
            if (entry.containsUuid("Owner")) {
                state.profiles.put(entry.getUuid("Owner"), CompanionAdaptation.read(entry.getCompound("Data")));
            }
        }
        return state;
    }

    @Override
    public NbtCompound writeNbt(NbtCompound nbt) {
        nbt.put("Victors", RitualBattles.writeRoster(victors));
        var savedProfiles = new NbtList();
        profiles.forEach((uuid, profile) -> {
            var entry = new NbtCompound();
            entry.putUuid("Owner", uuid);
            entry.put("Data", profile.write());
            savedProfiles.add(entry);
        });
        nbt.put("Profiles", savedProfiles);
        return nbt;
    }
}
