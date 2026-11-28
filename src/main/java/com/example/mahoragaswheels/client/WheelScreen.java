package com.example.mahoragaswheels.client;

import com.example.mahoragaswheels.WheelNetworking;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.text.Text;

/** Меню выбора этапа адаптации (от 0 до достигнутого максимума по каждой шкале). */
public class WheelScreen extends Screen {
    private static final int ROWS_PER_PAGE = 7;
    private static final int ROW_HEIGHT = 24;

    private List<WheelNetworking.EntryView> entries;
    private int page = 0;

    public WheelScreen(List<WheelNetworking.EntryView> entries) {
        super(Text.literal("Колесо Махораги"));
        this.entries = entries;
    }

    /** Новые данные от сервера. */
    public void update(List<WheelNetworking.EntryView> newEntries) {
        this.entries = newEntries;
        rebuild();
    }

    private void rebuild() {
        this.clearChildren();
        this.init();
    }

    private int pageCount() {
        return Math.max(1, (entries.size() + ROWS_PER_PAGE - 1) / ROWS_PER_PAGE);
    }

    private int left() {
        return this.width / 2 - 150;
    }

    private int top() {
        return this.height / 2 - 85;
    }

    @Override
    protected void init() {
        page = Math.max(0, Math.min(page, pageCount() - 1));
        int left = left();
        int top = top();
        int firstIndex = page * ROWS_PER_PAGE;
        int rows = Math.min(ROWS_PER_PAGE, Math.max(0, entries.size() - firstIndex));

        for (int i = 0; i < rows; i++) {
            WheelNetworking.EntryView e = entries.get(firstIndex + i);
            int y = top + i * ROW_HEIGHT;

            ButtonWidget minus = ButtonWidget.builder(Text.literal("-"), b -> send(e.key(), e.active() - 1))
                    .dimensions(left + 256, y, 20, 20).build();
            minus.active = e.active() > 0;
            ButtonWidget plus = ButtonWidget.builder(Text.literal("+"), b -> send(e.key(), e.active() + 1))
                    .dimensions(left + 280, y, 20, 20).build();
            plus.active = e.active() < e.stage();
            this.addDrawableChild(minus);
            this.addDrawableChild(plus);
        }

        int by = top + ROWS_PER_PAGE * ROW_HEIGHT + 10;
        ButtonWidget prev = ButtonWidget.builder(Text.literal("<"), b -> {
            page--;
            rebuild();
        }).dimensions(left, by, 20, 20).build();
        prev.active = page > 0;
        ButtonWidget next = ButtonWidget.builder(Text.literal(">"), b -> {
            page++;
            rebuild();
        }).dimensions(left + 280, by, 20, 20).build();
        next.active = page < pageCount() - 1;
        this.addDrawableChild(prev);
        this.addDrawableChild(next);
        this.addDrawableChild(ButtonWidget.builder(Text.literal("Закрыть"), b -> this.close())
                .dimensions(this.width / 2 - 50, by, 100, 20).build());
    }

    private void send(String key, int target) {
        PacketByteBuf buf = PacketByteBufs.create();
        buf.writeString(key);
        buf.writeVarInt(target);
        ClientPlayNetworking.send(WheelNetworking.SET_STAGE, buf);
    }

    private static String stageName(int stage) {
        return stage >= 9 ? "финал" : String.valueOf(stage);
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        this.renderBackground(context);
        int left = left();
        int top = top();

        context.drawCenteredTextWithShadow(this.textRenderer, this.title, this.width / 2, top - 30, 0xFFFFFF);
        context.drawCenteredTextWithShadow(this.textRenderer,
                Text.literal("Выбери этап: от 0 до достигнутого"), this.width / 2, top - 16, 0xAAAAAA);

        if (entries.isEmpty()) {
            context.drawCenteredTextWithShadow(this.textRenderer,
                    Text.literal("Адаптаций пока нет"), this.width / 2, top + 20, 0xAAAAAA);
        }

        int firstIndex = page * ROWS_PER_PAGE;
        int rows = Math.min(ROWS_PER_PAGE, Math.max(0, entries.size() - firstIndex));
        for (int i = 0; i < rows; i++) {
            WheelNetworking.EntryView e = entries.get(firstIndex + i);
            String text = e.label() + ": этап " + stageName(e.active())
                    + " (макс. " + stageName(e.stage()) + "), " + e.percent() + "%";
            int color = e.active() < e.stage() ? 0xFFDD55 : 0xFFFFFF;
            context.drawTextWithShadow(this.textRenderer, this.textRenderer.trimToWidth(text, 248),
                    left, top + i * ROW_HEIGHT + 6, color);
        }

        int by = top + ROWS_PER_PAGE * ROW_HEIGHT + 10;
        context.drawCenteredTextWithShadow(this.textRenderer,
                Text.literal((page + 1) + "/" + pageCount()), this.width / 2, by + 26, 0xAAAAAA);

        super.render(context, mouseX, mouseY, delta);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
