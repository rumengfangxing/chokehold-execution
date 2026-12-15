package com.chokehold.common.network;

import com.chokehold.common.state.ExecutionState;
import com.chokehold.common.state.ExecutionStyle;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Consumer;
import java.util.function.Supplier;

public class S2CSyncSessionPacket {
    private static volatile Consumer<S2CSyncSessionPacket> handler = pkt -> {};

    private final boolean active;
    private final int initiatorId;
    private final int targetId;
    private final ExecutionState state;
    private final int stateTicks;
    private final int maxStateTicks;
    private final float progress;
    private final float balance;
    private final float maxBalance;
    private final int debuffStacks;
    private final int enemyDir;
    private final int pendingEnemyDir;
    private final int enemyDirSwitchCountdown;
    private final boolean weaponExecute;
    private final int hitTick;
    private final ExecutionStyle executionStyle;
    private final int variantSeed;
    private final boolean woundOnly;
    private final boolean inPlaceCharge;

    public S2CSyncSessionPacket(
            boolean active,
            int initiatorId,
            int targetId,
            ExecutionState state,
            int stateTicks,
            int maxStateTicks,
            float progress,
            float balance,
            float maxBalance,
            int debuffStacks,
            int enemyDir,
            int pendingEnemyDir,
            int enemyDirSwitchCountdown,
            boolean weaponExecute,
            int hitTick
    ) {
        this(active, initiatorId, targetId, state, stateTicks, maxStateTicks, progress, balance, maxBalance,
                debuffStacks, enemyDir, pendingEnemyDir, enemyDirSwitchCountdown, weaponExecute, hitTick,
                weaponExecute ? ExecutionStyle.SWORD : ExecutionStyle.UNARMED, 0, false, false);
    }

    public S2CSyncSessionPacket(
            boolean active,
            int initiatorId,
            int targetId,
            ExecutionState state,
            int stateTicks,
            int maxStateTicks,
            float progress,
            float balance,
            float maxBalance,
            int debuffStacks,
            int enemyDir,
            int pendingEnemyDir,
            int enemyDirSwitchCountdown,
            boolean weaponExecute,
            int hitTick,
            ExecutionStyle executionStyle,
            int variantSeed
    ) {
        this(active, initiatorId, targetId, state, stateTicks, maxStateTicks, progress, balance, maxBalance,
                debuffStacks, enemyDir, pendingEnemyDir, enemyDirSwitchCountdown, weaponExecute, hitTick,
                executionStyle, variantSeed, false, false);
    }

    public S2CSyncSessionPacket(
            boolean active,
            int initiatorId,
            int targetId,
            ExecutionState state,
            int stateTicks,
            int maxStateTicks,
            float progress,
            float balance,
            float maxBalance,
            int debuffStacks,
            int enemyDir,
            int pendingEnemyDir,
            int enemyDirSwitchCountdown,
            boolean weaponExecute,
            int hitTick,
            ExecutionStyle executionStyle,
            int variantSeed,
            boolean woundOnly,
            boolean inPlaceCharge
    ) {
        this.active = active;
        this.initiatorId = initiatorId;
        this.targetId = targetId;
        this.state = state;
        this.stateTicks = stateTicks;
        this.maxStateTicks = maxStateTicks;
        this.progress = progress;
        this.balance = balance;
        this.maxBalance = maxBalance;
        this.debuffStacks = debuffStacks;
        this.enemyDir = enemyDir;
        this.pendingEnemyDir = pendingEnemyDir;
        this.enemyDirSwitchCountdown = enemyDirSwitchCountdown;
        this.weaponExecute = weaponExecute;
        this.hitTick = hitTick;
        this.executionStyle = executionStyle != null ? executionStyle : (weaponExecute ? ExecutionStyle.SWORD : ExecutionStyle.UNARMED);
        this.variantSeed = variantSeed;
        this.woundOnly = woundOnly;
        this.inPlaceCharge = inPlaceCharge;
    }

