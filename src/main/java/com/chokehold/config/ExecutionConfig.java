package com.chokehold.config;

import net.minecraftforge.common.ForgeConfigSpec;

public final class ExecutionConfig {
    public static final ForgeConfigSpec SPEC;

    // Section 2: Trigger conditions & target filtering
    public static final ForgeConfigSpec.BooleanValue ENABLE_PVP_EXECUTION;
    public static final ForgeConfigSpec.IntValue COOLDOWN_TICKS;
    public static final ForgeConfigSpec.IntValue SUCCESS_COOLDOWN_TICKS;
    public static final ForgeConfigSpec.IntValue MIN_FOOD_LEVEL;
    public static final ForgeConfigSpec.IntValue FOOD_COST;
    public static final ForgeConfigSpec.DoubleValue MAX_VERTICAL_DIFF;
    public static final ForgeConfigSpec.DoubleValue MIN_HORIZONTAL_RANGE;
    public static final ForgeConfigSpec.DoubleValue BASE_HORIZONTAL_RANGE;
    public static final ForgeConfigSpec.DoubleValue MAX_HORIZONTAL_RANGE;
    public static final ForgeConfigSpec.DoubleValue SERVER_RANGE_GRACE;
    public static final ForgeConfigSpec.DoubleValue PVP_BACKSTAB_ANGLE_DEGREES;
    public static final ForgeConfigSpec.BooleanValue REQUIRE_SNEAK_FOR_PVP;
    public static final ForgeConfigSpec.BooleanValue REQUIRE_SNEAK_OR_BACKSTAB_FOR_PVE;
    public static final ForgeConfigSpec.DoubleValue PVE_BACKSTAB_ANGLE_DEGREES;
    public static final ForgeConfigSpec.IntValue AGGRO_MEMORY_TICKS;
    public static final ForgeConfigSpec.DoubleValue HEIGHT_RATIO_MIN;
    public static final ForgeConfigSpec.DoubleValue HEIGHT_RATIO_MAX;
    public static final ForgeConfigSpec.BooleanValue ALLOW_ALL_QUALIFIED_MOBS;
    public static final ForgeConfigSpec.BooleanValue ENABLE_ALERT_NOISE;
    public static final ForgeConfigSpec.DoubleValue ALERT_NOISE_SCALE;

    // Section 3: State machine timings & thresholds
    public static final ForgeConfigSpec.IntValue DASH_MIN_TICKS;
    public static final ForgeConfigSpec.IntValue DASH_MAX_TICKS;
    public static final ForgeConfigSpec.IntValue WHIFFED_TICKS;
    public static final ForgeConfigSpec.DoubleValue WHIFFED_SLOW_FACTOR;
    public static final ForgeConfigSpec.DoubleValue DASH_MISS_DISTANCE_THRESHOLD;
    public static final ForgeConfigSpec.DoubleValue INSTANT_SNAP_DISTANCE;
    public static final ForgeConfigSpec.DoubleValue GRAPPLE_OFFSET_DISTANCE;
    public static final ForgeConfigSpec.DoubleValue GRAPPLE_MAX_SEPARATION;
    public static final ForgeConfigSpec.IntValue GRAPPLE_TIMEOUT_TICKS;
    public static final ForgeConfigSpec.IntValue EXECUTING_DURATION_TICKS;
    public static final ForgeConfigSpec.IntValue EXECUTING_HIT_TICK;
    public static final ForgeConfigSpec.DoubleValue EXTERNAL_HIT_INTERRUPT_RATIO;
    public static final ForgeConfigSpec.DoubleValue EXTERNAL_HIT_BALANCE_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue DASHING_DAMAGE_REDUCTION;
    public static final ForgeConfigSpec.BooleanValue EXECUTING_INVULNERABLE;
    public static final ForgeConfigSpec.DoubleValue EXECUTING_DAMAGE_REDUCTION;

