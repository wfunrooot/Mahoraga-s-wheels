package com.example.mahoragaswheels.client;

import com.example.mahoragaswheels.MahoragasWheels;
import com.example.mahoragaswheels.WheelData;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.RotationAxis;

/**
 * Уведомление о пройденном этапе: колесо делает поворот на 1/8 над текстом.
 * Вокруг колеса 8 точек (по одной на этап), новая загорается, когда поворот закончен.
 */
public final class StageNotification {
    private static final Identifier WHEEL_TEXTURE =
            new Identifier(MahoragasWheels.MOD_ID, "textures/item/mahoraga_wheel.png");

    private static final long APPEAR_MS = 300;
    private static final long ROTATE_START_MS = 450;
    private static final long FADE_START_MS = 4800;
    private static final long FADE_MS = 500;

    private static String phrase = "";
    private static int stage;
    private static int fromPercent;
    private static int toPercent;
    private static long startMs = -1;
    private static boolean turnSoundPlayed;

    private StageNotification() {}

    public static void show(String phrase, int stage, int fromPercent, int toPercent) {
        StageNotification.phrase = phrase;
        StageNotification.stage = stage;
        StageNotification.fromPercent = fromPercent;
        StageNotification.toPercent = toPercent;
        StageNotification.startMs = System.currentTimeMillis();
        StageNotification.turnSoundPlayed = false;
    }

    private static float clamp01(float v) {
        return Math.max(0.0f, Math.min(1.0f, v));
    }

    private static int argb(int alpha, int rgb) {
        return (alpha << 24) | rgb;
    }

    public static void render(DrawContext ctx, float tickDelta) {
        if (startMs < 0 || !MahoragasWheels.CONFIG.showStageNotification) {
            return;
        }
        long t = System.currentTimeMillis() - startMs;
        if (t > FADE_START_MS + FADE_MS) {
            startMs = -1;
            return;
        }
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.options.hudHidden) {
            return;
        }

        boolean fin = stage >= WheelData.MAX_STAGE;
        long rotateMs = fin ? 1500 : 900;

        // Звук поворота колеса строго в момент, когда оно начинает вращаться
        if (!turnSoundPlayed && t >= ROTATE_START_MS) {
            turnSoundPlayed = true;
            mc.getSoundManager().play(PositionedSoundInstance.master(
                    fin ? MahoragasWheels.WHEEL_TURN_FINAL : MahoragasWheels.WHEEL_TURN, 1.0F, 1.0F));
        }

        float appear = clamp01(t / (float) APPEAR_MS);
        float fadeOut = t > FADE_START_MS ? 1.0f - (t - FADE_START_MS) / (float) FADE_MS : 1.0f;
        float alpha = clamp01(Math.min(appear, fadeOut));
        int a = (int) (alpha * 255.0f);
        if (a < 5) {
            return; // текст с почти нулевой прозрачностью игра рисует непрозрачным
        }

        float p = clamp01((t - ROTATE_START_MS) / (float) rotateMs);
        float eased = 1.0f - (1.0f - p) * (1.0f - p) * (1.0f - p);
        float startAngle = fin ? 0.0f : (stage - 1) * 45.0f;
        float endAngle = fin ? 360.0f : stage * 45.0f;
        float angle = startAngle + (endAngle - startAngle) * eased;
        boolean done = t >= ROTATE_START_MS + rotateMs;
        int lit = fin ? 8 : (done ? stage : stage - 1);
        float slide = -12.0f * (1.0f - appear);

        float scale = Math.max(0.5f, Math.min(2.0f, MahoragasWheels.CONFIG.notificationScale));
        float centerX = ctx.getScaledWindowWidth() / 2.0f;

        MatrixStack m = ctx.getMatrices();
        m.push();
        m.translate(centerX, 14.0f * scale + slide, 0.0f);
        m.scale(scale, scale, 1.0f);

        // Точки-этапы вокруг колеса: по часовой, начиная сверху
        for (int i = 0; i < 8; i++) {
            double ang = Math.toRadians(-90.0 + 45.0 * i);
            int px = (int) Math.round(40.0 * Math.cos(ang));
            int py = 48 + (int) Math.round(40.0 * Math.sin(ang));
            int rgb = i < lit ? 0xF2C94C : 0x3D4F4D;
            ctx.fill(px - 2, py - 2, px + 3, py + 3, argb(a, rgb));
        }

        // Колесо: поворот по часовой стрелке
        m.push();
        m.translate(0.0f, 48.0f, 0.0f);
        m.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(angle));
        m.scale(3.5f, 3.5f, 1.0f);
        m.translate(-8.0f, -8.0f, 0.0f);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        ctx.setShaderColor(1.0f, 1.0f, 1.0f, alpha);
        ctx.drawTexture(WHEEL_TEXTURE, 0, 0, 0.0f, 0.0f, 16, 16, 16, 16);
        ctx.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
        m.pop();

        // Тексты
        String title = fin ? "Адаптация завершена"
                : "Этап " + stage + " из " + WheelData.MAIN_STAGES + " пройден";
        String res = done ? "Сопротивление: " + fromPercent + "% → " + toPercent + "%"
                : "Сопротивление: " + fromPercent + "%";
        String note = "";
        if (done) {
            if (fin) {
                note = "Сопротивление максимальное";
            } else if (stage == WheelData.MAIN_STAGES) {
                note = "Колесо сделало полный оборот";
            }
        }

        m.push();
        m.translate(0.0f, 102.0f, 0.0f);
        m.scale(1.4f, 1.4f, 1.0f);
        ctx.drawCenteredTextWithShadow(mc.textRenderer, Text.literal(title), 0, 0, argb(a, 0xF2C94C));
        m.pop();
        ctx.drawCenteredTextWithShadow(mc.textRenderer, Text.literal("Адаптация к " + phrase),
                0, 118, argb(a, 0xF1EFE8));
        ctx.drawCenteredTextWithShadow(mc.textRenderer, Text.literal(res), 0, 132, argb(a, 0x9FE1CB));
        if (!note.isEmpty()) {
            ctx.drawCenteredTextWithShadow(mc.textRenderer, Text.literal(note), 0, 144, argb(a, 0xFAC775));
        }

        m.pop();
    }
}
