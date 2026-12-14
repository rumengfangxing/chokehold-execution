package com.chokehold.common.combat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ExecutionLethalHandlerTest {

    @Test
    void deathPreventedKeepsPositiveCurrentHealth() {
        assertEquals(6.5F, ExecutionLethalHandler.DeathPrevention.resolveHealth(20.0F, 6.5F));
    }

    @Test
    void deathPreventedRestoresPreviousHealthWhenCurrentIsZeroOrNegative() {
        assertEquals(14.0F, ExecutionLethalHandler.DeathPrevention.resolveHealth(14.0F, 0.0F));
        assertEquals(14.0F, ExecutionLethalHandler.DeathPrevention.resolveHealth(14.0F, -3.0F));
    }

    @Test
    void deathPreventedClampsMinimumHealthToOne() {
        assertEquals(1.0F, ExecutionLethalHandler.DeathPrevention.resolveHealth(0.0F, 0.0F));
        assertEquals(1.0F, ExecutionLethalHandler.DeathPrevention.resolveHealth(0.5F, 0.0F));
        assertEquals(1.0F, ExecutionLethalHandler.DeathPrevention.resolveHealth(10.0F, 0.5F));
    }
}