    // Section 4: Combat formulas & balance
    public static final ForgeConfigSpec.IntValue DEBUFF_STACK_INTERVAL_TICKS;
    public static final ForgeConfigSpec.IntValue MAX_DEBUFF_STACKS;
    public static final ForgeConfigSpec.DoubleValue DEBUFF_ATTACK_REDUCTION_PER_STACK;
    public static final ForgeConfigSpec.DoubleValue DEBUFF_ATTACK_REDUCTION_MAX;
    public static final ForgeConfigSpec.DoubleValue DEBUFF_SPEED_REDUCTION_PER_STACK;
    public static final ForgeConfigSpec.DoubleValue DEBUFF_SPEED_REDUCTION_MAX;
    public static final ForgeConfigSpec.IntValue DEBUFF_RESIDUAL_TICKS;
    public static final ForgeConfigSpec.DoubleValue STACK_PROGRESS_HEALTH_FACTOR;
    public static final ForgeConfigSpec.DoubleValue STACK_PROGRESS_ATTACK_FACTOR;
    public static final ForgeConfigSpec.DoubleValue PLAYER_ATTACK_POWER_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue PROGRESS_VOLUME_BASE;
    public static final ForgeConfigSpec.DoubleValue PROGRESS_VOLUME_SCALE;
    public static final ForgeConfigSpec.IntValue MIN_GRAPPLE_TICKS;
    public static final ForgeConfigSpec.DoubleValue BALANCE_BASE;
    public static final ForgeConfigSpec.DoubleValue BALANCE_HEALTH_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue ENEMY_BASE_DRIFT;
    public static final ForgeConfigSpec.DoubleValue PLAYER_CONTROL_FORCE;
    public static final ForgeConfigSpec.IntValue ENEMY_DIR_SWITCH_MIN_TICKS;
    public static final ForgeConfigSpec.IntValue ENEMY_DIR_SWITCH_MAX_TICKS;
    public static final ForgeConfigSpec.IntValue ENEMY_DIR_WARNING_TICKS;

    // Section 4b: Lethal threshold, non-lethal heavy wound (direct damage + armor pen) & durability
    public static final ForgeConfigSpec.DoubleValue LETHAL_CAP_BASE;
    public static final ForgeConfigSpec.DoubleValue LETHAL_CAP_ATTACK_SCALE;
    public static final ForgeConfigSpec.DoubleValue WOUND_DAMAGE_MULTIPLIER;
    public static final ForgeConfigSpec.DoubleValue WOUND_ARMOR_PENETRATION;
    public static final ForgeConfigSpec.IntValue WOUND_DEBUFF_TICKS;
    public static final ForgeConfigSpec.DoubleValue DURABILITY_COST_SCALE;

    // Section 4c: Katana in-place iai charge & right-click Mikiri-Issen counter
    public static final ForgeConfigSpec.IntValue KATANA_CHARGE_TICKS;
    public static final ForgeConfigSpec.IntValue KATANA_PARRY_WINDOW_TICKS;
    public static final ForgeConfigSpec.IntValue KATANA_PARRY_FAIL_COOLDOWN_TICKS;
    public static final ForgeConfigSpec.IntValue KATANA_PARRY_SUCCESS_COOLDOWN_TICKS;
    public static final ForgeConfigSpec.IntValue KATANA_PARRY_FAIL_SLOW_TICKS;

    // Section 5: Post-execution rewards (survival & disengagement)
    public static final ForgeConfigSpec.DoubleValue REWARD_HEAL_MAX_HEALTH_RATIO;
    public static final ForgeConfigSpec.BooleanValue REWARD_OVERFLOW_TO_SHIELD;
    public static final ForgeConfigSpec.DoubleValue REWARD_SHIELD_MAX_HEALTH_RATIO;
    public static final ForgeConfigSpec.IntValue REWARD_SHIELD_DURATION_TICKS;
    public static final ForgeConfigSpec.IntValue REWARD_RESISTANCE_DURATION_TICKS;
    public static final ForgeConfigSpec.IntValue REWARD_SPEED_DURATION_TICKS;
    public static final ForgeConfigSpec.IntValue REWARD_FOOD_REFUND;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();

