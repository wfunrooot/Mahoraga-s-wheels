package com.example.mahoragaswheels;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.sound.SoundEvent;
import net.minecraft.util.Identifier;
import net.minecraft.util.Rarity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class MahoragasWheels implements ModInitializer {
    public static final String MOD_ID = "mahoragas_wheels";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public static final Item WHEEL = Registry.register(Registries.ITEM,
            new Identifier(MOD_ID, "mahoraga_wheel"),
            new WheelItem(new Item.Settings().maxCount(1).rarity(Rarity.EPIC).fireproof()));

    public static final Item DHARMA_ORB = Registry.register(Registries.ITEM,
            new Identifier(MOD_ID, "dharma_wheel_orb"),
            new Item(new Item.Settings().maxCount(16).rarity(Rarity.UNCOMMON).fireproof()));

    public static final Item DHARMA_CROSSBAR_BLANK = Registry.register(Registries.ITEM,
            new Identifier(MOD_ID, "dharma_wheel_crossbar_blank"),
            new Item(new Item.Settings().rarity(Rarity.RARE).fireproof()));

    public static final Item DHARMA_CROSSBAR = Registry.register(Registries.ITEM,
            new Identifier(MOD_ID, "dharma_wheel_crossbar"),
            new Item(new Item.Settings().rarity(Rarity.RARE).fireproof()));

    public static final SoundEvent WHEEL_TURN = registerSound("wheel_turn");
    public static final SoundEvent WHEEL_TURN_FINAL = registerSound("wheel_turn_final");
    public static final SoundEvent WHEEL_TURN_WORLD = registerSound("wheel_turn_world");
    public static final SoundEvent WHEEL_TURN_FINAL_WORLD = registerSound("wheel_turn_final_world");

    private static SoundEvent registerSound(String name) {
        Identifier id = new Identifier(MOD_ID, name);
        return Registry.register(Registries.SOUND_EVENT, id, SoundEvent.of(id));
    }

    public static MahoragasConfig CONFIG;

    @Override
    public void onInitialize() {
        CONFIG = MahoragasConfig.load();
        WheelNetworking.registerServer();
        WheelAdvancements.register();
        ElytraSlot.register();
        ServerTickEvents.END_SERVER_TICK.register(WheelSlotVisibility::tick);
        // Раз в 5 секунд напоминаем всем, на сколько повёрнуто колесо
        // (чтобы новые зрители и зашедшие игроки видели правильный поворот)
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTicks() % 100 == 0) {
                for (ServerPlayerEntity player : server.getPlayerManager().getPlayerList()) {
                    if (WheelManager.findWheel(player) != null) {
                        WheelNetworking.sendTurn(player);
                    }
                }
            }
        });
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.TOOLS).register(entries -> entries.add(WHEEL));
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.INGREDIENTS).register(entries -> {
            entries.add(DHARMA_ORB);
            entries.add(DHARMA_CROSSBAR_BLANK);
            entries.add(DHARMA_CROSSBAR);
        });
        LOGGER.info("Mahoraga's Wheels загружен");
    }
}
