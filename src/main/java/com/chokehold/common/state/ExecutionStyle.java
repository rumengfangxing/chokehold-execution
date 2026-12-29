package com.chokehold.common.state;

/**
 * Finisher choreography and combat-balance profile resolved from the initiator's held weapon(s)
 * (with soft Better Combat integration when installed).
 */
public enum ExecutionStyle {
    /** Bare-handed rear naked chokehold into explosive neck snap & cold push-away (40 HP baseline lethal cap). */
    UNARMED("unarmed_neck_snap", false, 0.92, -0.25, 1.00, 1.00, 0.00, 3.5, 0),
    /** One-handed sword / cutlass: balanced stealth execution benchmark. */
    SWORD("sword_execute", true, 1.00, 0.00, 1.05, 1.00, 0.05, 7.5, 3),
    /** Dagger / knife / claw / dual-wield: fastest, quietest trash-clear; lower lethal cap. */
    DAGGER("dagger_execute", true, 1.30, 0.00, 0.90, 0.90, 0.10, 4.5, 2),
    /** Axe / claymore / greatsword / warhammer: highest lethal cap & armor pen, loud & slower grapple. */
    HEAVY("heavy_execute", true, 0.82, -0.20, 1.40, 1.30, 0.20, 12.0, 5),
    /** Spear / trident / halberd / glaive / scythe: extended initiation range, mid-high noise. */
    POLEARM("polearm_execute", true, 0.95, 0.80, 1.15, 1.10, 0.12, 9.0, 4),
    /** Katana / uchigatana / tachi: in-place iai charge (no grapple) & right-click Mikiri-Issen counter. */
    KATANA("katana_iai_flash", true, 1.25, 0.55, 1.10, 1.25, 0.15, 6.0, 3);

    private final String clipId;
    private final boolean weapon;
    private final double grappleSpeedMultiplier;
    private final double rangeBonus;
    private final double lethalMultiplier;
    private final double woundMultiplier;
    private final double armorPenBonus;
    private final double noiseRadius;
    private final int durabilityCost;

    ExecutionStyle(
            String clipId,
            boolean weapon,
            double grappleSpeedMultiplier,
            double rangeBonus,
            double lethalMultiplier,
            double woundMultiplier,
            double armorPenBonus,
            double noiseRadius,
            int durabilityCost
    ) {
        this.clipId = clipId;
        this.weapon = weapon;
        this.grappleSpeedMultiplier = grappleSpeedMultiplier;
        this.rangeBonus = rangeBonus;
        this.lethalMultiplier = lethalMultiplier;
        this.woundMultiplier = woundMultiplier;
        this.armorPenBonus = armorPenBonus;
        this.noiseRadius = noiseRadius;
        this.durabilityCost = durabilityCost;
    }

    public String getClipId() {
        return clipId;
    }

    public boolean isWeapon() {
        return weapon;
    }

    public double getGrappleSpeedMultiplier() {
        return grappleSpeedMultiplier;
    }

    public double getRangeBonus() {
        return rangeBonus;
    }

    public double getLethalMultiplier() {
        return lethalMultiplier;
    }

    public double getWoundMultiplier() {
        return woundMultiplier;
    }

    public double getArmorPenBonus() {
        return armorPenBonus;
    }

    public double getNoiseRadius() {
        return noiseRadius;
    }

    public int getDurabilityCost() {
        return durabilityCost;
    }

    public boolean usesInPlaceCharge() {
        return this == KATANA;
    }
}
