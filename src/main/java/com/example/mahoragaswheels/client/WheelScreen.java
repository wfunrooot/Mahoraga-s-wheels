package com.example.mahoragaswheels.client;

import com.example.mahoragaswheels.WheelPacket;
import com.example.mahoragaswheels.DamageCategory;
import com.example.mahoragaswheels.MahoragasWheels;
import com.example.mahoragaswheels.WheelData;
import com.example.mahoragaswheels.WheelNetworking;
import com.example.mahoragaswheels.boss.CompanionAdaptation;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;

public class WheelScreen extends Screen {
    private static final Identifier WHEEL_TEXTURE =
            Identifier.fromNamespaceAndPath(MahoragasWheels.MOD_ID, "textures/item/mahoraga_wheel.png");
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
            ClientPlayNetworking.send(WheelPacket.finish(CompanionAdaptation.REQUEST, WheelPacket.buffer()));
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
        wheelTabButton = addRenderableWidget(new GoldButton(centerX - tabWidth - 3, top + 5, tabWidth, BUTTON_HEIGHT,
                label("tab_wheel"), false, button -> selectTab(false)));
        companionTabButton = addRenderableWidget(new GoldButton(centerX + 3, top + 5, tabWidth, BUTTON_HEIGHT,
                label("tab_companion"), false, button -> selectTab(true)));

        rows.clear();
        for (int i = 0; i < rowsPerPage; i++) {
            int row = i;
            rows.add(addRenderableWidget(new GoldButton(listX + 5, bodyY + 22 + i * (rowHeight + 2),
                    listWidth - 10, rowHeight, Component.empty(), true, button -> {
                        selectedIndex = page * rowsPerPage + row;
                        refreshButtons();
                    })));
        }

