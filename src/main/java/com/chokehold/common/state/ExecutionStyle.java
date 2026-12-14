package com.chokehold.common.state;

/**
 * Finisher choreography style resolved from the initiator's held weapon(s)
 * (with soft Better Combat integration when installed).
 */
public enum ExecutionStyle {
    /** Bare-handed rear naked chokehold into explosive neck snap & cold push-away. */
    UNARMED("unarmed_neck_snap", false),
    /** One-handed sword / katana / cutlass: shoulder pull, close diagonal slash, blade flick recovery. */
    SWORD("sword_execute", true),
    /** Dagger / knife / claw / dual-wield: rapid close-quarters rib stab + throat draw two-beat combo. */
    DAGGER("dagger_execute", true),
    /** Axe / claymore / greatsword / warhammer: knee-drop suppression into heavy overhead cleave. */
    HEAVY("heavy_execute", true),
    /** Spear / trident / halberd / glaive / scythe: low sweep takedown, throat pause, crisp impale. */
    POLEARM("polearm_execute", true);

    private final String clipId;
    private final boolean weapon;

    ExecutionStyle(String clipId, boolean weapon) {
        this.clipId = clipId;
        this.weapon = weapon;
    }

    public String getClipId() {
        return clipId;
    }

    public boolean isWeapon() {
        return weapon;
    }
}