        builder.comment("Trigger Conditions & Target Filtering").push("trigger");
        ENABLE_PVP_EXECUTION = builder
                .comment("Allow executing other players from behind while sneaking.")
                .define("enablePvpExecution", true);
        COOLDOWN_TICKS = builder
                .comment("Cooldown in ticks after whiffing or failing a grapple (default 40 = 2.0s).")
                .defineInRange("cooldownTicks", 40, 0, 1200);
        SUCCESS_COOLDOWN_TICKS = builder
                .comment("Cooldown in ticks after a successful execution or heavy wound (default 80 = 4.0s).")
                .defineInRange("successCooldownTicks", 80, 0, 1200);
        MIN_FOOD_LEVEL = builder
                .comment("Minimum foodLevel required in survival/adventure mode to initiate an execution.")
                .defineInRange("minFoodLevel", 6, 0, 20);
        FOOD_COST = builder
                .comment("Food/saturation cost consumed when entering dash/grapple.")
                .defineInRange("foodCost", 2, 0, 20);
        MAX_VERTICAL_DIFF = builder
                .comment("Maximum vertical distance in blocks between initiator and target.")
                .defineInRange("maxVerticalDiff", 4.0, 1.0, 16.0);
        MIN_HORIZONTAL_RANGE = builder
                .comment("Minimum clamped horizontal execution range in blocks.")
                .defineInRange("minHorizontalRange", 2.5, 1.0, 10.0);
        BASE_HORIZONTAL_RANGE = builder
                .comment("Base horizontal execution range scaled by player movement speed.")
                .defineInRange("baseHorizontalRange", 4.2, 1.0, 10.0);
        MAX_HORIZONTAL_RANGE = builder
                .comment("Maximum clamped horizontal execution range in blocks.")
                .defineInRange("maxHorizontalRange", 6.0, 1.0, 16.0);
        SERVER_RANGE_GRACE = builder
                .comment("Extra horizontal range grace in blocks on server validation to absorb network/chase latency.")
                .defineInRange("serverRangeGrace", 0.65, 0.0, 2.0);
        PVP_BACKSTAB_ANGLE_DEGREES = builder
                .comment("Rear blind-spot cone angle in degrees for PvP execution.")
                .defineInRange("pvpBackstabAngleDegrees", 120.0, 10.0, 180.0);
        REQUIRE_SNEAK_FOR_PVP = builder
                .comment("Require initiator to be sneaking when executing another player.")
                .define("requireSneakForPvp", true);
        REQUIRE_SNEAK_OR_BACKSTAB_FOR_PVE = builder
                .comment("Require initiator to be either crouching or within the mob's rear blind spot for PvE stealth initiation.")
                .define("requireSneakOrBackstabForPve", true);
        PVE_BACKSTAB_ANGLE_DEGREES = builder
                .comment("Rear blind-spot cone angle in degrees for PvE execution when not crouching.")
                .defineInRange("pveBackstabAngleDegrees", 160.0, 30.0, 180.0);
        AGGRO_MEMORY_TICKS = builder
                .comment("Ticks since last hurt by initiator before an un-targeted mob can be executed.")
                .defineInRange("aggroMemoryTicks", 100, 0, 1200);
        HEIGHT_RATIO_MIN = builder
                .comment("Minimum target/player bounding-box height ratio (exclusive lower bound).")
                .defineInRange("heightRatioMin", 0.70, 0.1, 2.0);
        HEIGHT_RATIO_MAX = builder
                .comment("Maximum target/player bounding-box height ratio (exclusive upper bound).")
                .defineInRange("heightRatioMax", 1.85, 0.5, 5.0);
        ALLOW_ALL_QUALIFIED_MOBS = builder
                .comment("Allow executing any non-blacklisted monster/enemy Mob within the valid height ratio.")
                .define("allowAllQualifiedMobs", true);
        ENABLE_ALERT_NOISE = builder
                .comment("Alert nearby hostile mobs within the weapon's noise radius when an execution finisher lands.")
                .define("enableAlertNoise", true);
        ALERT_NOISE_SCALE = builder
                .comment("Global multiplier applied to weapon execution noise radius.")
                .defineInRange("alertNoiseScale", 1.0, 0.0, 3.0);
        builder.pop();

