package com.example.mahoragaswheels;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.minecraft.item.Item;
import net.minecraft.item.ItemGroups;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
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

    public static MahoragasConfig CONFIG;

    @Override
    public void onInitialize() {
        CONFIG = MahoragasConfig.load();
        WheelNetworking.registerServer();
        ItemGroupEvents.modifyEntriesEvent(ItemGroups.TOOLS).register(entries -> entries.add(WHEEL));
        LOGGER.info("Mahoraga's Wheels загружен");
    }
}
