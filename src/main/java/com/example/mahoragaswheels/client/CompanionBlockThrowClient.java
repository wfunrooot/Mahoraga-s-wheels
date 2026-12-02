package com.example.mahoragaswheels.client;

import com.example.mahoragaswheels.boss.CompanionBlockThrow;
import com.example.mahoragaswheels.boss.CompanionBlockThrow.Action;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.util.InputUtil;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.TypedActionResult;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import org.lwjgl.glfw.GLFW;

final class CompanionBlockThrowClient {
    private static final int GOLD = 0xFFFFCF78;
    private final KeyBinding selectKey;
    private Action phase = Action.CANCEL;
    private int selectionId;
    private List<BlockPos> selected = List.of();
    private boolean selectHeld;
    private boolean useHeld;
    private int chargingTicks;

    private CompanionBlockThrowClient() {
        selectKey = KeyBindingHelper.registerKeyBinding(new KeyBinding("key.mahoragas_wheels.select_blocks",
                InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_V, "key.categories.mahoragas_wheels"));
    }

    static void register() {
        var controls = new CompanionBlockThrowClient();
        ClientTickEvents.START_CLIENT_TICK.register(controls::tick);
        HudRenderCallback.EVENT.register((context, delta) -> controls.renderHud(MinecraftClient.getInstance(), context));
        WorldRenderEvents.AFTER_ENTITIES.register(controls::renderSelection);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> controls.clear());
        ClientPlayNetworking.registerGlobalReceiver(CompanionBlockThrow.SYNC, (client, handler, buffer, sender) -> {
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
                world.isClient && controls.blocksVanillaUse() ? ActionResult.FAIL : ActionResult.PASS);
        UseEntityCallback.EVENT.register((player, world, hand, entity, hit) ->
                world.isClient && controls.blocksVanillaUse() ? ActionResult.FAIL : ActionResult.PASS);
        UseItemCallback.EVENT.register((player, world, hand) -> world.isClient && controls.blocksVanillaUse()
                ? TypedActionResult.fail(player.getStackInHand(hand)) : TypedActionResult.pass(player.getStackInHand(hand)));
    }

    private boolean blocksVanillaUse() {
        return (phase != Action.CANCEL || selectKey.isPressed())
                && MinecraftClient.getInstance().currentScreen == null
                && ClientPlayNetworking.canSend(CompanionBlockThrow.ACTION);
    }

    private void tick(MinecraftClient client) {
        boolean selecting = selectKey.isPressed();
        boolean using = client.options.useKey.isPressed();
        boolean selectPressed = selecting && !selectHeld;
        boolean usePressed = using && !useHeld;
        selectHeld = selecting;
        useHeld = using;
        if (client.player == null || client.world == null || client.currentScreen != null || client.isPaused()
                || !client.isWindowFocused() || !client.player.isAlive() || client.player.isSpectator()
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
        while (client.options.useKey.wasPressed()) {
            usePressed = true;
        }
        if (phase == Action.BEGIN && selecting && usePressed) {
            HitResult hit = client.player.raycast(CompanionBlockThrow.SELECT_REACH, 1.0f, false);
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
                buffer.writeFloat(client.player.getPitch());
                buffer.writeFloat(client.player.getYaw());
                ClientPlayNetworking.send(CompanionBlockThrow.ACTION, buffer);
                clear();
            }
        }
    }

    private void send(Action action, BlockPos pos) {
        var buffer = actionPacket(action);
        if (pos != null) {
            buffer.writeBlockPos(pos);
        }
        ClientPlayNetworking.send(CompanionBlockThrow.ACTION, buffer);
    }

    private PacketByteBuf actionPacket(Action action) {
        var buffer = PacketByteBufs.create();
        buffer.writeByte(action.ordinal());
        buffer.writeInt(selectionId);
        return buffer;
    }

    private void clear() {
        phase = Action.CANCEL;
        selected = List.of();
        chargingTicks = 0;
    }

    private void renderSelection(WorldRenderContext context) {
        if (selected.isEmpty() || context.matrixStack() == null || context.consumers() == null) {
            return;
        }
        var camera = context.camera().getPos();
        var lines = context.consumers().getBuffer(RenderLayer.getLines());
        for (BlockPos pos : selected) {
            var box = new Box(pos).expand(0.006).offset(-camera.x, -camera.y, -camera.z);
            WorldRenderer.drawBox(context.matrixStack(), lines, box, 1.0f, 0.80f, 0.42f, 1.0f);
        }
    }

    private void renderHud(MinecraftClient client, DrawContext context) {
        if (phase == Action.CANCEL || client.options.hudHidden || client.currentScreen != null) {
            return;
        }
        int center = client.getWindow().getScaledWidth() / 2;
        int y = client.getWindow().getScaledHeight() / 2 + 23;
        if (phase == Action.CHARGE) {
            int percent = chargingTicks * 100 / CompanionBlockThrow.CHARGE_TICKS;
            context.drawCenteredTextWithShadow(client.textRenderer, label("power", percent), center, y, GOLD);
            context.fill(center - 47, y + 12, center + 47, y + 17, 0xDC211B15);
            context.fill(center - 46, y + 13, center - 46 + percent * 92 / 100, y + 16, GOLD);
            return;
        }
        context.drawCenteredTextWithShadow(client.textRenderer,
                label("count", selected.size(), CompanionBlockThrow.MAX_BLOCKS), center, y, GOLD);
        context.drawCenteredTextWithShadow(client.textRenderer, label(phase == Action.BEGIN ? "select" : "ready",
                client.options.useKey.getBoundKeyLocalizedText()), center, y + 11, 0xFFF3E9D7);
    }

    private static Text label(String id, Object... args) {
        return Text.translatable("throw.mahoragas_wheels." + id, args);
    }
}
