package com.chokehold.common.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Sent when the player presses the Katana Mikiri-Issen parry key (default Right-Click)
 * while holding a Katana-class weapon.
 */
public class C2SKatanaParryPacket {
    private static volatile Consumer<ServerPlayer> handler = player -> {};

    public C2SKatanaParryPacket() {
    }

    public static void setHandler(Consumer<ServerPlayer> serverHandler) {
        handler = serverHandler != null ? serverHandler : player -> {};
    }

    public static void encode(C2SKatanaParryPacket pkt, FriendlyByteBuf buf) {
        // No payload needed
    }

    public static C2SKatanaParryPacket decode(FriendlyByteBuf buf) {
        return new C2SKatanaParryPacket();
    }

    public static void handle(C2SKatanaParryPacket pkt, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer sender = ctx.getSender();
            if (sender != null) {
                handler.accept(sender);
            }
        });
        ctx.setPacketHandled(true);
    }
}
