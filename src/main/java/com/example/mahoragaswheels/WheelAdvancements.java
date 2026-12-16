package com.example.mahoragaswheels;

import java.util.EnumSet;
import java.util.List;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.ServerAdvancementManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

final class WheelAdvancements {
    private WheelAdvancements() {}

    static void register() {
        eu.pb4.trinkets.api.event.TrinketEquipCallback.EVENT.register((stack, slot, entity) -> {
            if (stack.is(MahoragasWheels.WHEEL) && entity instanceof ServerPlayer player) syncFromWheel(player, stack);
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayer player = handler.player;
            ItemStack equipped = WheelManager.findWheel(player);
            if (equipped != null) {
                syncFromWheel(player, equipped);
            }
            Inventory inventory = player.getInventory();
            for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
                ItemStack stack = inventory.getItem(slot);
                if (stack.is(MahoragasWheels.WHEEL)) {
                    syncFromWheel(player, stack);
                }
            }
        });
    }

    /** Reconcile advancements from the highest stages stored on this wheel. */
    static void syncFromWheel(ServerPlayer player, ItemStack wheel) {
        MinecraftServer server = player.level().getServer();
        if (server == null) {
            return;
        }
        ServerAdvancementManager loader = server.getAdvancements();
        PlayerAdvancements tracker = player.getAdvancements();
        awardEligible(WheelData.entries(wheel), path -> {
            AdvancementHolder advancement = loader.get(Identifier.fromNamespaceAndPath(MahoragasWheels.MOD_ID, path));
            if (advancement != null) {
                tracker.award(advancement, "wheel");
            }
        });
    }

    static void awardEligible(List<WheelData.Entry> entries, Consumer<String> award) {
        award.accept("root");
        boolean turned = false;
        EnumSet<DamageCategory> completed = EnumSet.noneOf(DamageCategory.class);
        for (WheelData.Entry entry : entries) {
            int separator = entry.key().indexOf(':');
            String categoryId = separator < 0 ? entry.key() : entry.key().substring(0, separator);
            DamageCategory category = DamageCategory.byId(categoryId);
            if (category == null || category.isPlayerSpecific() != (separator >= 0)) {
                continue;
            }
            turned |= entry.stage() > 0;
            if (entry.stage() >= WheelData.MAX_STAGE) {
                completed.add(category);
            }
        }
        if (turned) {
            award.accept("first_turn");
        }
        for (DamageCategory category : completed) {
            award.accept("adaptation/" + category.id);
        }
        if (completed.containsAll(DamageCategory.fixedCategories())) {
            award.accept("mastery");
        }
    }
}
