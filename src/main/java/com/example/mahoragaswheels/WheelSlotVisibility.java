package com.example.mahoragaswheels;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Inventory;

/**
 * Скрывает слот колеса, пока у игрока нет колеса: ни в инвентаре, ни в слоте, ни на курсоре.
 * Слот убирается модификатором числа слотов (минус один), а не удалением данных,
 * поэтому надетое колесо никогда не пропадает.
 */
public final class WheelSlotVisibility {
    private static final String SLOT = "head/mahoraga_wheel";
    private static final net.minecraft.resources.Identifier HIDE_ID =
            net.minecraft.resources.Identifier.fromNamespaceAndPath(MahoragasWheels.MOD_ID, "hide_wheel_slot");
    private static final AttributeModifier HIDE = new AttributeModifier(HIDE_ID, -1.0, AttributeModifier.Operation.ADD_VALUE);
    private static boolean broken = false;

    private WheelSlotVisibility() {}

    public static void tick(MinecraftServer server) {
        if (broken || server.getTickCount() % 5 != 0) {
            return;
        }
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            update(player);
        }
    }

    private static boolean hasWheelAnywhere(ServerPlayer player) {
        if (WheelManager.findWheel(player) != null) {
            return true;
        }
        Inventory inv = player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            if (inv.getItem(i).is(MahoragasWheels.WHEEL)) {
                return true;
            }
        }
        // Колесо «в руке» курсора, пока его переносят по окну инвентаря
        return player.containerMenu != null
                && player.containerMenu.getCarried().is(MahoragasWheels.WHEEL);
    }

    private static void update(ServerPlayer player) {
        try {
            var inventory = eu.pb4.trinkets.api.TrinketsApi.getAttachment(player).getInventory(SLOT);
            if (inventory == null) return;
            boolean hidden = inventory.getSlotCountModifier(HIDE_ID) != null;
            boolean needed = hasWheelAnywhere(player);
            if (needed && hidden) inventory.removeSlotCountModifier(HIDE_ID);
            else if (!needed && !hidden) inventory.addSlotCountModifier(HIDE);
        } catch (RuntimeException e) {
            broken = true;
            MahoragasWheels.LOGGER.error("Не удалось скрыть слот колеса, функция отключена", e);
        }
    }
}