        builder.comment("State Machine Timings & Thresholds").push("state_machine");
        DASH_MIN_TICKS = builder
                .comment("Minimum dash duration in ticks.")
                .defineInRange("dashMinTicks", 4, 1, 40);
        DASH_MAX_TICKS = builder
                .comment("Maximum dash duration in ticks.")
                .defineInRange("dashMaxTicks", 7, 1, 60);
        WHIFFED_TICKS = builder
                .comment("Stagger duration in ticks when a dash whiffs.")
                .defineInRange("whiffedTicks", 12, 1, 60);
        WHIFFED_SLOW_FACTOR = builder
                .comment("Movement speed reduction factor during WHIFFED state.")
                .defineInRange("whiffedSlowFactor", 0.60, 0.0, 0.95);
        DASH_MISS_DISTANCE_THRESHOLD = builder
                .comment("Extreme target warp/displacement threshold in blocks during dash to abort homing and count as whiffed.")
                .defineInRange("dashMissDistanceThreshold", 3.5, 0.5, 12.0);
        INSTANT_SNAP_DISTANCE = builder
                .comment("Horizontal distance in blocks within which execution skips DASHING and snaps instantly behind target into GRAPPLING.")
                .defineInRange("instantSnapDistance", 1.8, 0.0, 4.0);
        GRAPPLE_OFFSET_DISTANCE = builder
                .comment("Distance in blocks behind target where initiator is positioned during grapple.")
                .defineInRange("grappleOffsetDistance", 0.45, 0.2, 2.0);
        GRAPPLE_MAX_SEPARATION = builder
                .comment("Maximum allowed separation in blocks during grapple before forced abort.")
                .defineInRange("grappleMaxSeparation", 2.5, 1.0, 10.0);
        GRAPPLE_TIMEOUT_TICKS = builder
                .comment("Maximum grapple duration in ticks before forced timeout abort.")
                .defineInRange("grappleTimeoutTicks", 600, 40, 6000);
        EXECUTING_DURATION_TICKS = builder
                .comment("Total duration in ticks of the EXECUTING finisher animation.")
                .defineInRange("executingDurationTicks", 30, 10, 100);
        EXECUTING_HIT_TICK = builder
                .comment("Tick within EXECUTING when lethal settlement and finisher impact occur.")
                .defineInRange("executingHitTick", 16, 1, 100);
        EXTERNAL_HIT_INTERRUPT_RATIO = builder
                .comment("Single-hit damage ratio of initiator max health that immediately breaks grapple.")
                .defineInRange("externalHitInterruptRatio", 0.35, 0.05, 1.0);
        EXTERNAL_HIT_BALANCE_MULTIPLIER = builder
                .comment("Multiplier converting external hit damage into balance shift.")
                .defineInRange("externalHitBalanceMultiplier", 6.0, 0.0, 50.0);
        DASHING_DAMAGE_REDUCTION = builder
                .comment("Damage reduction ratio while DASHING (0.50 = 50% damage reduction instead of full invulnerability).")
                .defineInRange("dashingDamageReduction", 0.50, 0.0, 1.0);
        EXECUTING_INVULNERABLE = builder
                .comment("If true, initiator is completely invulnerable during EXECUTING. If false, executingDamageReduction applies.")
                .define("executingInvulnerable", false);
        EXECUTING_DAMAGE_REDUCTION = builder
                .comment("Damage reduction ratio while EXECUTING when executingInvulnerable is false (default 0.80 = 80% reduction).")
                .defineInRange("executingDamageReduction", 0.80, 0.0, 1.0);
        builder.pop();

