package com.example.mahoragaswheels.client;

import com.example.mahoragaswheels.WheelPacket;
import com.example.mahoragaswheels.boss.CompanionBlockThrow;
import com.example.mahoragaswheels.boss.CompanionBlockThrow.Action;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelSubmitContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

final class CompanionBlockThrowClient {
    private static final int GOLD = 0xFFFFCF78;
    private final KeyMapping selectKey;
    private Action phase = Action.CANCEL;
    private int selectionId;
    private List<BlockPos> selected = List.of();
    private boolean selectHeld;
    private boolean useHeld;
    private int chargingTicks;

    private CompanionBlockThrowClient() {
        selectKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.mahoragas_wheels.select_blocks",
                 InputConstants.KEY_V, MahoragasWheelsClient.CATEGORY));
    }

    static void register() {
        var controls = new CompanionBlockThrowClient();
        ClientTickEvents.START_CLIENT_TICK.register(controls::tick);
        HudElementRegistry.addLast(net.minecraft.resources.Identifier.fromNamespaceAndPath("mahoragas_wheels", "throw_selection"), context -> controls.renderHud(Minecraft.getInstance(), context));
        LevelRenderEvents.COLLECT_SUBMITS.register(controls::renderSelection);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> controls.clear());
        ClientPlayNetworking.registerGlobalReceiver(CompanionBlockThrow.SYNC, (payload, context) -> {
            var client = context.client();
            var buffer = payload.reader();
            int id = buffer.readInt();
            boolean reset = buffer.readBoolean();
            int count = buffer.readUnsignedByte();
            if (count > CompanionBlockThrow.MAX_BLOCKS) {
                return;
            }
            List<BlockPos> positions = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                positions.add(buffer.readBlockPos());
            }
            client.execute(() -> {
                if (controls.selectionId != id) {
                    return;
                }
                if (reset) {
                    controls.clear();
                } else if (controls.phase != Action.CANCEL) {
                    controls.selected = List.copyOf(positions);
                }
            });
        });
        UseBlockCallback.EVENT.register((player, world, hand, hit) ->
                world.isClientSide() && controls.blocksVanillaUse() ? InteractionResult.FAIL : InteractionResult.PASS);
        UseEntityCallback.EVENT.register((player, world, hand, entity, hit) ->
                world.isClientSide() && controls.blocksVanillaUse() ? InteractionResult.FAIL : InteractionResult.PASS);
        UseItemCallback.EVENT.register((player, world, hand) -> world.isClientSide() && controls.blocksVanillaUse()
                ? InteractionResult.FAIL : InteractionResult.PASS);
    }

    private boolean blocksVanillaUse() {
        return (phase != Action.CANCEL || selectKey.isDown())
                && Minecraft.getInstance().gui.screen() == null
                && ClientPlayNetworking.canSend(CompanionBlockThrow.ACTION);
    }

    private void tick(Minecraft client) {
        boolean selecting = selectKey.isDown();
        boolean using = client.options.keyUse.isDown();
        boolean selectPressed = selecting && !selectHeld;
        boolean usePressed = using && !useHeld;
        selectHeld = selecting;
        useHeld = using;
        if (client.player == null || client.level == null || client.gui.screen() != null || client.isPaused()
                || !client.isWindowActive() || !client.player.isAlive() || client.player.isSpectator()
                || !ClientPlayNetworking.canSend(CompanionBlockThrow.ACTION)) {
            if (phase != Action.CANCEL && ClientPlayNetworking.canSend(CompanionBlockThrow.ACTION)) {
                send(Action.CANCEL, null);
            }
            clear();
            return;
        }
        if (selectPressed) {
            selected = List.of();
            chargingTicks = 0;
            selectionId++;
            phase = Action.BEGIN;
            send(Action.BEGIN, null);
        }
        if (phase == Action.CANCEL) {
            return;
        }
        while (client.options.keyUse.consumeClick()) {
            usePressed = true;
        }
        if (phase == Action.BEGIN && selecting && usePressed) {
            HitResult hit = client.player.pick(CompanionBlockThrow.SELECT_REACH, 1.0f, false);
            if (hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK) {
                send(Action.PICK, block.getBlockPos());
            }
        }
        if (phase == Action.BEGIN && !selecting) {
            phase = Action.READY;
            send(Action.READY, null);
        }
        if (phase == Action.READY && usePressed) {
            phase = Action.CHARGE;
            chargingTicks = 0;
            send(Action.CHARGE, null);
        }
        if (phase == Action.CHARGE) {
            if (using) {
                chargingTicks = Math.min(chargingTicks + 1, CompanionBlockThrow.CHARGE_TICKS);
            } else {
                var buffer = actionPacket(Action.RELEASE);
                buffer.writeFloat(client.player.getXRot());
                buffer.writeFloat(client.player.getYRot());
                ClientPlayNetworking.send(WheelPacket.finish(CompanionBlockThrow.ACTION, buffer));
                clear();
            }
        }
    }

    private void send(Action action, BlockPos pos) {
        var buffer = actionPacket(action);
        if (pos != null) {
            buffer.writeBlockPos(pos);
        }
        ClientPlayNetworking.send(WheelPacket.finish(CompanionBlockThrow.ACTION, buffer));
    }

    private FriendlyByteBuf actionPacket(Action action) {
        var buffer = WheelPacket.buffer();
        buffer.writeByte(action.ordinal());
        buffer.writeInt(selectionId);
        return buffer;
    }

    private void clear() {
        phase = Action.CANCEL;
        selected = List.of();
        chargingTicks = 0;
    }

    private void renderSelection(LevelSubmitContext context) {
        if (selected.isEmpty()) return;
        var blocks = selected;
        var camera = context.levelState().cameraRenderState.pos;
        context.submitNodeCollector().submitCustomGeometry(context.poseStack(), net.minecraft.client.renderer.rendertype.RenderTypes.lines(), (pose, lines) -> {
            for (var pos : blocks) {
                var box = new AABB(pos).inflate(0.006);
                net.minecraft.world.phys.shapes.Shapes.create(box).forAllEdges((x1, y1, z1, x2, y2, z2) ->
                        WorldSlashClient.line(pose, lines, camera, new net.minecraft.world.phys.Vec3(x1,y1,z1),
                                new net.minecraft.world.phys.Vec3(x2,y2,z2), 255));
            }
        });
    }

    private void renderHud(Minecraft client, GuiGraphicsExtractor context) {
        if (phase == Action.CANCEL || client.gui.hud.isHidden() || client.gui.screen() != null) {
            return;
        }
        int center = client.getWindow().getGuiScaledWidth() / 2;
        int y = client.getWindow().getGuiScaledHeight() / 2 + 23;
        if (phase == Action.CHARGE) {
            int percent = chargingTicks * 100 / CompanionBlockThrow.CHARGE_TICKS;
            context.centeredText(client.font, label("power", percent), center, y, GOLD);
            context.fill(center - 47, y + 12, center + 47, y + 17, 0xDC211B15);
            context.fill(center - 46, y + 13, center - 46 + percent * 92 / 100, y + 16, GOLD);
            return;
        }
        context.centeredText(client.font,
                label("count", selected.size(), CompanionBlockThrow.MAX_BLOCKS), center, y, GOLD);
        context.centeredText(client.font, label(phase == Action.BEGIN ? "select" : "ready",
                client.options.keyUse.getTranslatedKeyMessage()), center, y + 11, 0xFFF3E9D7);
    }

    private static Component label(String id, Object... args) {
        return Component.translatable("throw.mahoragas_wheels." + id, args);
    }
}
