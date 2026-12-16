package com.example.mahoragaswheels;

import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

public class WheelItem extends net.minecraft.world.item.Item {
    public WheelItem(Properties settings) {
        super(settings);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext world, net.minecraft.world.item.component.TooltipDisplay display, java.util.function.Consumer<Component> tooltip, TooltipFlag context) {
        tooltip.accept(Component.literal("Адаптируется к получаемому урону").withStyle(ChatFormatting.DARK_GRAY));

        int shown = 0;
        for (WheelData.Entry e : WheelData.entries(stack)) {
            if (e.stage() == 0 && e.progress() <= 0.0f) {
                continue;
            }
            if (shown >= 16) {
                tooltip.accept(Component.literal("...").withStyle(ChatFormatting.GRAY));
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
            ChatFormatting color;
            if (e.stage() >= WheelData.MAX_STAGE) {
                line = "К " + phrase + ": завершено, сейчас " + percent + "%";
                color = lowered ? ChatFormatting.YELLOW : ChatFormatting.GOLD;
            } else {
                float need = MahoragasWheels.CONFIG.requirement(e.stage());
                line = String.format(Locale.ROOT, "К %s: этап %d/%d, %d%% (%.1f/%.0f)",
                        phrase, e.stage(), WheelData.MAIN_STAGES, percent, e.progress(), need);
                color = lowered ? ChatFormatting.YELLOW : ChatFormatting.GRAY;
            }
            if (lowered) {
                line += " [выбран этап " + e.active() + "]";
            }
            tooltip.accept(Component.literal(line).withStyle(color));
        }
        if (shown == 0) {
            tooltip.accept(Component.literal("Адаптаций пока нет").withStyle(ChatFormatting.GRAY));
        }
    }
}
