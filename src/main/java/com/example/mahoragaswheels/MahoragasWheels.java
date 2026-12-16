package com.example.mahoragaswheels;

import net.minecraft.resources.ResourceKey;
import net.minecraft.core.registries.Registries;
import java.util.function.Function;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class MahoragasWheels implements ModInitializer {
    public static final String MOD_ID = "mahoragas_wheels";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public static final Item WHEEL = registerItem("mahoraga_wheel", WheelItem::new, new Item.Properties().stacksTo(1).rarity(Rarity.EPIC).fireResistant());

    public static final Item DHARMA_ORB = registerItem("dharma_wheel_orb", Item::new, new Item.Properties().stacksTo(16).rarity(Rarity.UNCOMMON).fireResistant());

    public static final Item DHARMA_CROSSBAR_BLANK = registerItem("dharma_wheel_crossbar_blank", Item::new, new Item.Properties().rarity(Rarity.RARE).fireResistant());

    public static final Item DHARMA_CROSSBAR = registerItem("dharma_wheel_crossbar", Item::new, new Item.Properties().rarity(Rarity.RARE).fireResistant());

    public static final SoundEvent WHEEL_TURN = registerSound("wheel_turn");
    public static final SoundEvent WHEEL_TURN_FINAL = registerSound("wheel_turn_final");
    public static final SoundEvent WHEEL_TURN_WORLD = registerSound("wheel_turn_world");
    public static final SoundEvent WHEEL_TURN_FINAL_WORLD = registerSound("wheel_turn_final_world");

    public static Item registerItem(String name, Function<Item.Properties, Item> factory, Item.Properties properties) {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath(MOD_ID, name));
        return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(properties.setId(key)));
    }

    private static SoundEvent registerSound(String name) {
        Identifier id = Identifier.fromNamespaceAndPath(MOD_ID, name);
        return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
    }

    public static MahoragasConfig CONFIG;

    @Override
    public void onInitialize() {
        CONFIG = MahoragasConfig.load();
        com.example.mahoragaswheels.itadori.Itadori.register();
        WheelNetworking.registerServer();
        WheelAdvancements.register();
        ElytraSlot.register();
        ServerTickEvents.END_SERVER_TICK.register(WheelSlotVisibility::tick);
        // Раз в 5 секунд напоминаем всем, на сколько повёрнуто колесо
        // (чтобы новые зрители и зашедшие игроки видели правильный поворот)
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount() % 100 == 0) {
                for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                    if (WheelManager.findWheel(player) != null) {
                        WheelNetworking.sendTurn(player);
                    }
                }
            }
        });
        CreativeModeTabEvents.modifyOutputEvent(ResourceKey.create(Registries.CREATIVE_MODE_TAB, Identifier.withDefaultNamespace("tools_and_utilities"))).register(entries -> entries.accept(WHEEL));
        CreativeModeTabEvents.modifyOutputEvent(ResourceKey.create(Registries.CREATIVE_MODE_TAB, Identifier.withDefaultNamespace("ingredients"))).register(entries -> {
            entries.accept(DHARMA_ORB);
            entries.accept(DHARMA_CROSSBAR_BLANK);
            entries.accept(DHARMA_CROSSBAR);
        });
        LOGGER.info("Mahoraga's Wheels загружен");
    }
}
