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
    void debuffStacksIncrementEveryTenTicksUpToMax() {
        ExecutionSession session = createSession();
        session.setState(ExecutionState.GRAPPLING, 600);
        session.setEnemyDir(1);
        session.setEnemyDirSwitchCountdown(100);
        // Counter-hold left slightly? No, test with 0 drift by setting baseDrift=0
        for (int t = 1; t <= 10; t++) {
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
        // Balance moved from 26.0 to 22.8 (< 25.0), so +1 bonus +1 normal tick = 2
        assertEquals(2, session.getStackTimerTicks());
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
                10, 20, 24, baseDrift, 3.2, 15, 30, 5,
                0.06, 0.35, 2.0, 0.6, 0.4
        );
    }
}