    public static S2CSyncSessionPacket inactive(int initiatorId, int targetId) {
        return new S2CSyncSessionPacket(
                false, initiatorId, targetId, ExecutionState.IDLE,
                0, 0, 0.0f, 0.0f, 100.0f, 0, 0, 0, 0, false, 0
        );
    }

    public boolean isActive() {
        return active;
    }

    public int getInitiatorId() {
        return initiatorId;
    }

    public int getTargetId() {
        return targetId;
    }

    public ExecutionState getState() {
        return state;
    }

    public int getStateTicks() {
        return stateTicks;
    }

    public int getMaxStateTicks() {
        return maxStateTicks;
    }

    public float getProgress() {
        return progress;
    }

    public float getBalance() {
        return balance;
    }

    public float getMaxBalance() {
        return maxBalance;
    }

    public int getDebuffStacks() {
        return debuffStacks;
    }

    public int getEnemyDir() {
        return enemyDir;
    }

    public int getPendingEnemyDir() {
        return pendingEnemyDir;
    }

    public int getEnemyDirSwitchCountdown() {
        return enemyDirSwitchCountdown;
    }

    public boolean isWeaponExecute() {
        return weaponExecute;
    }

    public int hitTick() {
        return hitTick;
    }

    public ExecutionStyle getExecutionStyle() {
        return executionStyle;
    }

    public int getVariantSeed() {
        return variantSeed;
    }

    public boolean isWoundOnly() {
        return woundOnly;
    }

    public boolean isInPlaceCharge() {
        return inPlaceCharge;
    }

    public static void setHandler(Consumer<S2CSyncSessionPacket> clientHandler) {
        handler = clientHandler != null ? clientHandler : pkt -> {};
    }

    public static void encode(S2CSyncSessionPacket pkt, FriendlyByteBuf buf) {
        buf.writeBoolean(pkt.active);
        buf.writeInt(pkt.initiatorId);
        buf.writeInt(pkt.targetId);
        buf.writeEnum(pkt.state);
        buf.writeVarInt(pkt.stateTicks);
        buf.writeVarInt(pkt.maxStateTicks);
        buf.writeFloat(pkt.progress);
        buf.writeFloat(pkt.balance);
        buf.writeFloat(pkt.maxBalance);
        buf.writeVarInt(pkt.debuffStacks);
        buf.writeByte(pkt.enemyDir);
        buf.writeByte(pkt.pendingEnemyDir);
        buf.writeVarInt(pkt.enemyDirSwitchCountdown);
        buf.writeBoolean(pkt.weaponExecute);
        buf.writeVarInt(pkt.hitTick);
        buf.writeEnum(pkt.executionStyle);
        buf.writeVarInt(pkt.variantSeed);
        buf.writeBoolean(pkt.woundOnly);
        buf.writeBoolean(pkt.inPlaceCharge);
    }

    public static S2CSyncSessionPacket decode(FriendlyByteBuf buf) {
        return new S2CSyncSessionPacket(
                buf.readBoolean(),
                buf.readInt(),
                buf.readInt(),
                buf.readEnum(ExecutionState.class),
                buf.readVarInt(),
                buf.readVarInt(),
                buf.readFloat(),
                buf.readFloat(),
                buf.readFloat(),
                buf.readVarInt(),
                buf.readByte(),
                buf.readByte(),
                buf.readVarInt(),
                buf.readBoolean(),
                buf.readVarInt(),
                buf.readEnum(ExecutionStyle.class),
                buf.readVarInt(),
                buf.readBoolean(),
                buf.readBoolean()
        );
    }

    public static void handle(S2CSyncSessionPacket pkt, Supplier<NetworkEvent.Context> ctxSupplier) {
        NetworkEvent.Context ctx = ctxSupplier.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> handler.accept(pkt)));
        ctx.setPacketHandled(true);
    }
}
