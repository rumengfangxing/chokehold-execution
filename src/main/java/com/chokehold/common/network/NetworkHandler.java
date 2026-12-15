package com.chokehold.common.network;

import com.chokehold.ChokeholdMod;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

public final class NetworkHandler {
    private static final String PROTOCOL_VERSION = "2";

    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(ChokeholdMod.MOD_ID, "main"),
            () -> PROTOCOL_VERSION,
            PROTOCOL_VERSION::equals,
            PROTOCOL_VERSION::equals
    );

    private static int packetId = 0;

    private static int nextId() {
        return packetId++;
    }

    public static void register() {
        CHANNEL.messageBuilder(C2STryExecutePacket.class, nextId(), NetworkDirection.PLAY_TO_SERVER)
                .encoder(C2STryExecutePacket::encode)
                .decoder(C2STryExecutePacket::decode)
                .consumerMainThread(C2STryExecutePacket::handle)
                .add();

        CHANNEL.messageBuilder(C2SGrappleInputPacket.class, nextId(), NetworkDirection.PLAY_TO_SERVER)
                .encoder(C2SGrappleInputPacket::encode)
                .decoder(C2SGrappleInputPacket::decode)
                .consumerMainThread(C2SGrappleInputPacket::handle)
                .add();

        CHANNEL.messageBuilder(C2SKatanaParryPacket.class, nextId(), NetworkDirection.PLAY_TO_SERVER)
                .encoder(C2SKatanaParryPacket::encode)
                .decoder(C2SKatanaParryPacket::decode)
                .consumerMainThread(C2SKatanaParryPacket::handle)
                .add();

        CHANNEL.messageBuilder(S2CSyncSessionPacket.class, nextId(), NetworkDirection.PLAY_TO_CLIENT)
                .encoder(S2CSyncSessionPacket::encode)
                .decoder(S2CSyncSessionPacket::decode)
                .consumerMainThread(S2CSyncSessionPacket::handle)
                .add();

        CHANNEL.messageBuilder(S2CExecutionEffectPacket.class, nextId(), NetworkDirection.PLAY_TO_CLIENT)
                .encoder(S2CExecutionEffectPacket::encode)
                .decoder(S2CExecutionEffectPacket::decode)
                .consumerMainThread(S2CExecutionEffectPacket::handle)
                .add();
    }

    public static void sendToServer(Object packet) {
        CHANNEL.sendToServer(packet);
    }

    public static void sendToPlayer(ServerPlayer player, Object packet) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
    }

    public static void sendToTrackingAndSelf(Entity entity, Object packet) {
        CHANNEL.send(PacketDistributor.TRACKING_ENTITY_AND_SELF.with(() -> entity), packet);
    }

    private NetworkHandler() {
    }
}
