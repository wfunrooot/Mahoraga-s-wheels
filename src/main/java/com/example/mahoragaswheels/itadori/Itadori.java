package com.example.mahoragaswheels.itadori;

import com.example.mahoragaswheels.MahoragasWheels;
import com.example.mahoragaswheels.WheelPacket;
import com.example.mahoragaswheels.boss.CompanionShadows;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;

public final class Itadori {
    public static final Type<WheelPacket> INPUT = WheelPacket.channel("itadori_input", false);
    public static final Type<WheelPacket> STATE = WheelPacket.channel("itadori_state", true);
    public static final Type<WheelPacket> MOTION = WheelPacket.channel("itadori_motion", true);
    public enum Input { LIGHT, PRESS, RELEASE, CANCEL }
    public enum Motion { JAB, HOOK, KICK, STRAIGHT, DIVERGENT }

    public static void register() {
        MahoragasWheels.registerItem("itadori_wraps", Wraps::new, new Item.Properties().stacksTo(1));
        ServerPlayNetworking.registerGlobalReceiver(INPUT, (packet, ctx) -> {
            if (packet.data().length != 1) return;
            int input = Byte.toUnsignedInt(packet.data()[0]);
            if (input < Input.values().length) ItadoriCombat.input(ctx.player(), Input.values()[input]);
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> sync(handler.player));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> ItadoriCombat.reset(handler.player));
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (entity instanceof ServerPlayer player) ItadoriCombat.reset(player);
        });
        ServerTickEvents.END_SERVER_TICK.register(ItadoriCombat::tick);
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((target, source, amount) -> !ItadoriCombat.interrupted(source, target));
        CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) ->
                dispatcher.register(Commands.literal("itadori")
                    .then(Commands.literal("status").executes(ctx -> {
                        var player = ctx.getSource().getPlayerOrException();
                        if (!owner(player)) return 0;
                        notice(player, "progress", ItadoriProgress.get(player).series(), ItadoriProgress.REQUIRED);
                        return 1;
                    }))
                    .then(Commands.literal("stance").executes(ctx -> {
                        var player = ctx.getSource().getPlayerOrException();
                        if (!owner(player)) return 0;
                        ItadoriCombat.reset(player);
                        notice(player, ItadoriProgress.get(player).toggle() ? "stance_on" : "stance_off");
                        sync(player);
                        return 1;
                    }))
                    .then(Commands.literal("release").executes(ctx -> {
                        notice(ctx.getSource().getPlayerOrException(), "confirm");
                        return 1;
                    }).then(Commands.literal("confirm").executes(ctx -> {
                        var player = ctx.getSource().getPlayerOrException();
                        if (!owner(player)) return 0;
                        ItadoriCombat.reset(player);
                        ItadoriProgress.get(player).release();
                        sync(player);
                        notice(player, "released");
                        return 1;
                    })))));
    }

    private static boolean owner(ServerPlayer player) {
        if (ItadoriProgress.owns(player)) return true;
        notice(player, "not_owner");
        return false;
    }

    static void sync(ServerPlayer player) {
        if (ServerPlayNetworking.canSend(player, STATE)) ServerPlayNetworking.send(player,
                new WheelPacket(STATE, new byte[]{(byte)(ItadoriProgress.owns(player) && ItadoriProgress.get(player).stance() ? 1 : 0)}));
    }

    static void notice(ServerPlayer player, String key, Object... args) {
        player.sendSystemMessage(Component.translatable("itadori.mahoragas_wheels." + key, args));
    }

    private static final class Wraps extends Item {
        Wraps(Properties properties) { super(properties); }

        @Override
        public InteractionResult use(Level level, Player user, InteractionHand hand) {
            if (user instanceof ServerPlayer player) {
                if (!ItadoriProgress.get(player).claim(player)) {
                    notice(player, ItadoriProgress.owns(player) ? "already" : "taken");
                    return InteractionResult.FAIL;
                }
                player.getItemInHand(hand).shrink(1);
                CompanionShadows.dismissForItadori(player);
                sync(player);
                notice(player, "claimed");
            }
            return InteractionResult.SUCCESS;
        }
    }

    private Itadori() {}
}
