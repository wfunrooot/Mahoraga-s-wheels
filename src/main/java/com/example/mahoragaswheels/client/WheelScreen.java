package com.example.mahoragaswheels.client;

import com.example.mahoragaswheels.DamageCategory;
import com.example.mahoragaswheels.MahoragasWheels;
import com.example.mahoragaswheels.WheelData;
import com.example.mahoragaswheels.WheelNetworking;
import com.example.mahoragaswheels.boss.CompanionAdaptation;
import com.mojang.blaze3d.systems.RenderSystem;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

public class WheelScreen extends Screen {
    private static final Identifier WHEEL_TEXTURE =
            new Identifier(MahoragasWheels.MOD_ID, "textures/item/mahoraga_wheel.png");
    private static final int GOLD = 0xFFD5A550;
    private static final int PALE_GOLD = 0xFFFFDF9B;
    private static final int FINAL_GOLD = 0xFFFFC45B;
    private static final int FINAL_LIGHT = 0xFFFFE9AD;
    private static final int INK = 0xFF101014;
    private static final int PANEL = 0xFF18171C;
    private static final int LINE = 0xFF55442C;
    private static final int LIGHT = 0xFFF3E9D7;
    private static final int MUTED = 0xFFBCAD95;
    private static final int BUTTON_HEIGHT = 17;
    private static final int CHECKLIST_ROW_HEIGHT = 21;

    private List<WheelNetworking.EntryView> entries;
    private List<WheelNetworking.EntryView> companionEntries = List.of();
    private CompanionAdaptation.View companionView;
    private boolean companionTab;
    private int wheelIndex, companionIndex;
    private List<PendingBranch> pendingBranches;
    private final List<GoldButton> rows = new ArrayList<>();
    private int selectedIndex;
    private int page;
    private int rowsPerPage;
    private int left, top, right, bottom;
    private int listX, listWidth, detailX, bodyY, bodyBottom;
    private GoldButton previous, next, decrease, increase;
    private boolean showChecklist;
    private int checklistPage;
    private int checklistColumns, checklistRows;
    private GoldButton checklistToggle, checklistPrevious, checklistNext;
    private GoldButton wheelTabButton, companionTabButton, smaller, larger;

    public WheelScreen(List<WheelNetworking.EntryView> entries) {
        super(label("title"));
        this.entries = entries;
        this.pendingBranches = pendingFixedBranches(entries);
    }

    public void update(List<WheelNetworking.EntryView> newEntries) {
        int oldIndex = companionTab ? wheelIndex : selectedIndex;
        WheelNetworking.EntryView selected = oldIndex < entries.size() ? entries.get(oldIndex) : null;
        entries = newEntries;
        pendingBranches = pendingFixedBranches(newEntries);
        int updatedIndex = Math.min(oldIndex, Math.max(0, entries.size() - 1));
        if (selected != null) {
            for (int i = 0; i < entries.size(); i++) {
                if (entries.get(i).key().equals(selected.key())) {
                    updatedIndex = i;
                    break;
                }
            }
        }
        if (companionTab) {
            wheelIndex = updatedIndex;
            return;
        }
        selectedIndex = updatedIndex;
        if (rowsPerPage > 0) {
            page = selectedIndex / rowsPerPage;
            refreshButtons();
        }
    }

    public void updateCompanion(CompanionAdaptation.View view) {
        companionView = view;
        companionEntries = view.entries().stream().map(entry -> {
            String key = entry.branch().name().toLowerCase(Locale.ROOT);
            return new WheelNetworking.EntryView(key, label("companion.branch." + key).getString(),
                    entry.reached(), entry.active(), entry.resistance(), entry.progress());
        }).toList();
        companionIndex = Math.min(companionIndex, Math.max(0, companionEntries.size() - 1));
        if (companionTab) {
            selectedIndex = Math.min(selectedIndex, Math.max(0, companionEntries.size() - 1));
            page = selectedIndex / rowsPerPage;
            refreshButtons();
        }
    }

    private List<WheelNetworking.EntryView> visibleEntries() {
        return companionTab ? companionEntries : entries;
    }

