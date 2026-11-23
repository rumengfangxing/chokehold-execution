package com.chokehold.common.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.BiConsumer;
import java.util.function.Supplier;

public class C2SGrappleInputPacket {
    private static volatile BiConsumer<C2SGrappleInputPacket, ServerPlayer> handler = (pkt, player) -> {};

    private final boolean leftHeld;
    private final boolean rightHeld;
    private final boolean releasePressed;

    public C2SGrappleInputPacket(boolean leftHeld, boolean rightHeld, boolean releasePressed) {
        this.leftHeld = leftHeld;
        this.rightHeld = rightHeld;
        this.releasePressed = releasePressed;
    }

    public boolean isLeftHeld() {
        return leftHeld;
    }

    public boolean isRightHeld() {
        return rightHeld;
    }

    public boolean isReleasePressed() {
        return releasePressed;
    }

    public static void setHandler(BiConsumer<C2SGrappleInputPacket, ServerPlayer> serverHandler) {
        handler = serverHandler != null ? serverHandler : (pkt, player) -> {};
    }

    public static void encode(C2SGrappleInputPacket pkt, FriendlyByteBuf buf) {
        buf.writeBoolean(pkt.leftHeld);
        buf.writeBoolean(pkt.rightHeld);
        buf.writeBoolean(pkt.releasePressed);
    }

    public static C2SGrappleInputPacket decode(FriendlyByteBuf buf) {
        return new C2SGrappleInputPacket(
                buf.readBoolean(),
                buf.readBoolean(),
                buf.readBoolean()
        );
    }

    public static void handle(C2SGrappleInputPacket pkt, Supplier<NetworkEvent.Context> ctxSupplier) {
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
