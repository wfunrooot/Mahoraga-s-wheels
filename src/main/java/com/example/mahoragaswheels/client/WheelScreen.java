package com.example.mahoragaswheels.client;

import com.example.mahoragaswheels.MahoragasWheels;
import com.example.mahoragaswheels.WheelData;
import com.example.mahoragaswheels.WheelNetworking;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

public class WheelScreen extends Screen {
    private static final Identifier WHEEL_TEXTURE =
            new Identifier(MahoragasWheels.MOD_ID, "textures/item/mahoraga_wheel.png");
    private static final int GOLD = 0xFFD5A550;
    private static final int PALE_GOLD = 0xFFFFDF9B;
    private static final int INK = 0xFF101014;
    private static final int PANEL = 0xFF18171C;
    private static final int LINE = 0xFF55442C;
    private static final int LIGHT = 0xFFF3E9D7;
    private static final int MUTED = 0xFFBCAD95;
    private static final int ROW_HEIGHT = 19;
    private static final int BUTTON_HEIGHT = 17;

    private List<WheelNetworking.EntryView> entries;
    private final List<GoldButton> rows = new ArrayList<>();
    private int selectedIndex;
    private int page;
    private int rowsPerPage;
    private int left, top, right, bottom;
    private int listX, listWidth, detailX, bodyY, bodyBottom;
    private GoldButton previous, next, decrease, increase;

    public WheelScreen(List<WheelNetworking.EntryView> entries) {
        super(label("title"));
        this.entries = entries;
    }

    public void update(List<WheelNetworking.EntryView> newEntries) {
        WheelNetworking.EntryView selected = selectedEntry();
        entries = newEntries;
        selectedIndex = Math.min(selectedIndex, Math.max(0, entries.size() - 1));
        if (selected != null) {
            for (int i = 0; i < entries.size(); i++) {
                if (entries.get(i).key().equals(selected.key())) {
                    selectedIndex = i;
                    break;
                }
            }
        }
        if (rowsPerPage > 0) {
            page = selectedIndex / rowsPerPage;
            refreshButtons();
        }
    }

    @Override
    protected void init() {
        int panelWidth = Math.min(width - 8, 352);
        int panelHeight = Math.min(height - 8, 224);
        left = (width - panelWidth) / 2;
        top = (height - panelHeight) / 2;
        right = left + panelWidth;
        bottom = top + panelHeight;

        listX = left + 9;
        listWidth = Math.min(124, panelWidth * 2 / 5);
        detailX = listX + listWidth + 7;
        bodyY = top + 31;
        bodyBottom = bottom - 30;
        rowsPerPage = Math.max(1, (bodyBottom - bodyY - 45) / ROW_HEIGHT);
        page = selectedIndex / rowsPerPage;

        rows.clear();
        for (int i = 0; i < rowsPerPage; i++) {
            int row = i;
            rows.add(addDrawableChild(new GoldButton(listX + 5, bodyY + 22 + i * ROW_HEIGHT,
                    listWidth - 10, Text.empty(), true, button -> {
                        selectedIndex = page * rowsPerPage + row;
                        refreshButtons();
                    })));
        }

        int pagerY = bodyBottom - BUTTON_HEIGHT - 5;
        previous = button(listX + 5, pagerY, 19, Text.literal("<"), "previous", () -> selectPage(page - 1));
        next = button(listX + listWidth - 24, pagerY, 19, Text.literal(">"), "next", () -> selectPage(page + 1));
        int stageY = bodyBottom - BUTTON_HEIGHT - 6;
        decrease = button(detailX + 10, stageY, 22, Text.literal("-"), "decrease", () -> changeStage(-1));
        increase = button(right - 41, stageY, 22, Text.literal("+"), "increase", () -> changeStage(1));
        addDrawableChild(new GoldButton(right - 81, bottom - 23, 72,
                label("close"), false, button -> close()));
        refreshButtons();
    }

    private GoldButton button(int x, int y, int width, Text text, String hint, Runnable action) {
        GoldButton button = new GoldButton(x, y, width, text, false, ignored -> action.run());
        button.setTooltip(Tooltip.of(label(hint)));
        return addDrawableChild(button);
    }

