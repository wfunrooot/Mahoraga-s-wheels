package com.example.mahoragaswheels.client;

import com.example.mahoragaswheels.WheelPacket;
import com.example.mahoragaswheels.boss.SlashShape;
import com.example.mahoragaswheels.boss.WorldSlash;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.PoseStack.Pose;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelSubmitContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

final class WorldSlashClient {
    private final KeyMapping key;
    private int id;
    private ClientLevel world;
    private Vec3 forward;
    private boolean sent;
    private float screenX, screenY;
    private boolean onScreen;

    private WorldSlashClient(KeyMapping key) { this.key = key; }

    static void register(KeyMapping key) {
        var aim = new WorldSlashClient(key);
        ClientTickEvents.END_CLIENT_TICK.register(aim::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> aim.clear());
        ClientPlayNetworking.registerGlobalReceiver(WorldSlash.PREVIEW, (payload, context) -> {
            var client = context.client();
            var buf = payload.reader();
            int sequence = buf.readInt();
            boolean valid = buf.readBoolean();
            if (valid) buf.skipBytes(3 * Double.BYTES);
            Vec3 axis = valid ? new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()) : null;
            client.execute(() -> {
                if (aim.world == null || sequence != aim.id) return;
                if (!valid) aim.clear();
                else {
                    boolean awaitingConfirmation = aim.forward == null && aim.sent;
                    aim.forward = axis;
                    aim.sent = awaitingConfirmation;
                }
            });
        });
        LevelRenderEvents.COLLECT_SUBMITS.register(aim::render);
        HudElementRegistry.addLast(net.minecraft.resources.Identifier.fromNamespaceAndPath("mahoragas_wheels", "slash_aim"), context -> aim.hud(context));
    }

    private void clear() {
        world = null;
        forward = null;
        sent = false;
        onScreen = false;
    }

    private void tick(Minecraft client) {
        boolean ready = client.player != null && client.player.isAlive() && client.gui.screen() == null
                && ClientPlayNetworking.canSend(WorldSlash.ACTIVATE);
        if (world != null && (world != client.level || !ready)) {
            if (client.player != null && ClientPlayNetworking.canSend(WorldSlash.ACTIVATE)) send(client, WorldSlash.Action.CANCEL);
            clear();
        }
        while (key.consumeClick()) {
            if (!ready) continue;
            if (world == null) {
                world = client.level;
                id++;
                send(client, WorldSlash.Action.BEGIN);
            } else if (!sent) {
                sent = true;
                send(client, WorldSlash.Action.CONFIRM);
            }
        }
    }

    private void send(Minecraft client, WorldSlash.Action action) {
        var buf = WheelPacket.buffer();
        buf.writeByte(action.ordinal()).writeInt(id).writeFloat(client.player.getXRot()).writeFloat(client.player.getYRot());
        ClientPlayNetworking.send(WheelPacket.finish(WorldSlash.ACTIVATE, buf));
    }

    private void render(LevelSubmitContext context) {
        onScreen = false;
        var player = Minecraft.getInstance().player;
        if (forward == null || player == null) return;
        var client = Minecraft.getInstance();
        float partial = client.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        Vec3 eye = player.getEyePosition(partial);
        Vec3 camera = context.levelState().cameraRenderState.pos;
        Vec3 point = eye.add(forward.scale(SlashShape.DEPTH));
        Vec3 projected = client.gameRenderer.projectPointToScreen(point);
        screenX = (float)projected.x;
        screenY = (float)projected.y;
        onScreen = projected.z >= 0 && projected.z <= 1 && Float.isFinite(screenX) && Float.isFinite(screenY);
        SlashShape cut = SlashShape.between(eye, forward, player.getViewVector(partial));
        if (cut == null) return;
        context.submitNodeCollector().submitCustomGeometry(context.poseStack(), net.minecraft.client.renderer.rendertype.RenderTypes.lines(), (matrix, lines) -> {
            int segments = Math.max(1, (int)Math.ceil(cut.angle() * 20));
            for (double offset : new double[]{-SlashShape.HALF_THICKNESS, SlashShape.HALF_THICKNESS}) {
                for (int end = 0; end < 2; end++)
                    line(matrix, lines, camera, cut.point(end, offset, 0.5), cut.point(end, offset, SlashShape.DEPTH), 180);
                for (int i = 0; i < segments; i++)
                    line(matrix, lines, camera, cut.point(i / (double)segments, offset, SlashShape.DEPTH),
                            cut.point((i + 1.0) / segments, offset, SlashShape.DEPTH), 230);
            }
        });
    }

    static void line(PoseStack.Pose m, VertexConsumer lines, Vec3 camera, Vec3 from, Vec3 to, int alpha) {
        Vec3 dir = to.subtract(from).normalize();
        for (Vec3 point : new Vec3[]{from, to}) {
            Vec3 v = point.subtract(camera);
            lines.addVertex(m, (float)v.x, (float)v.y, (float)v.z).setColor(255, 211, 120, alpha)
                    .setNormal(m, (float)dir.x, (float)dir.y, (float)dir.z).setLineWidth(2f);
        }
    }

    private void hud(GuiGraphicsExtractor gui) {
        if (forward == null) return;
        var client = Minecraft.getInstance();
        int x = gui.guiWidth() / 2, y = gui.guiHeight() / 2;
        if (onScreen) {
            float dx = screenX * x, dy = -screenY * y;
            float length = (float)Math.hypot(dx, dy);
            var m = gui.pose();
            m.pushMatrix();
            m.translate(x, y);
            m.rotate((float)Math.atan2(dy, dx));
            int end = (int)Math.round(Math.min(length, 2.0 * Math.hypot(x, y)));
            gui.fill(0, 0, end, 1, 0xFFFFD778);
            if (length <= end + 1) gui.fill(end - 2, -2, end + 2, 2, 0xFFFFF0BE);
            m.popMatrix();
        }
        gui.centeredText(client.font, Component.translatable("world_slash.mahoragas_wheels.aim",
                key.getTranslatedKeyMessage()), x, y + 20, 0xFFFFE3A1);
    }
}
