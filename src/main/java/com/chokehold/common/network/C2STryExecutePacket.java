package com.chokehold.common.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.Arrays;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

public class C2STryExecutePacket {
    private static final int MAX_CANDIDATES = 3;
    private static volatile BiConsumer<C2STryExecutePacket, ServerPlayer> handler = (pkt, player) -> {};

    private final int[] targetEntityIds;

    public C2STryExecutePacket(int targetEntityId) {
        this(new int[]{targetEntityId});
    }

    public C2STryExecutePacket(int... targetEntityIds) {
        if (targetEntityIds == null || targetEntityIds.length == 0) {
            this.targetEntityIds = new int[0];
        } else {
            int count = Math.min(MAX_CANDIDATES, targetEntityIds.length);
            this.targetEntityIds = Arrays.copyOf(targetEntityIds, count);
        }
    }

    public int[] getTargetEntityIds() {
        return targetEntityIds.clone();
    }

    public int getTargetEntityId() {
        return targetEntityIds.length > 0 ? targetEntityIds[0] : -1;
    }

    public static void setHandler(BiConsumer<C2STryExecutePacket, ServerPlayer> serverHandler) {
        handler = serverHandler != null ? serverHandler : (pkt, player) -> {};
    }

    public static void encode(C2STryExecutePacket pkt, FriendlyByteBuf buf) {
        buf.writeVarInt(pkt.targetEntityIds.length);
        for (int id : pkt.targetEntityIds) {
            buf.writeVarInt(id);
        }
    }

    public static C2STryExecutePacket decode(FriendlyByteBuf buf) {
        int rawCount = Math.max(0, buf.readVarInt());
        int count = Math.min(MAX_CANDIDATES, rawCount);
        int[] ids = new int[count];
        for (int i = 0; i < rawCount; i++) {
            int val = buf.readVarInt();
            if (i < count) {
                ids[i] = val;
            }
        }
        return new C2STryExecutePacket(ids);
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