    private void selectPage(int target) {
        page = target;
        selectedIndex = page * rowsPerPage;
        refreshButtons();
    }

    private int pageCount() {
        return Math.max(1, (entries.size() + rowsPerPage - 1) / rowsPerPage);
    }

    private WheelNetworking.EntryView selectedEntry() {
        return entries.isEmpty() ? null : entries.get(selectedIndex);
    }

    private void refreshButtons() {
        for (int i = 0; i < rows.size(); i++) {
            GoldButton row = rows.get(i);
            int index = page * rowsPerPage + i;
            row.active = row.visible = index < entries.size();
            row.current = index == selectedIndex;
            if (row.visible) {
                Text name = Text.literal(entries.get(index).label());
                row.setMessage(name);
                row.setTooltip(textRenderer.getWidth(name) > row.getWidth() - 13 ? Tooltip.of(name) : null);
            }
        }
        previous.active = page > 0;
        next.active = page < pageCount() - 1;
        previous.visible = next.visible = pageCount() > 1;
        WheelNetworking.EntryView selected = selectedEntry();
        decrease.visible = increase.visible = selected != null;
        decrease.active = selected != null && selected.active() > 0;
        increase.active = selected != null && selected.active() < selected.stage();
    }

    private void changeStage(int step) {
        WheelNetworking.EntryView selected = selectedEntry();
        if (selected == null) {
            return;
        }
        int target = selected.active() + step;
        if (target < 0 || target > selected.stage()) {
            return;
        }
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeString(selected.key());
        buf.writeVarInt(target);
        ClientPlayNetworking.send(WheelNetworking.SET_STAGE, buf);
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        renderBackground(context);
        context.fill(left + 3, top + 4, right + 3, bottom + 4, 0x98000000);
        context.fill(left, top, right, bottom, INK);
        context.drawBorder(left, top, right - left, bottom - top, LINE);
        context.fill(left + 1, top + 1, right - 1, top + 26, 0xFF252019);
        context.fill(left + 9, top + 25, right - 9, top + 26, GOLD);
        context.drawCenteredTextWithShadow(textRenderer, title, (left + right) / 2, top + 9, PALE_GOLD);

        context.fill(listX, bodyY, listX + listWidth, bodyBottom, PANEL);
        context.fill(detailX, bodyY, right - 9, bodyBottom, PANEL);
        context.drawText(textRenderer, label("sources"), listX + 8, bodyY + 8, GOLD, false);
        if (pageCount() > 1) {
            context.drawCenteredTextWithShadow(textRenderer, (page + 1) + " / " + pageCount(),
                    listX + listWidth / 2, bodyBottom - 17, MUTED);
        }
        WheelNetworking.EntryView selected = selectedEntry();
        if (selected == null) {
            int centerX = (detailX + right - 9) / 2;
            int centerY = (bodyY + bodyBottom) / 2;
            drawWheel(context, centerX, centerY - 12, 25, 0, 0);
            context.drawCenteredTextWithShadow(textRenderer, label("empty"), centerX, centerY + 24, MUTED);
        } else {
            renderEntry(context, selected);
        }
        super.render(context, mouseX, mouseY, delta);
    }