        int pagerY = bodyBottom - BUTTON_HEIGHT - 5;
        previous = button(listX + 5, pagerY, 19, Component.literal("<"), "previous", () -> selectPage(page - 1));
        next = button(listX + listWidth - 24, pagerY, 19, Component.literal(">"), "next", () -> selectPage(page + 1));
        int stageY = bodyBottom - BUTTON_HEIGHT - 6;
        decrease = button(detailX + 10, stageY, 22, Component.literal("-"), "decrease", () -> changeStage(-1));
        increase = button(right - 41, stageY, 22, Component.literal("+"), "increase", () -> changeStage(1));
        checklistPrevious = button(left + 15, pagerY, 19, Component.literal("<"), "previous", () -> changeChecklistPage(-1));
        checklistNext = button(right - 34, pagerY, 19, Component.literal(">"), "next", () -> changeChecklistPage(1));
        checklistToggle = addRenderableWidget(new GoldButton(left + 9, bottom - 23,
                Math.min(164, panelWidth - 99), BUTTON_HEIGHT, Component.empty(), false, button -> {
                    showChecklist = !showChecklist;
                    refreshButtons();
                }));
        smaller = button(left + 9, bottom - 23, 19, Component.literal("-"), "companion.smaller",
                () -> changeHeight(-CompanionAdaptation.HEIGHT_STEP));
        larger = button(left + 119, bottom - 23, 19, Component.literal("+"), "companion.larger",
                () -> changeHeight(CompanionAdaptation.HEIGHT_STEP));
        addRenderableWidget(new GoldButton(right - 81, bottom - 23, 72, BUTTON_HEIGHT,
                label("close"), false, button -> onClose()));
        refreshButtons();
    }

    private GoldButton button(int x, int y, int width, Component text, String hint, Runnable action) {
        GoldButton button = new GoldButton(x, y, width, BUTTON_HEIGHT, text, false, ignored -> action.run());
        button.setTooltip(Tooltip.create(label(hint)));
        return addRenderableWidget(button);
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
            row.setVisible(!checklist && index < visible.size());
            row.active = row.isVisible();
            row.current = index == selectedIndex;
            if (row.isVisible()) {
                row.showEntry(visible.get(index));
            }
        }
        previous.setVisible(!checklist && pageCount() > 1);
        next.setVisible(previous.isVisible());
        previous.active = previous.isVisible() && page > 0;
        next.active = next.isVisible() && page < pageCount() - 1;
        WheelNetworking.EntryView selected = selectedEntry();
        decrease.setVisible(!checklist && selected != null);
        increase.setVisible(decrease.isVisible());
        decrease.active = decrease.isVisible() && selected.active() > 0;
        increase.active = increase.isVisible() && selected.active() < selected.stage();
        checklistPage = Math.min(checklistPage, checklistPageCount() - 1);
        checklistPrevious.setVisible(checklist && checklistPageCount() > 1);
        checklistNext.setVisible(checklistPrevious.isVisible());
        checklistPrevious.active = checklistPrevious.isVisible() && checklistPage > 0;
        checklistNext.active = checklistNext.isVisible() && checklistPage < checklistPageCount() - 1;
        int total = DamageCategory.fixedCategories().size();
        checklistToggle.setMessage(showChecklist ? label("checklist.back")
                : label("checklist.count", total - pendingBranches.size(), total));
        checklistToggle.setTooltip(showChecklist ? null : Tooltip.create(label("checklist.open")));
        checklistToggle.setVisible(!companionTab);
        checklistToggle.active = checklistToggle.isVisible();
        smaller.setVisible(companionTab && companionView != null && companionView.unlocked());
        larger.setVisible(smaller.isVisible());
        smaller.active = smaller.isVisible() && companionView.height() > CompanionAdaptation.MIN_HEIGHT;
        larger.active = larger.isVisible() && companionView.height() < CompanionAdaptation.MAX_HEIGHT;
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
        FriendlyByteBuf buf = WheelPacket.buffer();
        if (companionTab) {
            if (ClientPlayNetworking.canSend(CompanionAdaptation.STAGE)) {
                buf.writeByte(companionView.entries().get(selectedIndex).branch().ordinal()).writeByte(target);
                ClientPlayNetworking.send(WheelPacket.finish(CompanionAdaptation.STAGE, buf));
            }
            return;
        }
        buf.writeUtf(selected.key());
        buf.writeVarInt(target);
        ClientPlayNetworking.send(WheelPacket.finish(WheelNetworking.SET_STAGE, buf));
    }

    private void changeHeight(int step) {
        if (companionView != null && companionView.unlocked()
                && ClientPlayNetworking.canSend(CompanionAdaptation.HEIGHT)) {
            int height = companionView.height() + step;
            if (CompanionAdaptation.validHeight(height)) {
                var buf = WheelPacket.buffer();
                buf.writeByte(height);
                ClientPlayNetworking.send(WheelPacket.finish(CompanionAdaptation.HEIGHT, buf));
            }
        }
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor context) {
        context.fill(left + 3, top + 4, right + 3, bottom + 4, 0x98000000);
        context.fill(left, top, right, bottom, INK);
        context.outline(left, top, right - left, bottom - top, LINE);
        context.fill(left + 1, top + 1, right - 1, top + 26, 0xFF252019);
        context.fill(left + 9, top + 25, right - 9, top + 26, GOLD);
        if (showChecklist && !companionTab) {
            renderChecklist(context);
        } else {
            renderAdaptations(context);
        }
        if (smaller.isVisible()) {
            Component heightLabel = label("companion.height", Double.toString(companionView.height() / 10.0));
            context.centeredText(font, heightLabel, left + 74, bottom - 18, PALE_GOLD);
        }
        super.extractRenderState(context);
    }

    private void renderAdaptations(GuiGraphicsExtractor context) {
        context.fill(listX, bodyY, listX + listWidth, bodyBottom, PANEL);
        context.fill(detailX, bodyY, right - 9, bodyBottom, PANEL);
        boolean noSpace = companionTab && companionView != null && companionView.blocked();
        context.text(font, label(noSpace ? "companion.no_space" : "sources"), listX + 8, bodyY + 8,
                noSpace ? FINAL_GOLD : GOLD, false);
        if (pageCount() > 1) {
            context.centeredText(font, (page + 1) + " / " + pageCount(),
                    listX + listWidth / 2, bodyBottom - 17, MUTED);
        }
        WheelNetworking.EntryView selected = selectedEntry();
        if (selected == null) {
            int centerX = (detailX + right - 9) / 2;
            int centerY = (bodyY + bodyBottom) / 2;
            drawWheel(context, centerX, centerY - 12, 28, 0, -1);
            Component message = !companionTab ? label("empty") : companionView != null ? label("companion.locked")
                    : ClientPlayNetworking.canSend(CompanionAdaptation.REQUEST) ? label("companion.loading")
                    : label("companion.unavailable");
            List<FormattedCharSequence> lines = font.split(message, right - 23 - detailX);
            for (int i = 0; i < lines.size(); i++) {
                context.centeredText(font, lines.get(i), centerX,
                        centerY + 27 + i * font.lineHeight, MUTED);
            }
        } else {
            renderEntry(context, selected);
        }
    }

    private void renderChecklist(GuiGraphicsExtractor context) {
        int x = left + 18;
        int endX = right - 18;
        int centerX = (left + right) / 2;
        int total = DamageCategory.fixedCategories().size();
        int completed = total - pendingBranches.size();

        context.fill(left + 9, bodyY, right - 9, bodyBottom, PANEL);
        stat(context, x, endX, bodyY + 9, label("checklist.title"),
                Component.literal(completed + " / " + total), PALE_GOLD);
        context.fill(x, bodyY + 22, endX, bodyY + 26, LINE);
        if (completed > 0) {
            int fill = (endX - x) * completed / total;
            context.fill(x, bodyY + 22, x + fill, bodyY + 26, completed == total ? FINAL_LIGHT : GOLD);
        }
        if (pendingBranches.isEmpty()) {
            context.centeredText(font, label("checklist.complete"),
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
            context.outline(rowX, rowY, columnWidth, CHECKLIST_ROW_HEIGHT - 3, LINE);
            stat(context, rowX + 7, rowX + columnWidth - 7, rowY + 5,
                    label("checklist.category." + branch.category().id), stageText(branch.stage()),
                    branch.stage() == 0 ? MUTED : PALE_GOLD);
        }
        if (checklistPageCount() > 1) {
            context.centeredText(font, (checklistPage + 1) + " / " + checklistPageCount(),
                    centerX, bodyBottom - 17, MUTED);
        }
    }

    private void renderEntry(GuiGraphicsExtractor context, WheelNetworking.EntryView entry) {
        int x = detailX + 10;
        int endX = right - 19;
        int centerX = (x + endX) / 2;
        List<FormattedCharSequence> titleLines = font.split(Component.literal(entry.label()), endX - x);
        int titleLineCount = Math.min(2, titleLines.size());
        for (int i = 0; i < titleLineCount; i++) {
            context.centeredText(font, titleLines.get(i), centerX,
                    bodyY + 8 + i * font.lineHeight, PALE_GOLD);
        }

        int statsY = bodyBottom - 86;
        int wheelTop = bodyY + 13 + titleLineCount * font.lineHeight;
        int radius = Math.min(36, (statsY - wheelTop - 18) / 2);
        if (radius >= 12) {
            drawWheel(context, centerX, (wheelTop + statsY) / 2 - 2, radius, entry.stage(), entry.active());
        }
        boolean finalReached = entry.stage() >= WheelData.MAX_STAGE;
        boolean finalActive = entry.active() >= WheelData.MAX_STAGE;
        stat(context, x, endX, statsY, label("reached"), stageText(entry.stage()), finalReached ? FINAL_GOLD : GOLD);
        stat(context, x, endX, statsY + 12, label("active"), stageText(entry.active()), finalActive ? FINAL_LIGHT : PALE_GOLD);
        stat(context, x, endX, statsY + 24, label("resistance"), Component.literal(entry.percent() + "%"), LIGHT);

        if (finalReached) {
            int y = statsY + 36;
            context.fill(x, y, endX, y + 20, finalActive ? 0xFF67451F : 0xFF33271B);
            context.outline(x, y, endX - x, 20, finalActive ? FINAL_LIGHT : FINAL_GOLD);
            context.centeredText(font, label(finalActive ? "final_active" : "final_unlocked"),
                    centerX, y + 6, finalActive ? FINAL_LIGHT : FINAL_GOLD);
        } else {
            drawProgress(context, entry, x, endX, statsY + 39);
        }
        context.centeredText(font, label("adjust"), centerX, bodyBottom - 19, MUTED);
    }

    private void drawProgress(GuiGraphicsExtractor context, WheelNetworking.EntryView entry, int x, int endX, int y) {
        int progress = Math.max(0, Math.min(100, entry.progressPercent()));
        Component progressText = entry.progressPercent() < 0 ? Component.literal("—") : Component.literal(progress + "%");
        Component caption = label("progress");
        if (font.width(caption) + font.width(progressText) + 6 > endX - x) {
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

    private void stat(GuiGraphicsExtractor context, int x, int endX, int y, Component name, Component value, int color) {
        context.text(font, name, x, y, MUTED, false);
        context.text(font, value, endX - font.width(value), y, color, false);
    }

    private void drawWheel(GuiGraphicsExtractor context, int x, int y, int radius, int reached, int active) {
        int size = 2 * radius - 15;
        context.blit(net.minecraft.client.gui.GuiPipeline.TEXTURED, WHEEL_TEXTURE, x - size / 2, y - size / 2,
                0, 0, size, size, 16, 16, 16, 16);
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

    private void drawStageMarker(GuiGraphicsExtractor context, int x, int y, int stage, boolean active, boolean reached) {
        boolean finale = stage >= WheelData.MAX_STAGE;
        int color = finale ? FINAL_GOLD : active ? PALE_GOLD : reached ? GOLD : MUTED;
        if (finale) {
            int glow = active ? FINAL_LIGHT : FINAL_GOLD;
            context.fill(x - 8, y - 1, x + 9, y + 2, glow);
            context.fill(x - 1, y - 8, x + 2, y + 9, glow);
        }
        context.fill(x - 5, y - 6, x + 6, y + 7, active ? color : INK);
        context.outline(x - 5, y - 6, 11, 13, reached ? color : LINE);
        String number = Integer.toString(stage);
        context.text(font, number, x - font.width(number) / 2,
                y - 4, active ? INK : color, false);
    }

    private static Component stageText(int stage) {
        return stage >= WheelData.MAX_STAGE ? label("final") : Component.literal(stage + " / " + WheelData.MAX_STAGE);
    }

    private static Component label(String key, Object... args) {
        return Component.translatable("screen.mahoragas_wheels." + key, args);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private final class GoldButton extends Button {
        private final boolean listRow;
        private boolean current;
        private boolean finalReached;
        private boolean finalActive;
        private List<FormattedCharSequence> nameLines = List.of();

        private GoldButton(int x, int y, int width, int height, Component message, boolean listRow, OnPress action) {
            super(x, y, width, height, message, action, DEFAULT_NARRATION);
            this.listRow = listRow;
        }

        private void showEntry(WheelNetworking.EntryView entry) {
            finalReached = entry.stage() >= WheelData.MAX_STAGE;
            finalActive = entry.active() >= WheelData.MAX_STAGE;
            Component name = Component.literal(entry.label());
            setMessage(name);
            List<FormattedCharSequence> wrapped = font.split(name, getWidth() - (finalReached ? 24 : 13));
            int visibleLines = Math.min(wrapped.size(), Math.max(1, (getHeight() - 2) / font.lineHeight));
            nameLines = wrapped.subList(0, visibleLines);
            setTooltip(wrapped.size() > visibleLines ? Tooltip.create(name) : null);
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor context) {
            int x = getX();
            int y = getY();
            boolean highlighted = active && (isHovered() || isFocused());
            int background = highlighted ? 0xFF3A2E20 : current ? 0xFF2D241A : 0xFF211E20;
            int border = highlighted ? PALE_GOLD : current ? GOLD : LINE;
            if (finalReached) {
                border = finalActive ? FINAL_LIGHT : FINAL_GOLD;
            }
            context.fill(x, y, x + getWidth(), y + getHeight(), background);
            context.outline(x, y, getWidth(), getHeight(), border);
            int color = active ? LIGHT : 0xFF8D7C63;
            int textY = y + (getHeight() - 8) / 2;
            if (listRow) {
                if (current) {
                    context.fill(x + 1, y + 2, x + 3, y + getHeight() - 2, GOLD);
                }
                int nameY = y + (getHeight() - nameLines.size() * font.lineHeight) / 2 + 1;
                for (int i = 0; i < nameLines.size(); i++) {
                    context.text(font, nameLines.get(i), x + 7,
                            nameY + i * font.lineHeight, color, false);
                }
                if (finalReached) {
                    int dx = x + getWidth() - 9;
                    int dy = y + getHeight() / 2;
                    context.fill(dx - 1, dy - 3, dx + 2, dy + 4, border);
                    context.fill(dx - 3, dy - 1, dx + 4, dy + 2, border);
                }
            } else {
                context.centeredText(font, getMessage(), x + getWidth() / 2, textY, color);
            }
        }
    }
}
