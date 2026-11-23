package com.chokehold.common.state;

public enum ExecutionState {
    IDLE,
    DASHING,
    WHIFFED,
    GRAPPLING,
    EXECUTING;

    public boolean isActive() {
        return this != IDLE;
    }
}
