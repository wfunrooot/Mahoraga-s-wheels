package com.example.mahoragaswheels;

import com.google.common.collect.Maps;
import com.google.common.collect.Multimap;
import com.google.common.collect.Multimaps;
import dev.emi.trinkets.api.SlotAttributes;
import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.entity.attribute.EntityAttribute;
import net.minecraft.entity.attribute.EntityAttributeModifier;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;

/**
 * Скрывает слот колеса, пока у игрока нет колеса: ни в инвентаре, ни в слоте, ни на курсоре.
 * Слот убирается модификатором числа слотов (минус один), а не удалением данных,
 * поэтому надетое колесо никогда не пропадает.
 */
public final class WheelSlotVisibility {
    private static final String SLOT = "head/mahoraga_wheel";
    private static final UUID HIDE_ID = UUID.fromString("5c1f0a10-7b3e-4b8e-9a53-3c9d8a5b7e11");
    private static final Map<ServerPlayerEntity, Boolean> HIDDEN = new WeakHashMap<>();
    private static boolean broken = false;

    private WheelSlotVisibility() {}

    public static void tick(MinecraftServer server) {
        if (broken || server.getTicks() % 5 != 0) {
            return;
        }
        for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
            update(player);
        }
    }

    private static boolean hasWheelAnywhere(ServerPlayerEntity player) {
        if (WheelManager.findWheel(player) != null) {
            return true;
        }
        PlayerInventory inv = player.getInventory();
        for (int i = 0; i < inv.size(); i++) {
            if (inv.getStack(i).isOf(MahoragasWheels.WHEEL)) {
                return true;
            }
        }
        // Колесо «в руке» курсора, пока его переносят по окну инвентаря
        return player.currentScreenHandler != null
                && player.currentScreenHandler.getCursorStack().isOf(MahoragasWheels.WHEEL);
    }

    private static Multimap<EntityAttribute, EntityAttributeModifier> modifier() {
        Multimap<EntityAttribute, EntityAttributeModifier> map =
                Multimaps.newMultimap(Maps.newLinkedHashMap(), ArrayList::new);
        SlotAttributes.addSlotModifier(map, SLOT, HIDE_ID, -1.0, EntityAttributeModifier.Operation.ADDITION);
        return map;
    }

    private static void update(ServerPlayerEntity player) {
        try {
            boolean needsSlot = hasWheelAnywhere(player);
            boolean hidden = HIDDEN.getOrDefault(player, false);
            if (!needsSlot && !hidden) {
                Multimap<EntityAttribute, EntityAttributeModifier> map = modifier();
                player.getAttributes().removeModifiers(map); // на случай остатка после возрождения
                player.getAttributes().addTemporaryModifiers(map);
                HIDDEN.put(player, true);
            } else if (needsSlot && hidden) {
                player.getAttributes().removeModifiers(modifier());
                HIDDEN.put(player, false);
            }
        } catch (RuntimeException e) {
            broken = true;
            MahoragasWheels.LOGGER.error("Не удалось скрыть слот колеса, функция отключена", e);
        }
    }
}
