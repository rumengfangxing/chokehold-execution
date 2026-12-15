package com.chokehold.common.state;

import com.chokehold.common.network.C2STryExecutePacket;
import com.chokehold.common.network.S2CSyncSessionPacket;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ExecutionManagerTest {

    private ExecutionSession createSession() {
        return new ExecutionSession(
                UUID.randomUUID(),
                UUID.randomUUID(),
                10,
                20,
                8,
                Vec3.ZERO,
                new Vec3(0, 0, 2),
                100.0
        );
    }

    @Test
    void postLethalExecutingSessionDoesNotAbortOnTargetLoss() {
        ExecutionSession session = createSession();

        session.setState(ExecutionState.DASHING, 8);
        assertFalse(session.shouldValidateTargetAlive());

        session.setState(ExecutionState.WHIFFED, 12);
        assertFalse(session.shouldValidateTargetAlive());

        session.setState(ExecutionState.GRAPPLING, 600);
        assertTrue(session.shouldValidateTargetAlive());

        session.setState(ExecutionState.EXECUTING, 26);
        session.setLethalSettled(false);
        assertTrue(session.shouldValidateTargetAlive());

        session.setLethalSettled(true);
        assertFalse(session.shouldValidateTargetAlive());
    }

    @Test
    void postLethalExecutingSkipsTargetControlWhenTargetDeadOrRemoved() {
        ExecutionSession session = createSession();
        session.setState(ExecutionState.EXECUTING, 26);

        session.setLethalSettled(false);
        assertTrue(session.shouldControlExecutingEntities(true));

        session.setLethalSettled(true);
        assertFalse(session.shouldControlExecutingEntities(false));
        assertTrue(session.shouldControlExecutingEntities(true));
    }

    @Test
    void tryExecutePacketEncodesAndCapsUpToThreeCandidates() {
        C2STryExecutePacket single = new C2STryExecutePacket(42);
        assertArrayEquals(new int[]{42}, single.getTargetEntityIds());

        C2STryExecutePacket multi = new C2STryExecutePacket(11, 22, 33, 44);
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        C2STryExecutePacket.encode(multi, buf);
        C2STryExecutePacket decoded = C2STryExecutePacket.decode(buf);

        assertArrayEquals(new int[]{11, 22, 33}, decoded.getTargetEntityIds());
    }

    @Test
    void syncSessionPacketRoundTripsHitTickAndFlags() {
        ExecutionSession session = createSession();
        session.setExecutionStyle(ExecutionStyle.KATANA);
        session.setWoundOnly(true);
        session.setInPlaceCharge(true);
        session.setState(ExecutionState.EXECUTING, 26);
        S2CSyncSessionPacket pkt = session.toSyncPacket(true, 18);

        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        S2CSyncSessionPacket.encode(pkt, buf);
        S2CSyncSessionPacket decoded = S2CSyncSessionPacket.decode(buf);

        assertTrue(decoded.isActive());
        assertEquals(ExecutionState.EXECUTING, decoded.getState());
        assertEquals(ExecutionStyle.KATANA, decoded.getExecutionStyle());
        assertEquals(18, decoded.hitTick());
        assertTrue(decoded.isWoundOnly());
        assertTrue(decoded.isInPlaceCharge());
    }
}