        builder.comment("Combat Formulas & Balance").push("combat");
        DEBUFF_STACK_INTERVAL_TICKS = builder
                .comment("Ticks per weakness/slowness debuff stack gained while grappling.")
                .defineInRange("debuffStackIntervalTicks", 8, 1, 100);
        MAX_DEBUFF_STACKS = builder
                .comment("Maximum debuff stacks.")
                .defineInRange("maxDebuffStacks", 30, 1, 60);
        DEBUFF_ATTACK_REDUCTION_PER_STACK = builder
                .comment("Attack damage reduction per debuff stack.")
                .defineInRange("debuffAttackReductionPerStack", 0.025, 0.0, 0.2);
        DEBUFF_ATTACK_REDUCTION_MAX = builder
                .comment("Maximum total attack damage reduction from debuff stacks.")
                .defineInRange("debuffAttackReductionMax", 0.75, 0.0, 0.99);
        DEBUFF_SPEED_REDUCTION_PER_STACK = builder
                .comment("Movement speed reduction per debuff stack.")
                .defineInRange("debuffSpeedReductionPerStack", 0.03, 0.0, 0.2);
        DEBUFF_SPEED_REDUCTION_MAX = builder
                .comment("Maximum total movement speed reduction from debuff stacks.")
                .defineInRange("debuffSpeedReductionMax", 0.80, 0.0, 0.99);
        DEBUFF_RESIDUAL_TICKS = builder
                .comment("Residual debuff duration in ticks after failed or cancelled grapple (default 80 = 4.0s).")
                .defineInRange("debuffResidualTicks", 80, 0, 1200);
        STACK_PROGRESS_HEALTH_FACTOR = builder
                .comment("Target max-health multiplier per debuff stack in progress formula.")
                .defineInRange("stackProgressHealthFactor", 0.042, 0.0, 1.0);
        STACK_PROGRESS_ATTACK_FACTOR = builder
                .comment("Initiator attack-damage multiplier per debuff stack in progress formula.")
                .defineInRange("stackProgressAttackFactor", 0.85, 0.0, 5.0);
        PLAYER_ATTACK_POWER_MULTIPLIER = builder
                .comment("Initiator attack-damage multiplier in progress formula.")
                .defineInRange("playerAttackPowerMultiplier", 1.75, 0.1, 10.0);
        PROGRESS_VOLUME_BASE = builder
                .comment("Base divisor in volume ratio term (progressVolumeBase + progressVolumeScale * R_vol).")
                .defineInRange("progressVolumeBase", 0.6, 0.1, 5.0);
        PROGRESS_VOLUME_SCALE = builder
                .comment("Volume ratio scale in divisor term.")
                .defineInRange("progressVolumeScale", 0.4, 0.0, 5.0);
        MIN_GRAPPLE_TICKS = builder
                .comment("Base minimum grapple duration in ticks before EXECUTING can trigger (scaled by weapon style).")
                .defineInRange("minGrappleTicks", 38, 0, 200);
        BALANCE_BASE = builder
                .comment("Base maximum balance threshold B_max.")
                .defineInRange("balanceBase", 50.0, 10.0, 500.0);
        BALANCE_HEALTH_MULTIPLIER = builder
                .comment("Initiator max-health multiplier added to B_max.")
                .defineInRange("balanceHealthMultiplier", 2.5, 0.0, 20.0);
        ENEMY_BASE_DRIFT = builder
                .comment("Base per-tick balance drift caused by enemy struggle.")
                .defineInRange("enemyBaseDrift", 1.85, 0.1, 20.0);
        PLAYER_CONTROL_FORCE = builder
                .comment("Per-tick balance counter-force applied by initiator A/D input.")
                .defineInRange("playerControlForce", 3.2, 0.1, 20.0);
        ENEMY_DIR_SWITCH_MIN_TICKS = builder
                .comment("Minimum ticks between enemy struggle direction switches.")
                .defineInRange("enemyDirSwitchMinTicks", 15, 5, 200);
        ENEMY_DIR_SWITCH_MAX_TICKS = builder
                .comment("Maximum ticks between enemy struggle direction switches.")
                .defineInRange("enemyDirSwitchMaxTicks", 30, 5, 200);
        ENEMY_DIR_WARNING_TICKS = builder
                .comment("Ticks in advance to warn client before enemy switches struggle direction.")
                .defineInRange("enemyDirWarningTicks", 5, 0, 40);

