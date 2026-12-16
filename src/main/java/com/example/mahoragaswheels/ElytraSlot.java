package com.example.mahoragaswheels;

import eu.pb4.trinkets.api.TrinketsApi;
import net.fabricmc.fabric.api.entity.event.v1.EntityElytraEvents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.gameevent.GameEvent;
import org.jetbrains.annotations.Nullable;

/** Полёт на элитрах из отдельного слота Trinkets (chest/elytra). */
public final class ElytraSlot {
    private ElytraSlot() {}

    /** Годные элитры из слота или null. */
    @Nullable
    public static ItemStack findElytra(LivingEntity entity) {
        var slot = slot(entity);
        return slot == null ? null : slot.get();
    }

    private static eu.pb4.trinkets.api.TrinketSlotAccess slot(LivingEntity entity) {
        return TrinketsApi.getAttachment(entity).findFirst(stack -> stack.is(Items.ELYTRA)
                && !stack.nextDamageWillBreak()).orElse(null);
    }

    public static void register() {
        EntityElytraEvents.CUSTOM.register((entity, tickElytra) -> {
            // Если на груди годные элитры, летим на них как обычно
            ItemStack chest = entity.getItemBySlot(EquipmentSlot.CHEST);
            if (chest.is(Items.ELYTRA) && !chest.nextDamageWillBreak()) {
                return false;
            }
            var worn = slot(entity);
            if (worn == null) {
                return false;
            }
            if (tickElytra) {
                // Износ как в ваниле: 1 единица каждые 2 секунды полёта
                int nextTick = entity.getFallFlyingTicks() + 1;
                if (!entity.level().isClientSide() && nextTick % 10 == 0) {
                    if ((nextTick / 10) % 2 == 0) {
                        TrinketsApi.hurtAndBreakItemStack(worn.get(), 1, entity, worn);
                    }
                    entity.gameEvent(GameEvent.ELYTRA_GLIDE);
                }
            }
            return true;
        });
    }
}