    private void selectTab(boolean useCompanion) {
        if (useCompanion == companionTab) {
            return;
        }
        if (companionTab) {
            companionIndex = selectedIndex;
        } else {
            wheelIndex = selectedIndex;
        }
        companionTab = useCompanion;
        selectedIndex = useCompanion ? companionIndex : wheelIndex;
        page = selectedIndex / rowsPerPage;
        if (useCompanion && ClientPlayNetworking.canSend(CompanionAdaptation.REQUEST)) {
            ClientPlayNetworking.send(CompanionAdaptation.REQUEST, PacketByteBufs.create());
        }
        refreshButtons();
    }

    @Override
    protected void init() {
        int panelWidth = Math.min(width - 12, 524);
        int panelHeight = Math.min(height - 12, 262);
        left = (width - panelWidth) / 2;
        top = (height - panelHeight) / 2;
        right = left + panelWidth;
        bottom = top + panelHeight;

        listX = left + 9;
        listWidth = panelWidth < 400 ? panelWidth * 46 / 100 : panelWidth / 2;
        detailX = listX + listWidth + 7;
        bodyY = top + 31;
        bodyBottom = bottom - 30;
        checklistColumns = panelWidth >= 420 ? 2 : 1;
        checklistRows = Math.max(1, (bodyBottom - bodyY - 61) / CHECKLIST_ROW_HEIGHT);
        int rowHeight = listWidth >= 195 ? 23 : 31;
        rowsPerPage = Math.max(1, (bodyBottom - bodyY - 45) / (rowHeight + 2));
        page = selectedIndex / rowsPerPage;
        int tabWidth = Math.min(115, (panelWidth - 24) / 2);
        int centerX = (left + right) / 2;
        wheelTabButton = addDrawableChild(new GoldButton(centerX - tabWidth - 3, top + 5, tabWidth, BUTTON_HEIGHT,
                label("tab_wheel"), false, button -> selectTab(false)));
        companionTabButton = addDrawableChild(new GoldButton(centerX + 3, top + 5, tabWidth, BUTTON_HEIGHT,
                label("tab_companion"), false, button -> selectTab(true)));

        rows.clear();
        for (int i = 0; i < rowsPerPage; i++) {
            int row = i;
            rows.add(addDrawableChild(new GoldButton(listX + 5, bodyY + 22 + i * (rowHeight + 2),
                    listWidth - 10, rowHeight, Text.empty(), true, button -> {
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
        checklistPrevious = button(left + 15, pagerY, 19, Text.literal("<"), "previous", () -> changeChecklistPage(-1));
        checklistNext = button(right - 34, pagerY, 19, Text.literal(">"), "next", () -> changeChecklistPage(1));
        checklistToggle = addDrawableChild(new GoldButton(left + 9, bottom - 23,
                Math.min(164, panelWidth - 99), BUTTON_HEIGHT, Text.empty(), false, button -> {
                    showChecklist = !showChecklist;
                    refreshButtons();
                }));
        smaller = button(left + 9, bottom - 23, 19, Text.literal("-"), "companion.smaller",
                () -> changeHeight(-CompanionAdaptation.HEIGHT_STEP));
        larger = button(left + 119, bottom - 23, 19, Text.literal("+"), "companion.larger",
                () -> changeHeight(CompanionAdaptation.HEIGHT_STEP));
        addDrawableChild(new GoldButton(right - 81, bottom - 23, 72, BUTTON_HEIGHT,
                label("close"), false, button -> close()));
        refreshButtons();
    }

    private GoldButton button(int x, int y, int width, Text text, String hint, Runnable action) {
        GoldButton button = new GoldButton(x, y, width, BUTTON_HEIGHT, text, false, ignored -> action.run());
        button.setTooltip(Tooltip.of(label(hint)));
        return addDrawableChild(button);
    }

    private void selectPage(int target) {
        page = target;
        selectedIndex = page * rowsPerPage;
        refreshButtons();
    }

    private int pageCount() {
        return Math.max(1, (visibleEntries().size() + rowsPerPage - 1) / rowsPerPage);
    }

    private WheelNetworking.EntryView selectedEntry() {
        List<WheelNetworking.EntryView> visible = visibleEntries();
        return visible.isEmpty() ? null : visible.get(selectedIndex);
    }

    private void refreshButtons() {
        List<WheelNetworking.EntryView> visible = visibleEntries();
        boolean checklist = showChecklist && !companionTab;
        wheelTabButton.current = !companionTab;
        companionTabButton.current = companionTab;
        for (int i = 0; i < rows.size(); i++) {
            GoldButton row = rows.get(i);
            int index = page * rowsPerPage + i;
            row.active = row.visible = !checklist && index < visible.size();
            row.current = index == selectedIndex;
            if (row.visible) {
                row.showEntry(visible.get(index));
            }
        }
        previous.visible = next.visible = !checklist && pageCount() > 1;
        previous.active = previous.visible && page > 0;
        next.active = next.visible && page < pageCount() - 1;
        WheelNetworking.EntryView selected = selectedEntry();
        decrease.visible = increase.visible = !checklist && selected != null;
        decrease.active = decrease.visible && selected.active() > 0;
        increase.active = increase.visible && selected.active() < selected.stage();
        checklistPage = Math.min(checklistPage, checklistPageCount() - 1);
        checklistPrevious.visible = checklistNext.visible = checklist && checklistPageCount() > 1;
        checklistPrevious.active = checklistPrevious.visible && checklistPage > 0;
        checklistNext.active = checklistNext.visible && checklistPage < checklistPageCount() - 1;
        int total = DamageCategory.fixedCategories().size();
        checklistToggle.setMessage(showChecklist ? label("checklist.back")
                : label("checklist.count", total - pendingBranches.size(), total));
        checklistToggle.setTooltip(showChecklist ? null : Tooltip.of(label("checklist.open")));
        checklistToggle.active = checklistToggle.visible = !companionTab;
        smaller.visible = larger.visible = companionTab && companionView != null && companionView.unlocked();
        smaller.active = smaller.visible && companionView.height() > CompanionAdaptation.MIN_HEIGHT;
        larger.active = larger.visible && companionView.height() < CompanionAdaptation.MAX_HEIGHT;
    }

    private void changeChecklistPage(int step) {
        checklistPage = Math.max(0, Math.min(checklistPage + step, checklistPageCount() - 1));
        refreshButtons();
    }

    private int checklistPageCount() {
        int pageSize = checklistColumns * checklistRows;
        return Math.max(1, (pendingBranches.size() + pageSize - 1) / pageSize);
    }

    static List<PendingBranch> pendingFixedBranches(List<WheelNetworking.EntryView> entries) {
        Map<String, Integer> stages = new HashMap<>();
        for (WheelNetworking.EntryView entry : entries) {
            stages.merge(entry.key(), Math.max(0, entry.stage()), Math::max);
        }
        return DamageCategory.fixedCategories().stream()
                .map(category -> new PendingBranch(category, stages.getOrDefault(category.id, 0)))
                .filter(branch -> branch.stage() < WheelData.MAX_STAGE)
                .toList();
    }

    record PendingBranch(DamageCategory category, int stage) {}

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
        if (companionTab) {
            if (ClientPlayNetworking.canSend(CompanionAdaptation.STAGE)) {
                buf.writeByte(companionView.entries().get(selectedIndex).branch().ordinal()).writeByte(target);
                ClientPlayNetworking.send(CompanionAdaptation.STAGE, buf);
            }
            return;
        }
        buf.writeString(selected.key());
        buf.writeVarInt(target);
        ClientPlayNetworking.send(WheelNetworking.SET_STAGE, buf);
    }

    private void changeHeight(int step) {
        if (companionView != null && companionView.unlocked()
                && ClientPlayNetworking.canSend(CompanionAdaptation.HEIGHT)) {
            int height = companionView.height() + step;
            if (CompanionAdaptation.validHeight(height)) {
                var buf = PacketByteBufs.create();
                buf.writeByte(height);
                ClientPlayNetworking.send(CompanionAdaptation.HEIGHT, buf);
            }
        }
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        renderBackground(context);
        context.fill(left + 3, top + 4, right + 3, bottom + 4, 0x98000000);
        context.fill(left, top, right, bottom, INK);
        context.drawBorder(left, top, right - left, bottom - top, LINE);
        context.fill(left + 1, top + 1, right - 1, top + 26, 0xFF252019);
        context.fill(left + 9, top + 25, right - 9, top + 26, GOLD);
        if (showChecklist && !companionTab) {
            renderChecklist(context);
        } else {
            renderAdaptations(context);
        }
        if (smaller.visible) {
            Text heightLabel = label("companion.height", Double.toString(companionView.height() / 10.0));
            context.drawCenteredTextWithShadow(textRenderer, heightLabel, left + 74, bottom - 18, PALE_GOLD);
        }
        super.render(context, mouseX, mouseY, delta);
    }

    private void renderAdaptations(DrawContext context) {
        context.fill(listX, bodyY, listX + listWidth, bodyBottom, PANEL);
        context.fill(detailX, bodyY, right - 9, bodyBottom, PANEL);
        boolean noSpace = companionTab && companionView != null && companionView.blocked();
        context.drawText(textRenderer, label(noSpace ? "companion.no_space" : "sources"), listX + 8, bodyY + 8,
                noSpace ? FINAL_GOLD : GOLD, false);
        if (pageCount() > 1) {
            context.drawCenteredTextWithShadow(textRenderer, (page + 1) + " / " + pageCount(),
                    listX + listWidth / 2, bodyBottom - 17, MUTED);
        }
        WheelNetworking.EntryView selected = selectedEntry();
        if (selected == null) {
            int centerX = (detailX + right - 9) / 2;
            int centerY = (bodyY + bodyBottom) / 2;
            drawWheel(context, centerX, centerY - 12, 28, 0, -1);
            Text message = !companionTab ? label("empty") : companionView != null ? label("companion.locked")
                    : ClientPlayNetworking.canSend(CompanionAdaptation.REQUEST) ? label("companion.loading")
                    : label("companion.unavailable");
            List<OrderedText> lines = textRenderer.wrapLines(message, right - 23 - detailX);
            for (int i = 0; i < lines.size(); i++) {
                context.drawCenteredTextWithShadow(textRenderer, lines.get(i), centerX,
                        centerY + 27 + i * textRenderer.fontHeight, MUTED);
            }
        } else {
            renderEntry(context, selected);
        }
    }

    private void renderChecklist(DrawContext context) {
        int x = left + 18;
        int endX = right - 18;
        int centerX = (left + right) / 2;
        int total = DamageCategory.fixedCategories().size();
        int completed = total - pendingBranches.size();

        context.fill(left + 9, bodyY, right - 9, bodyBottom, PANEL);
        stat(context, x, endX, bodyY + 9, label("checklist.title"),
                Text.literal(completed + " / " + total), PALE_GOLD);
        context.fill(x, bodyY + 22, endX, bodyY + 26, LINE);
        if (completed > 0) {
            int fill = (endX - x) * completed / total;
            context.fill(x, bodyY + 22, x + fill, bodyY + 26, completed == total ? FINAL_LIGHT : GOLD);
        }
        if (pendingBranches.isEmpty()) {
            context.drawCenteredTextWithShadow(textRenderer, label("checklist.complete"),
                    centerX, (bodyY + bodyBottom) / 2, FINAL_LIGHT);
            return;
        }

        int gap = 8;
        int columnWidth = (endX - x - gap * (checklistColumns - 1)) / checklistColumns;
        int pageSize = checklistColumns * checklistRows;
        int first = checklistPage * pageSize;
        for (int i = first; i < Math.min(first + pageSize, pendingBranches.size()); i++) {
            PendingBranch branch = pendingBranches.get(i);
            int cell = i - first;
            int rowX = x + (cell / checklistRows) * (columnWidth + gap);
            int rowY = bodyY + 33 + (cell % checklistRows) * CHECKLIST_ROW_HEIGHT;
            context.fill(rowX, rowY, rowX + columnWidth, rowY + CHECKLIST_ROW_HEIGHT - 3, 0xFF211E20);
            context.drawBorder(rowX, rowY, columnWidth, CHECKLIST_ROW_HEIGHT - 3, LINE);
            stat(context, rowX + 7, rowX + columnWidth - 7, rowY + 5,
                    label("checklist.category." + branch.category().id), stageText(branch.stage()),
                    branch.stage() == 0 ? MUTED : PALE_GOLD);
        }
        if (checklistPageCount() > 1) {
            context.drawCenteredTextWithShadow(textRenderer, (checklistPage + 1) + " / " + checklistPageCount(),
                    centerX, bodyBottom - 17, MUTED);
        }
    }

    private void renderEntry(DrawContext context, WheelNetworking.EntryView entry) {
        int x = detailX + 10;
        int endX = right - 19;
        int centerX = (x + endX) / 2;
        List<OrderedText> titleLines = textRenderer.wrapLines(Text.literal(entry.label()), endX - x);
        int titleLineCount = Math.min(2, titleLines.size());
        for (int i = 0; i < titleLineCount; i++) {
            context.drawCenteredTextWithShadow(textRenderer, titleLines.get(i), centerX,
                    bodyY + 8 + i * textRenderer.fontHeight, PALE_GOLD);
        }

        int statsY = bodyBottom - 86;
        int wheelTop = bodyY + 13 + titleLineCount * textRenderer.fontHeight;
        int radius = Math.min(36, (statsY - wheelTop - 18) / 2);
        if (radius >= 12) {
            drawWheel(context, centerX, (wheelTop + statsY) / 2 - 2, radius, entry.stage(), entry.active());
        }
        boolean finalReached = entry.stage() >= WheelData.MAX_STAGE;
        boolean finalActive = entry.active() >= WheelData.MAX_STAGE;
        stat(context, x, endX, statsY, label("reached"), stageText(entry.stage()), finalReached ? FINAL_GOLD : GOLD);
        stat(context, x, endX, statsY + 12, label("active"), stageText(entry.active()), finalActive ? FINAL_LIGHT : PALE_GOLD);
        stat(context, x, endX, statsY + 24, label("resistance"), Text.literal(entry.percent() + "%"), LIGHT);

        if (finalReached) {
            int y = statsY + 36;
            context.fill(x, y, endX, y + 20, finalActive ? 0xFF67451F : 0xFF33271B);
            context.drawBorder(x, y, endX - x, 20, finalActive ? FINAL_LIGHT : FINAL_GOLD);
            context.drawCenteredTextWithShadow(textRenderer, label(finalActive ? "final_active" : "final_unlocked"),
                    centerX, y + 6, finalActive ? FINAL_LIGHT : FINAL_GOLD);
        } else {
            drawProgress(context, entry, x, endX, statsY + 39);
        }
        context.drawCenteredTextWithShadow(textRenderer, label("adjust"), centerX, bodyBottom - 19, MUTED);
    }

    private void drawProgress(DrawContext context, WheelNetworking.EntryView entry, int x, int endX, int y) {
        int progress = Math.max(0, Math.min(100, entry.progressPercent()));
        Text progressText = entry.progressPercent() < 0 ? Text.literal("—") : Text.literal(progress + "%");
        Text caption = label("progress");
        if (textRenderer.getWidth(caption) + textRenderer.getWidth(progressText) + 6 > endX - x) {
            caption = label("progress_short");
        }
        stat(context, x, endX, y, caption, progressText, PALE_GOLD);
        int barY = y + 11;
        context.fill(x, barY, endX, barY + 4, LINE);
        int filled = (endX - x) * progress / 100;
        if (filled > 0) {
            context.fill(x, barY, x + filled, barY + 4, GOLD);
        }
    }

    private void stat(DrawContext context, int x, int endX, int y, Text name, Text value, int color) {
        context.drawText(textRenderer, name, x, y, MUTED, false);
        context.drawText(textRenderer, value, endX - textRenderer.getWidth(value), y, color, false);
    }

    private void drawWheel(DrawContext context, int x, int y, int radius, int reached, int active) {
        int size = 2 * radius - 15;
        RenderSystem.enableBlend();
        context.drawTexture(WHEEL_TEXTURE, x - size / 2, y - size / 2, size, size,
                0.0f, 0.0f, 16, 16, 16, 16);
        RenderSystem.disableBlend();
        // Stage 8 completes the turn. Stage 9 uses the same slot with its own styling.
        int activeSlot = active >= WheelData.MAIN_STAGES ? 0 : active;
        int topStage = activeSlot == 0 ? active : reached >= WheelData.MAIN_STAGES ? reached : 0;
        for (int slot = 0; slot < WheelData.MAIN_STAGES; slot++) {
            double angle = slot * Math.PI * 2 / WheelData.MAIN_STAGES;
            int px = x + (int) Math.round(radius * Math.sin(angle));
            int py = y - (int) Math.round(radius * Math.cos(angle));
            int stage = slot == 0 ? topStage : slot;
            drawStageMarker(context, px, py, stage, slot == activeSlot, stage <= reached);
        }
    }

    private void drawStageMarker(DrawContext context, int x, int y, int stage, boolean active, boolean reached) {
        boolean finale = stage >= WheelData.MAX_STAGE;
        int color = finale ? FINAL_GOLD : active ? PALE_GOLD : reached ? GOLD : MUTED;
        if (finale) {
            int glow = active ? FINAL_LIGHT : FINAL_GOLD;
            context.fill(x - 8, y - 1, x + 9, y + 2, glow);
            context.fill(x - 1, y - 8, x + 2, y + 9, glow);
        }
        context.fill(x - 5, y - 6, x + 6, y + 7, active ? color : INK);
        context.drawBorder(x - 5, y - 6, 11, 13, reached ? color : LINE);
        String number = Integer.toString(stage);
        context.drawText(textRenderer, number, x - textRenderer.getWidth(number) / 2,
                y - 4, active ? INK : color, false);
    }

    private static Text stageText(int stage) {
        return stage >= WheelData.MAX_STAGE ? label("final") : Text.literal(stage + " / " + WheelData.MAX_STAGE);
    }

    private static Text label(String key, Object... args) {
        return Text.translatable("screen.mahoragas_wheels." + key, args);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }

    private final class GoldButton extends ButtonWidget {
        private final boolean listRow;
        private boolean current;
        private boolean finalReached;
        private boolean finalActive;
        private List<OrderedText> nameLines = List.of();

        private GoldButton(int x, int y, int width, int height, Text message, boolean listRow, PressAction action) {
            super(x, y, width, height, message, action, DEFAULT_NARRATION_SUPPLIER);
            this.listRow = listRow;
        }

        private void showEntry(WheelNetworking.EntryView entry) {
            finalReached = entry.stage() >= WheelData.MAX_STAGE;
            finalActive = entry.active() >= WheelData.MAX_STAGE;
            Text name = Text.literal(entry.label());
            setMessage(name);
            List<OrderedText> wrapped = textRenderer.wrapLines(name, getWidth() - (finalReached ? 24 : 13));
            int visibleLines = Math.min(wrapped.size(), Math.max(1, (getHeight() - 2) / textRenderer.fontHeight));
            nameLines = wrapped.subList(0, visibleLines);
            setTooltip(wrapped.size() > visibleLines ? Tooltip.of(name) : null);
        }

        @Override
        protected void renderButton(DrawContext context, int mouseX, int mouseY, float delta) {
            int x = getX();
            int y = getY();
            boolean highlighted = active && (isHovered() || isFocused());
            int background = highlighted ? 0xFF3A2E20 : current ? 0xFF2D241A : 0xFF211E20;
            int border = highlighted ? PALE_GOLD : current ? GOLD : LINE;
            if (finalReached) {
                border = finalActive ? FINAL_LIGHT : FINAL_GOLD;
            }
            context.fill(x, y, x + getWidth(), y + getHeight(), background);
            context.drawBorder(x, y, getWidth(), getHeight(), border);
            int color = active ? LIGHT : 0xFF8D7C63;
            int textY = y + (getHeight() - 8) / 2;
            if (listRow) {
                if (current) {
                    context.fill(x + 1, y + 2, x + 3, y + getHeight() - 2, GOLD);
                }
                int nameY = y + (getHeight() - nameLines.size() * textRenderer.fontHeight) / 2 + 1;
                for (int i = 0; i < nameLines.size(); i++) {
                    context.drawText(textRenderer, nameLines.get(i), x + 7,
                            nameY + i * textRenderer.fontHeight, color, false);
                }
                if (finalReached) {
                    int dx = x + getWidth() - 9;
                    int dy = y + getHeight() / 2;
                    context.fill(dx - 1, dy - 3, dx + 2, dy + 4, border);
                    context.fill(dx - 3, dy - 1, dx + 4, dy + 2, border);
                }
            } else {
                context.drawCenteredTextWithShadow(textRenderer, getMessage(), x + getWidth() / 2, textY, color);
            }
        }
    }
}