        LETHAL_CAP_BASE = builder
                .comment("Base target current-health threshold for instant lethal execution (40 HP unarmed baseline with attack scale).")
                .defineInRange("lethalCapBase", 36.0, 0.0, 500.0);
        LETHAL_CAP_ATTACK_SCALE = builder
                .comment("Multiplier on initiator attack damage added to the instant lethal execution threshold.")
                .defineInRange("lethalCapAttackScale", 4.0, 0.0, 50.0);
        WOUND_DAMAGE_MULTIPLIER = builder
                .comment("Direct damage multiplier applied on non-lethal heavy wound executions (no % max-HP scaling).")
                .defineInRange("woundDamageMultiplier", 2.2, 0.5, 20.0);
        WOUND_ARMOR_PENETRATION = builder
                .comment("Base armor-penetration ratio for non-lethal heavy wound direct damage (0.50 = ignores 50% of armor mitigation).")
                .defineInRange("woundArmorPenetration", 0.50, 0.0, 1.0);
        WOUND_DEBUFF_TICKS = builder
                .comment("Duration in ticks of Slowness/Weakness stagger inflicted by a heavy wound execution (default 80 = 4.0s).")
                .defineInRange("woundDebuffTicks", 80, 0, 600);
        DURABILITY_COST_SCALE = builder
                .comment("Multiplier on weapon durability consumed upon landing an execution or heavy wound.")
                .defineInRange("durabilityCostScale", 1.0, 0.0, 5.0);
        builder.pop();

        builder.comment("Katana Iai Charge & Right-Click Mikiri-Issen Counter").push("katana");
        KATANA_CHARGE_TICKS = builder
                .comment("In-place stealth iai charge duration in ticks for katana weapons before releasing flash strike (default 24 = 1.2s).")
                .defineInRange("katanaChargeTicks", 24, 6, 120);
        KATANA_PARRY_WINDOW_TICKS = builder
                .comment("Active Mikiri-Issen counter window in ticks after pressing Katana Parry (default 6 = 0.30s).")
                .defineInRange("katanaParryWindowTicks", 6, 2, 20);
        KATANA_PARRY_FAIL_COOLDOWN_TICKS = builder
                .comment("Long cooldown in ticks when a Katana Mikiri-Issen parry window expires without blocking a hit (default 120 = 6.0s).")
                .defineInRange("katanaParryFailCooldownTicks", 120, 10, 1200);
        KATANA_PARRY_SUCCESS_COOLDOWN_TICKS = builder
                .comment("Cooldown in ticks after successfully landing a Katana Mikiri-Issen counter (default 60 = 3.0s).")
                .defineInRange("katanaParrySuccessCooldownTicks", 60, 0, 1200);
        KATANA_PARRY_FAIL_SLOW_TICKS = builder
                .comment("Brief recovery slowness ticks after a whiffed Katana parry window (default 8 = 0.4s).")
                .defineInRange("katanaParryFailSlowTicks", 8, 0, 60);
        builder.pop();

        builder.comment("Post-Execution Rewards (Survival & Disengagement)").push("rewards");
        REWARD_HEAL_MAX_HEALTH_RATIO = builder
                .comment("Fraction of initiator max health healed on successful lethal execution kill (default 0.10 = 10%).")
                .defineInRange("rewardHealMaxHealthRatio", 0.10, 0.0, 1.0);
        REWARD_OVERFLOW_TO_SHIELD = builder
                .comment("Convert overflow healing above max health into temporary Absorption shield (default false for tighter balance).")
                .define("rewardOverflowToShield", false);
        REWARD_SHIELD_MAX_HEALTH_RATIO = builder
                .comment("Maximum temporary Absorption shield from overflow heal, as a fraction of max health.")
                .defineInRange("rewardShieldMaxHealthRatio", 0.12, 0.0, 1.0);
        REWARD_SHIELD_DURATION_TICKS = builder
                .comment("Duration in ticks of the temporary Absorption shield (default 60 = 3.0s).")
                .defineInRange("rewardShieldDurationTicks", 60, 0, 1200);
        REWARD_RESISTANCE_DURATION_TICKS = builder
                .comment("Duration in ticks of Resistance I after a successful execution kill (default 40 = 2.0s).")
                .defineInRange("rewardResistanceDurationTicks", 40, 0, 1200);
        REWARD_SPEED_DURATION_TICKS = builder
                .comment("Duration in ticks of Speed I after a successful execution kill (default 50 = 2.5s).")
                .defineInRange("rewardSpeedDurationTicks", 50, 0, 1200);
        REWARD_FOOD_REFUND = builder
                .comment("Food level refunded on successful execution kill (default 0 so food cost remains a real resource limiter).")
                .defineInRange("rewardFoodRefund", 0, 0, 20);
        builder.pop();

        SPEC = builder.build();
    }

    private ExecutionConfig() {
    }
}
