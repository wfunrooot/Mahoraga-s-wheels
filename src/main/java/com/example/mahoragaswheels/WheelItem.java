package com.example.mahoragaswheels;

import dev.emi.trinkets.api.SlotReference;
import dev.emi.trinkets.api.TrinketItem;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.item.TooltipContext;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

public class WheelItem extends TrinketItem {
    public WheelItem(Settings settings) {
        super(settings);
    }

    @Override
    public void onEquip(ItemStack stack, SlotReference slot, LivingEntity entity) {
        super.onEquip(stack, slot, entity);
        if (entity instanceof ServerPlayerEntity player) {
            WheelAdvancements.syncFromWheel(player, stack);
        }
    }

    @Override
    public void appendTooltip(ItemStack stack, @Nullable World world, List<Text> tooltip, TooltipContext context) {
        tooltip.add(Text.literal("Адаптируется к получаемому урону").formatted(Formatting.DARK_GRAY));

        int shown = 0;
        for (WheelData.Entry e : WheelData.entries(stack)) {
            if (e.stage() == 0 && e.progress() <= 0.0f) {
                continue;
            }
            if (shown >= 16) {
                tooltip.add(Text.literal("...").formatted(Formatting.GRAY));
                break;
            }
            shown++;

            String idPart = e.key().contains(":") ? e.key().substring(0, e.key().indexOf(':')) : e.key();
            DamageCategory cat = DamageCategory.byId(idPart);
            if (cat == null) {
                continue;
            }
            String phrase = e.name().isEmpty() ? cat.phrase : cat.phrase + " " + e.name();
            int percent = Math.round(MahoragasWheels.CONFIG.resistance(e.active()) * 100.0f);
            boolean lowered = e.active() < e.stage();

            String line;
            Formatting color;
            if (e.stage() >= WheelData.MAX_STAGE) {
                line = "К " + phrase + ": завершено, сейчас " + percent + "%";
                color = lowered ? Formatting.YELLOW : Formatting.GOLD;
            } else {
                float need = MahoragasWheels.CONFIG.requirement(e.stage());
                line = String.format(Locale.ROOT, "К %s: этап %d/%d, %d%% (%.1f/%.0f)",
                        phrase, e.stage(), WheelData.MAIN_STAGES, percent, e.progress(), need);
                color = lowered ? Formatting.YELLOW : Formatting.GRAY;
            }
            if (lowered) {
                line += " [выбран этап " + e.active() + "]";
            }
            tooltip.add(Text.literal(line).formatted(color));
        }
        if (shown == 0) {
            tooltip.add(Text.literal("Адаптаций пока нет").formatted(Formatting.GRAY));
        }
    }
}
