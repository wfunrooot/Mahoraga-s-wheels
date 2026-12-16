package com.example.mahoragaswheels.boss;

import com.example.mahoragaswheels.WheelPacket;
import com.example.mahoragaswheels.DamageCategory;
import com.example.mahoragaswheels.MahoragasWheels;
import com.example.mahoragaswheels.WheelData;
import com.example.mahoragaswheels.WheelManager;
import com.example.mahoragaswheels.boss.WorldSlash.Selection;
import com.mojang.brigadier.CommandDispatcher;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.ToIntFunction;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;

public final class CompanionShadows extends SavedData {
    public static final net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type<WheelPacket> TOGGLE = WheelPacket.channel("companion_toggle", false);
    private static final String SAVE_ID = "mahoragas_wheels_companions";
    private static final net.minecraft.world.level.saveddata.SavedDataType<CompanionShadows> TYPE =
            new net.minecraft.world.level.saveddata.SavedDataType<>(net.minecraft.resources.Identifier.withDefaultNamespace(SAVE_ID),
                    CompanionShadows::new, CompoundTag.CODEC.xmap(CompanionShadows::read, state -> state.save(new CompoundTag())), null);
    private static final int REQUIRED_STAGE = 3;
    private final Set<UUID> victors = new HashSet<>();
    private final Map<UUID, MahoragaCompanion> active = new HashMap<>();
    private final Map<UUID, CompanionAdaptation> profiles = new HashMap<>();
    private final Map<UUID, Long> nextToggle = new HashMap<>();

    static CompanionShadows get(ServerLevel world) {
        return world.getServer().overworld().getDataStorage()
                .computeIfAbsent(TYPE);
    }

    public static void dismissForItadori(ServerPlayer player) {
        var pet = get(player.level()).active.remove(player.getUUID());
        if (pet != null && !pet.isRemoved()) pet.hide();
    }

