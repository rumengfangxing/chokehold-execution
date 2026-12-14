package com.chokehold.common.state;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ExecutionSessionTest {

    private ExecutionSession createSession() {
        return new ExecutionSession(
                UUID.randomUUID(),
                UUID.randomUUID(),
                1,
                2,
                8,
                Vec3.ZERO,
                new Vec3(0, 0, 2),
                100.0
        );
    }

    @Test
    void enemyDirectionPreWarnsAndSwitches() {
        ExecutionSession session = createSession();
        session.setState(ExecutionState.GRAPPLING, 600);
        session.setEnemyDir(1);
        session.setEnemyDirSwitchCountdown(7);

        // Tick 1 -> countdown 6 (> 5, no warning)
        stepDefault(session, 5, 2, 20, false, 1.8);
        assertEquals(0, session.getPendingEnemyDir());
        assertEquals(1, session.getEnemyDir());

        // Tick 2 -> countdown 5 (<= 5, warning active)
        stepDefault(session, 5, 2, 20, false, 1.8);
        assertEquals(-1, session.getPendingEnemyDir());
        assertEquals(1, session.getEnemyDir());

        // Advance 5 more ticks -> countdown hits 0 and flips direction
        for (int i = 0; i < 5; i++) {
            stepDefault(session, 5, 2, 20, false, 1.8);
        }
        assertEquals(-1, session.getEnemyDir());
        assertEquals(0, session.getPendingEnemyDir());
        assertTrue(session.getEnemyDirSwitchCountdown() >= 15 && session.getEnemyDirSwitchCountdown() <= 30);
    }

    @Test
    void debuffStacksIncrementEveryEightTicksUpToMax() {
        ExecutionSession session = createSession();
        session.setState(ExecutionState.GRAPPLING, 600);
        session.setEnemyDir(1);
        session.setEnemyDirSwitchCountdown(100);
        for (int t = 1; t <= 8; t++) {
            session.incrementStateTicks();
            assertTrue(stepDefault(session, 1, 2, 200, false, 0.0));
        }
        assertEquals(1, session.getDebuffStacks());
    }

    @Test
    void centerRecoveryGrantsVirtualStackTickBonus() {
        ExecutionSession session = createSession();
        session.setState(ExecutionState.GRAPPLING, 600);
        session.setEnemyDir(1);
        session.setEnemyDirSwitchCountdown(100);
        // Place balance just outside 25% center zone (26.0 >= 25.0)
        session.setBalance(26.0);
        session.setInitiatorInput(true, false); // hold A (-3.2)

        stepDefault(session, 1, 2, 200, false, 0.0);
        // Balance moved from 26.0 to 22.8 (< 25.0), so +2 snap-back bonus + 1 normal tick = 3
        assertEquals(3, session.getStackTimerTicks());
    }

    @Test
    void centerHoldAcceleratesStackGainEveryTwoTicks() {
        ExecutionSession session = createSession();
        session.setState(ExecutionState.GRAPPLING, 600);
        session.setEnemyDir(1);
        session.setEnemyDirSwitchCountdown(100);
        session.setBalance(0.0);
        session.setInitiatorInput(true, false); // actively holding A in center

        for (int t = 1; t <= 4; t++) {
            session.incrementStateTicks();
            assertTrue(stepDefault(session, 1, 2, 200, false, 1.8));
        }
        // 4 normal ticks + 2 bonus ticks (at centerHoldTicks 2 and 4) = 6
        assertEquals(6, session.getStackTimerTicks());
    }

    @Test
    void centerControlNoticeablySpeedsUpChokeCompletion() {
        int passive60Hp = simulateSessionTicks(60.0, 7.0, false);
        int active60Hp = simulateSessionTicks(60.0, 7.0, true);
        int passive20Hp = simulateSessionTicks(20.0, 5.0, false);

        assertTrue(passive20Hp >= 38 && passive20Hp <= 55, "20 HP passive ticks: " + passive20Hp);
        assertTrue(passive60Hp >= 45 && passive60Hp <= 80, "60 HP passive ticks: " + passive60Hp);
        assertTrue(active60Hp < passive60Hp, "Active center control (" + active60Hp + ") should be faster than passive (" + passive60Hp + ")");
    }

    @Test
    void balanceBreakReturnsFalse() {
        ExecutionSession session = createSession();
        session.setState(ExecutionState.GRAPPLING, 600);
        session.setEnemyDir(1);
        session.setEnemyDirSwitchCountdown(100);
        session.setBalance(99.5);

        boolean ok = stepDefault(session, 5, 5, 20, false, 1.8);
        assertFalse(ok);
    }

    @Test
    void pvpTargetInputDirectlyDrivesEnemyDir() {
        ExecutionSession session = createSession();
        session.setState(ExecutionState.GRAPPLING, 600);
        session.setTargetInput(true, false);

        stepDefault(session, 5, 5, 20, true, 1.8);
        assertEquals(-1, session.getEnemyDir());
    }

    private int simulateSessionTicks(double targetMaxHp, double playerAtk, boolean holdCenter) {
        ExecutionSession session = createSession();
        session.setState(ExecutionState.GRAPPLING, 600);
        session.setEnemyDir(1);
        session.setEnemyDirSwitchCountdown(100);

        for (int t = 1; t <= 200; t++) {
            session.incrementStateTicks();
            if (holdCenter) {
                // Simulate skilled A/D control keeping balance inside the center zone
                double bal = session.getBalance();
                if (bal > 2.0) {
                    session.setInitiatorInput(true, false);
                } else if (bal < -2.0) {
                    session.setInitiatorInput(false, true);
                } else {
                    session.setInitiatorInput(session.getEnemyDir() > 0, session.getEnemyDir() < 0);
                }
            }
            assertTrue(stepDefault(session, playerAtk, 2.0, targetMaxHp, false, holdCenter ? 1.8 : 0.0));
            if (session.getProgress() >= 1.0f && t >= 38) {
                return t;
            }
        }
        return -1;
    }

    private boolean stepDefault(
            ExecutionSession session,
            double playerAtk,
            double targetAtk,
            double targetMaxHp,
            boolean isPvp,
            double baseDrift
    ) {
        return session.stepGrapplePhysics(
                playerAtk, targetAtk, 1.0, 1.0, targetMaxHp, isPvp,
                8, 30, 38, baseDrift, 3.2, 15, 30, 5,
                0.042, 0.85, 1.75, 0.6, 0.4
        );
    }
}
