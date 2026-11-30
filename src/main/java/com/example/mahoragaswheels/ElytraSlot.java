package com.example.mahoragaswheels;

import dev.emi.trinkets.api.SlotReference;
import dev.emi.trinkets.api.TrinketComponent;
import dev.emi.trinkets.api.TrinketsApi;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.entity.event.v1.EntityElytraEvents;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ElytraItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.Pair;
import net.minecraft.world.event.GameEvent;
import org.jetbrains.annotations.Nullable;

/** Полёт на элитрах из отдельного слота Trinkets (chest/elytra). */
public final class ElytraSlot {
    private ElytraSlot() {}

    /** Годные элитры из слота или null. */
    @Nullable
    public static ItemStack findElytra(LivingEntity entity) {
        Optional<TrinketComponent> component = TrinketsApi.getTrinketComponent(entity);
        if (component.isEmpty()) {
            return null;
        }
        List<Pair<SlotReference, ItemStack>> list = component.get().getEquipped(Items.ELYTRA);
        for (Pair<SlotReference, ItemStack> pair : list) {
            if (ElytraItem.isUsable(pair.getRight())) {
                return pair.getRight();
            }
        }
        return null;
    }

    public static void register() {
        EntityElytraEvents.CUSTOM.register((entity, tickElytra) -> {
            // Если на груди годные элитры, летим на них как обычно
            ItemStack chest = entity.getEquippedStack(EquipmentSlot.CHEST);
            if (chest.isOf(Items.ELYTRA) && ElytraItem.isUsable(chest)) {
                return false;
            }
            ItemStack worn = findElytra(entity);
            if (worn == null) {
                return false;
            }
            if (tickElytra) {
                // Износ как в ваниле: 1 единица каждые 2 секунды полёта
                int nextTick = entity.getFallFlyingTicks() + 1;
                if (!entity.getWorld().isClient && nextTick % 10 == 0) {
                    if ((nextTick / 10) % 2 == 0) {
                        worn.damage(1, entity, e -> {});
                    }
                    entity.emitGameEvent(GameEvent.ELYTRA_GLIDE);
                }
            }
            return true;
        });
    }
}
