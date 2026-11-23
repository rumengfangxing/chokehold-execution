package com.chokehold.common.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.BiConsumer;
import java.util.function.Supplier;

public class C2STryExecutePacket {
    private static volatile BiConsumer<C2STryExecutePacket, ServerPlayer> handler = (pkt, player) -> {};

    private final int targetEntityId;

    public C2STryExecutePacket(int targetEntityId) {
        this.targetEntityId = targetEntityId;
    }

    public int getTargetEntityId() {
        return targetEntityId;
    }

    public static void setHandler(BiConsumer<C2STryExecutePacket, ServerPlayer> serverHandler) {
        handler = serverHandler != null ? serverHandler : (pkt, player) -> {};
    }

    public static void encode(C2STryExecutePacket pkt, FriendlyByteBuf buf) {
        buf.writeInt(pkt.targetEntityId);
    }

    public static C2STryExecutePacket decode(FriendlyByteBuf buf) {
        return new C2STryExecutePacket(buf.readInt());
    }

    public static void handle(C2STryExecutePacket pkt, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> {
            ServerPlayer sender = ctx.getSender();
            if (sender != null) {
                handler.accept(pkt, sender);
            }
        });
        ctx.setPacketHandled(true);
    }
}
