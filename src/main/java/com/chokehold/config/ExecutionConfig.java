package com.chokehold.config;

import net.minecraftforge.common.ForgeConfigSpec;

public final class ExecutionConfig {
    public static final ForgeConfigSpec SPEC;

    // Section 2: Trigger conditions & target filtering
    public static final ForgeConfigSpec.BooleanValue ENABLE_PVP_EXECUTION;
    public static final ForgeConfigSpec.IntValue COOLDOWN_TICKS;
    public static final ForgeConfigSpec.IntValue MIN_FOOD_LEVEL;
    public static final ForgeConfigSpec.IntValue FOOD_COST;
    public static final ForgeConfigSpec.DoubleValue MAX_VERTICAL_DIFF;
    public static final ForgeConfigSpec.DoubleValue MIN_HORIZONTAL_RANGE;
    public static final ForgeConfigSpec.DoubleValue BASE_HORIZONTAL_RANGE;
    public static final ForgeConfigSpec.DoubleValue MAX_HORIZONTAL_RANGE;
    public static final ForgeConfigSpec.DoubleValue PVP_BACKSTAB_ANGLE_DEGREES;
    public static final ForgeConfigSpec.BooleanValue REQUIRE_SNEAK_FOR_PVP;
    public static final ForgeConfigSpec.IntValue AGGRO_MEMORY_TICKS;
    public static final ForgeConfigSpec.DoubleValue HEIGHT_RATIO_MIN;
    public static final ForgeConfigSpec.DoubleValue HEIGHT_RATIO_MAX;
    public static final ForgeConfigSpec.BooleanValue ALLOW_ALL_QUALIFIED_MOBS;

    // Section 3: State machine timings & thresholds
    public static final ForgeConfigSpec.IntValue DASH_MIN_TICKS;
    public static final ForgeConfigSpec.IntValue DASH_MAX_TICKS;
    public static final ForgeConfigSpec.IntValue WHIFFED_TICKS;
    public static final ForgeConfigSpec.DoubleValue WHIFFED_SLOW_FACTOR;
    public static final ForgeConfigSpec.DoubleValue DASH_MISS_DISTANCE_THRESHOLD;
    public static final ForgeConfigSpec.DoubleValue GRAPPLE_OFFSET_DISTANCE;
    public static final ForgeConfigSpec.DoubleValue GRAPPLE_MAX_SEPARATION;
    public static final ForgeConfigSpec.IntValue GRAPPLE_TIMEOUT_TICKS;
    public static final ForgeConfigSpec.IntValue EXECUTING_DURATION_TICKS;
    public static final ForgeConfigSpec.IntValue EXECUTING_HIT_TICK;
    public static final ForgeConfigSpec.DoubleValue EXTERNAL_HIT_INTERRUPT_RATIO;
    public static final ForgeConfigSpec.DoubleValue EXTERNAL_HIT_BALANCE_MULTIPLIER;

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
                .defineInRange("baseHorizontalRange", 3.5, 1.0, 10.0);
        MAX_HORIZONTAL_RANGE = builder
                .comment("Maximum clamped horizontal execution range in blocks.")
                .defineInRange("maxHorizontalRange", 5.0, 1.0, 16.0);
        PVP_BACKSTAB_ANGLE_DEGREES = builder
                .comment("Rear blind-spot cone angle in degrees for PvP execution.")
                .defineInRange("pvpBackstabAngleDegrees", 120.0, 10.0, 180.0);
        REQUIRE_SNEAK_FOR_PVP = builder
                .comment("Require initiator to be sneaking when executing another player.")
                .define("requireSneakForPvp", true);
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
                .comment("Allow executing any non-blacklisted monster/enemy Mob within the valid height ratio (enables out-of-the-box support for modded humanoid mobs such as Spore).")
                .define("allowAllQualifiedMobs", true);
        builder.pop();

        builder.comment("State Machine Timings & Thresholds").push("state_machine");
        DASH_MIN_TICKS = builder
                .comment("Minimum dash duration in ticks.")
                .defineInRange("dashMinTicks", 6, 1, 40);
        DASH_MAX_TICKS = builder
                .comment("Maximum dash duration in ticks.")
                .defineInRange("dashMaxTicks", 10, 1, 60);
        WHIFFED_TICKS = builder
                .comment("Stagger duration in ticks when a dash whiffs.")
                .defineInRange("whiffedTicks", 12, 1, 60);
        WHIFFED_SLOW_FACTOR = builder
                .comment("Movement speed reduction factor during WHIFFED state.")
                .defineInRange("whiffedSlowFactor", 0.60, 0.0, 0.95);
        DASH_MISS_DISTANCE_THRESHOLD = builder
                .comment("Target displacement threshold in blocks at dash end to count as whiffed.")
                .defineInRange("dashMissDistanceThreshold", 1.0, 0.1, 5.0);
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
                .comment("Minimum grapple duration in ticks before EXECUTING can trigger.")
                .defineInRange("minGrappleTicks", 38, 0, 200);
        BALANCE_BASE = builder
                .comment("Base maximum balance threshold B_max.")
                .defineInRange("balanceBase", 50.0, 10.0, 500.0);
        BALANCE_HEALTH_MULTIPLIER = builder
                .comment("Initiator max-health multiplier added to B_max.")
                .defineInRange("balanceHealthMultiplier", 2.5, 0.0, 20.0);
        ENEMY_BASE_DRIFT = builder
                .comment("Base per-tick balance drift caused by enemy struggle.")
                .defineInRange("enemyBaseDrift", 1.8, 0.1, 20.0);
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
        builder.pop();

        builder.comment("Post-Execution Rewards (Survival & Disengagement)").push("rewards");
        REWARD_HEAL_MAX_HEALTH_RATIO = builder
                .comment("Fraction of initiator max health healed on successful execution kill (default 0.20 = 20%).")
                .defineInRange("rewardHealMaxHealthRatio", 0.20, 0.0, 1.0);
        REWARD_OVERFLOW_TO_SHIELD = builder
                .comment("Convert overflow healing above max health into temporary Absorption shield.")
                .define("rewardOverflowToShield", true);
        REWARD_SHIELD_MAX_HEALTH_RATIO = builder
                .comment("Maximum temporary Absorption shield from overflow heal, as a fraction of max health.")
                .defineInRange("rewardShieldMaxHealthRatio", 0.20, 0.0, 1.0);
        REWARD_SHIELD_DURATION_TICKS = builder
                .comment("Duration in ticks of the temporary Absorption shield (default 100 = 5.0s).")
                .defineInRange("rewardShieldDurationTicks", 100, 0, 1200);
        REWARD_RESISTANCE_DURATION_TICKS = builder
                .comment("Duration in ticks of Resistance I after a successful execution kill (default 60 = 3.0s).")
                .defineInRange("rewardResistanceDurationTicks", 60, 0, 1200);
        REWARD_SPEED_DURATION_TICKS = builder
                .comment("Duration in ticks of Speed I after a successful execution kill (default 60 = 3.0s).")
                .defineInRange("rewardSpeedDurationTicks", 60, 0, 1200);
        REWARD_FOOD_REFUND = builder
                .comment("Food level refunded on successful execution kill (default 2).")
                .defineInRange("rewardFoodRefund", 2, 0, 20);
        builder.pop();

        SPEC = builder.build();
    }

    private ExecutionConfig() {
    }
}
