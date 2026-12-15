package com.chokehold.common.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Consumer;
import java.util.function.Supplier;

public class S2CExecutionEffectPacket {
    public enum EffectType {
        DASH_HIT,
        GRAPPLE_STRUGGLE,
        GRAPPLE_DIR_SWITCH,
        IMPACT_EXTERNAL_HIT,
        IMPACT_FINISHER,
        FINISHER_NECK,
        FINISHER_WEAPON,
        HEAVY_WOUND,
        KATANA_PARRY_START,
        KATANA_PARRY_SUCCESS,
        KATANA_PARRY_FAIL,
        TOTEM_SAVED
    }

    private static volatile Consumer<S2CExecutionEffectPacket> handler = pkt -> {};

    private final EffectType effectType;
    private final int initiatorId;
    private final int targetId;
    private final float intensity;

    public S2CExecutionEffectPacket(EffectType effectType, int initiatorId, int targetId, float intensity) {
        this.effectType = effectType;
        this.initiatorId = initiatorId;
        this.targetId = targetId;
        this.intensity = intensity;
    }

    public EffectType getEffectType() {
        return effectType;
    }

    public int getInitiatorId() {
        return initiatorId;
    }

    public int getTargetId() {
        return targetId;
    }

    public float getIntensity() {
        return intensity;
    }

    public static void setHandler(Consumer<S2CExecutionEffectPacket> clientHandler) {
        handler = clientHandler != null ? clientHandler : pkt -> {};
    }

    public static void encode(S2CExecutionEffectPacket pkt, FriendlyByteBuf buf) {
        buf.writeEnum(pkt.effectType);
        buf.writeInt(pkt.initiatorId);
        buf.writeInt(pkt.targetId);
        buf.writeFloat(pkt.intensity);
    }

    public static S2CExecutionEffectPacket decode(FriendlyByteBuf buf) {
        return new S2CExecutionEffectPacket(
                buf.readEnum(EffectType.class),
                buf.readInt(),
                buf.readInt(),
                buf.readFloat()
        );
    }

    public static void handle(S2CExecutionEffectPacket pkt, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> handler.accept(pkt)));
        ctx.setPacketHandled(true);
    }
}