    private void renderEntry(DrawContext context, WheelNetworking.EntryView entry) {
        int x = detailX + 10;
        int endX = right - 19;
        int centerX = (x + endX) / 2;
        context.drawCenteredTextWithShadow(textRenderer, clipped(entry.label(), endX - x),
                centerX, bodyY + 8, PALE_GOLD);

        int statsY = bodyBottom - 86;
        int wheelTop = bodyY + 21;
        int radius = Math.min(25, (statsY - wheelTop - 8) / 2);
        if (radius >= 8) {
            drawWheel(context, centerX, (wheelTop + statsY) / 2 - 1, radius, entry.stage(), entry.active());
        }
        stat(context, x, endX, statsY, label("reached"), stageText(entry.stage()), GOLD);
        stat(context, x, endX, statsY + 12, label("active"), stageText(entry.active()), PALE_GOLD);
        stat(context, x, endX, statsY + 24, label("resistance"), Text.literal(entry.percent() + "%"), LIGHT);

        boolean complete = entry.stage() >= WheelData.MAX_STAGE;
        int progress = Math.max(0, Math.min(100, entry.progressPercent()));
        Text progressText = entry.progressPercent() < 0 ? Text.literal("—") : Text.literal(progress + "%");
        stat(context, x, endX, statsY + 39, complete ? label("complete") : label("progress"),
                complete ? Text.literal("100%") : progressText, PALE_GOLD);
        int barY = statsY + 50;
        context.fill(x, barY, endX, barY + 4, LINE);
        int filled = complete ? endX - x : (endX - x) * progress / 100;
        if (filled > 0) {
            context.fill(x, barY, x + filled, barY + 4, GOLD);
        }
        context.drawCenteredTextWithShadow(textRenderer, label("adjust"), centerX, bodyBottom - 19, MUTED);
    }

    private void stat(DrawContext context, int x, int endX, int y, Text name, Text value, int color) {
        context.drawText(textRenderer, name, x, y, MUTED, false);
        context.drawText(textRenderer, value, endX - textRenderer.getWidth(value), y, color, false);
    }

    private void drawWheel(DrawContext context, int x, int y, int radius, int reached, int active) {
        int size = 2 * radius - 8;
        RenderSystem.enableBlend();
        context.drawTexture(WHEEL_TEXTURE, x - size / 2, y - size / 2, size, size,
                0.0f, 0.0f, 16, 16, 16, 16);
        RenderSystem.disableBlend();
        for (int i = 0; i < WheelData.MAIN_STAGES; i++) {
            double angle = i * Math.PI / 4.0;
            int px = x + (int) Math.round(radius * Math.sin(angle));
            int py = y - (int) Math.round(radius * Math.cos(angle));
            int stage = i + 1;
            boolean isActive = stage == Math.min(active, WheelData.MAIN_STAGES);
            int color = isActive ? PALE_GOLD : stage <= reached ? GOLD : LINE;
            context.fill(px - 2, py - 2, px + 3, py + 3, color);
            if (isActive) {
                context.drawBorder(px - 4, py - 4, 9, 9, PALE_GOLD);
            }
        }
    }

    private String clipped(String text, int maxWidth) {
        return textRenderer.getWidth(text) <= maxWidth ? text
                : textRenderer.trimToWidth(text, maxWidth - textRenderer.getWidth("…")) + "…";
    }

    private static Text stageText(int stage) {
        return stage >= WheelData.MAX_STAGE ? label("final") : Text.literal(stage + " / " + WheelData.MAX_STAGE);
    }

    private static Text label(String key) {
        return Text.translatable("screen.mahoragas_wheels." + key);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    private final class GoldButton extends ButtonWidget {
        private final boolean listRow;
        private boolean current;

        private GoldButton(int x, int y, int width, Text message, boolean listRow, PressAction action) {
            super(x, y, width, BUTTON_HEIGHT, message, action, DEFAULT_NARRATION_SUPPLIER);
            this.listRow = listRow;
        }

        @Override
        protected void renderButton(DrawContext context, int mouseX, int mouseY, float delta) {
            int x = getX();
            int y = getY();
            boolean highlighted = active && (isHovered() || isFocused());
            context.fill(x, y, x + getWidth(), y + getHeight(),
                    highlighted ? 0xFF3A2E20 : current ? 0xFF2D241A : 0xFF211E20);
            context.drawBorder(x, y, getWidth(), getHeight(), highlighted ? PALE_GOLD : current ? GOLD : LINE);
            int color = active ? LIGHT : 0xFF8D7C63;
            int textY = y + (getHeight() - 8) / 2;
            if (listRow) {
                if (current) {
                    context.fill(x + 1, y + 2, x + 3, y + getHeight() - 2, GOLD);
                }
                context.drawText(textRenderer, clipped(getMessage().getString(), getWidth() - 13),
                        x + 7, textY, color, false);
            } else {
                context.drawCenteredTextWithShadow(textRenderer, getMessage(), x + getWidth() / 2, textY, color);
            }
        }
    }
}