    static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) -> registerTestCommands(dispatcher));
        CompanionBlockThrow.register();
        WorldSlash.register();
        ServerPlayNetworking.registerGlobalReceiver(TOGGLE, (payload, context) -> {
            var player = context.player();
            get(player.level()).toggle(player);
        });
        ServerPlayNetworking.registerGlobalReceiver(CompanionAdaptation.REQUEST, (payload, context) -> {
            var player = context.player();
            if (WheelManager.findActiveWheel(player) != null) {
                get(player.level()).sendProfile(player, false);
            }
        });
        ServerPlayNetworking.registerGlobalReceiver(CompanionAdaptation.STAGE, (payload, context) -> {
            var server = context.server();
            var player = context.player();
            var buffer = payload.reader();
            int branch = buffer.readUnsignedByte();
            int stage = buffer.readUnsignedByte();
            server.execute(() -> get(player.level()).changeStage(player, branch, stage));
        });
        ServerPlayNetworking.registerGlobalReceiver(CompanionAdaptation.HEIGHT, (payload, context) -> {
            var server = context.server();
            var player = context.player();
            var buffer = payload.reader();
            int height = buffer.readUnsignedByte();
            server.execute(() -> get(player.level()).changeHeight(player, height));
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            CompanionShadows state = get(handler.player.level());
            UUID uuid = handler.player.getUUID();
            MahoragaCompanion companion = state.active.remove(uuid);
            if (companion != null) {
                companion.goToShadow();
            }
            state.forgetAttacker(uuid);
            state.nextToggle.remove(uuid);
        });
    }

    private static void registerTestCommands(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("mahoraga")
                .then(Commands.literal("test").requires(Commands.hasPermission(net.minecraft.commands.CommandPermissionLevels.LEVEL_GAMEMASTERS))
                        .then(Commands.literal("wheel").executes(context -> {
                            ServerPlayer player = context.getSource().getPlayerOrException();
                            player.getInventory().placeItemBackInInventory(completeWheel(new ItemStack(MahoragasWheels.WHEEL)), net.minecraft.util.Prediction.SERVER_ONLY);
                            player.sendSystemMessage(Component.translatable("command.mahoragas_wheels.test_wheel"));
                            return 1;
                        }))
                        .then(Commands.literal("companion").executes(context -> {
                            ServerPlayer player = context.getSource().getPlayerOrException();
                            get(player.level()).completeTestCompanion(player);
                            player.sendSystemMessage(Component.translatable("command.mahoragas_wheels.test_companion"));
                            return 1;
                        }))));
    }

    private static ItemStack completeWheel(ItemStack stack) {
        for (DamageCategory category : DamageCategory.fixedCategories()) {
            WheelData.set(stack, category.id, category.phrase, WheelData.MAX_STAGE, 0);
            WheelData.addEighths(stack, 2 * WheelData.MAIN_STAGES);
        }
        return stack;
    }

    private void completeTestCompanion(ServerPlayer player) {
        UUID owner = player.getUUID();
        victors.add(owner);
        var profile = profile(owner);
        profile.completeAllBranches();
        var companion = active.get(owner);
        if (companion != null && !companion.isRemoved()) companion.bind(owner, profile);
        adaptationChanged(player);
    }

    void useWorldSlash(ServerPlayer player, WorldSlash.Action action, int id, Vec3 look) {
        var pet = active.get(player.getUUID());
        if (action == WorldSlash.Action.CANCEL) {
            if (pet != null && pet.slashSelection != null && pet.slashSelection.id() == id) pet.slashSelection = null;
            return;
        }
        if (eligibleForSlash(player) == null) {
            if (pet != null) pet.slashSelection = null;
            WorldSlash.sync(player, id, null);
            return;
        }
        ServerLevel world = player.level();
        if (action == WorldSlash.Action.BEGIN) {
            pet.slashSelection = new WorldSlash.Selection(id, look);
            WorldSlash.sync(player, id, pet.slashSelection);
            return;
        }
        var selection = pet.slashSelection;
        if (selection == null || selection.id() != id) {
            WorldSlash.sync(player, id, null);
            return;
        }
        var shape = SlashShape.between(player.getEyePosition(), selection.forward(), look);
        if (shape == null) {
            player.sendOverlayMessage(WorldSlash.message("adjust"));
            WorldSlash.sync(player, id, selection);
            return;
        }
        pet.slashSelection = null;
        profile(player.getUUID()).startWorldSlashCooldown(world.getServer().overworld().getGameTime());
        setDirty();
        pet.beginWorldSlash(shape);
        WorldSlash.sync(player, id, null);
        player.sendOverlayMessage(WorldSlash.message("used"));
    }

    private MahoragaCompanion eligibleForSlash(ServerPlayer player) {
        if (!player.isAlive() || player.isSpectator()) {
            return null;
        }
        var wheel = WheelManager.findActiveWheel(player);
        if (wheel == null || !WorldSlash.hasCompletedWheel(key -> WheelData.getStage(wheel, key))) {
            player.sendOverlayMessage(WorldSlash.message("need_wheel"));
            return null;
        }
        UUID owner = player.getUUID();
        MahoragaCompanion companion = active.get(owner);
        if (companion == null || !companion.isAlive() || companion.level() != player.level()
                || companion.distanceToSqr(player) > WorldSlash.COMPANION_DISTANCE * WorldSlash.COMPANION_DISTANCE) {
            player.sendOverlayMessage(WorldSlash.message("need_companion"));
            return null;
        }
        var profile = profile(owner);
        if (!profile.hasCompletedAdaptation()) {
            player.sendOverlayMessage(WorldSlash.message("need_adaptation"));
            return null;
        }
        ServerLevel world = player.level();
        long now = world.getServer().overworld().getGameTime();
        long remaining = profile.nextWorldSlash() - now;
        if (remaining > 0) {
            player.sendOverlayMessage(WorldSlash.message("cooldown", (remaining + 19L) / 20L));
            return null;
        }
        return companion;
    }

    void useBlockThrow(ServerPlayer player, CompanionBlockThrow.Action action, int id, BlockPos pos, Vec3 look) {
        MahoragaCompanion companion = active.get(player.getUUID());
        if (companion == null || !companion.isAlive() || companion.level() != player.level()
                || !player.isAlive() || player.isSpectator() || !player.mayBuild()
                || WheelManager.findActiveWheel(player) == null) {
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
            setDirty();
        }
    }

    public static void recordOwnerDamage(ServerPlayer owner, ServerPlayer attacker, float lost) {
        if (owner == attacker || lost <= 0.0f) {
            return;
        }
        MahoragaCompanion companion = get(owner.level()).active.get(owner.getUUID());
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

    void adaptationChanged(ServerPlayer player) {
        setDirty();
        if (player != null && WheelManager.findActiveWheel(player) != null) {
            sendProfile(player, false);
        }
    }

    private boolean mayEditProfile(ServerPlayer player) {
        return player.isAlive() && !player.isSpectator() && victors.contains(player.getUUID())
                && WheelManager.findActiveWheel(player) != null;
    }

    private void changeStage(ServerPlayer player, int branch, int stage) {
        if (mayEditProfile(player) && CompanionAdaptation.hasBranch(branch)) {
            profile(player.getUUID()).setActive(branch, stage);
            adaptationChanged(player);
        }
    }

    private void changeHeight(ServerPlayer player, int height) {
        if (!mayEditProfile(player) || !CompanionAdaptation.validHeight(height)) {
            return;
        }
        UUID uuid = player.getUUID();
        MahoragaCompanion companion = active.get(uuid);
        if (companion != null && !companion.isRemoved() && !companion.trySetHeight(height)) {
            sendProfile(player, true);
            return;
        }
        profile(uuid).setHeight(height);
        adaptationChanged(player);
    }

    private void sendProfile(ServerPlayer player, boolean blocked) {
        if (!ServerPlayNetworking.canSend(player, CompanionAdaptation.SYNC)) {
            return;
        }
        boolean unlocked = victors.contains(player.getUUID());
        var buf = WheelPacket.buffer();
        buf.writeBoolean(unlocked).writeBoolean(blocked);
        if (unlocked) {
            profile(player.getUUID()).writeView(buf, MahoragasWheels.CONFIG);
        }
        ServerPlayNetworking.send(player, WheelPacket.finish(CompanionAdaptation.SYNC, buf));
    }

    static boolean hasRequiredStages(ToIntFunction<String> stageOf) {
        return DamageCategory.fixedCategories().stream()
                .allMatch(category -> stageOf.applyAsInt(category.id) >= REQUIRED_STAGE);
    }

    private void toggle(ServerPlayer player) {
        if (!player.isAlive() || player.isSpectator()) {
            return;
        }
        ServerLevel world = player.level();
        UUID owner = player.getUUID();
        long now = world.getServer().overworld().getGameTime();
        if (now < nextToggle.getOrDefault(owner, 0L)) {
            return;
        }
        nextToggle.put(owner, now + 12);
        MahoragaCompanion current = active.get(owner);
        if (current != null && !current.isRemoved()) {
            active.remove(owner, current);
            current.hide();
            tell(player, "hidden");
            return;
        }
        if (!victors.contains(owner)) {
            tell(player, "need_victory");
            return;
        }
        var wheel = WheelManager.findActiveWheel(player);
        if (wheel == null || !hasRequiredStages(key -> WheelData.getStage(wheel, key))) {
            tell(player, "need_wheel");
            return;
        }
        MahoragaCompanion companion = MahoragaRitual.COMPANION.create(world, net.minecraft.world.entity.EntitySpawnReason.TRIGGERED);
        if (companion == null) {
            tell(player, "blocked");
            return;
        }
        companion.bind(owner, profile(owner));
        if (!companion.positionNear(world, player)) {
            tell(player, "blocked");
            return;
        }
        if (!world.addFreshEntity(companion)) {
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

    private static void tell(ServerPlayer player, String key) {
        player.sendOverlayMessage(Component.translatable("companion.mahoragas_wheels." + key));
    }

    private static CompanionShadows read(CompoundTag nbt) {
        CompanionShadows state = new CompanionShadows();
        state.victors.addAll(RitualBattles.readRoster(nbt, "Victors"));
        var profiles = nbt.getListOrEmpty("Profiles");
        for (int i = 0; i < profiles.size(); i++) {
            var entry = profiles.getCompoundOrEmpty(i);
            if (entry.read("Owner", net.minecraft.core.UUIDUtil.CODEC).isPresent()) {
                state.profiles.put(entry.read("Owner", net.minecraft.core.UUIDUtil.CODEC).orElseThrow(), CompanionAdaptation.read(entry.getCompoundOrEmpty("Data")));
            }
        }
        return state;
    }

    public CompoundTag save(CompoundTag nbt) {
        nbt.put("Victors", RitualBattles.writeRoster(victors));
        var savedProfiles = new ListTag();
        profiles.forEach((uuid, profile) -> {
            var entry = new CompoundTag();
            entry.store("Owner", net.minecraft.core.UUIDUtil.CODEC, uuid);
            entry.put("Data", profile.write());
            savedProfiles.add(entry);
        });
        nbt.put("Profiles", savedProfiles);
        return nbt;
    }
}
