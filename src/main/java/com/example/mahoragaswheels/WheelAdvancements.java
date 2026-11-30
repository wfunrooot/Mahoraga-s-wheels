package com.example.mahoragaswheels;

import java.util.EnumSet;
import java.util.List;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.advancement.Advancement;
import net.minecraft.advancement.PlayerAdvancementTracker;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerAdvancementLoader;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;

final class WheelAdvancements {
    private static final EnumSet<DamageCategory> PLAYER_CATEGORIES =
            EnumSet.of(DamageCategory.PLAYERS, DamageCategory.PLAYER_PROJECTILES);
    private static final EnumSet<DamageCategory> FIXED_CATEGORIES = EnumSet.complementOf(PLAYER_CATEGORIES);

    private WheelAdvancements() {}

    static void register() {
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            ServerPlayerEntity player = handler.player;
            ItemStack equipped = WheelManager.findWheel(player);
            if (equipped != null) {
                syncFromWheel(player, equipped);
            }
            PlayerInventory inventory = player.getInventory();
            for (int slot = 0; slot < inventory.size(); slot++) {
                ItemStack stack = inventory.getStack(slot);
                if (stack.isOf(MahoragasWheels.WHEEL)) {
                    syncFromWheel(player, stack);
                }
            }
        });
    }

    /** Reconcile advancements from the highest stages stored on this wheel. */
    static void syncFromWheel(ServerPlayerEntity player, ItemStack wheel) {
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        ServerAdvancementLoader loader = server.getAdvancementLoader();
        PlayerAdvancementTracker tracker = player.getAdvancementTracker();
        awardEligible(WheelData.entries(wheel), path -> {
            Advancement advancement = loader.get(new Identifier(MahoragasWheels.MOD_ID, path));
            if (advancement != null) {
                tracker.grantCriterion(advancement, "wheel");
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
            if (category == null || PLAYER_CATEGORIES.contains(category) != (separator >= 0)) {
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
        if (completed.containsAll(FIXED_CATEGORIES)) {
            award.accept("mastery");
        }
    }
}
