package com.chokehold.config;

import net.minecraftforge.common.ForgeConfigSpec;

public final class ExecutionClientConfig {
    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.DoubleValue CAMERA_SHAKE_INTENSITY;
    public static final ForgeConfigSpec.BooleanValue ENABLE_CAMERA_ROLL;
    public static final ForgeConfigSpec.BooleanValue ENABLE_CAMERA_FOV_EFFECTS;
    public static final ForgeConfigSpec.BooleanValue ENABLE_FINISHER_HITSTOP;
    public static final ForgeConfigSpec.BooleanValue ENABLE_EXECUTE_PROMPT;
    public static final ForgeConfigSpec.BooleanValue ENABLE_EXECUTE_TARGET_MARKER;
    public static final ForgeConfigSpec.BooleanValue ENABLE_EXECUTE_FAIL_HINT;
    public static final ForgeConfigSpec.BooleanValue ENABLE_BLOOD_PARTICLES;
    public static final ForgeConfigSpec.BooleanValue ENABLE_CINEMATIC_LETTERBOX;
    public static final ForgeConfigSpec.BooleanValue ENABLE_WORLD_SLASH_VFX;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();

        builder.comment("Client Camera & Visual Effects").push("client");
        CAMERA_SHAKE_INTENSITY = builder
                .comment("Multiplier for camera trauma shake intensity (0.0 disables shake).")
                .defineInRange("cameraShakeIntensity", 1.0, 0.0, 2.0);
        ENABLE_CAMERA_ROLL = builder
                .comment("Enable dynamic Dutch-angle camera roll driven by grapple balance and finisher torque.")
                .define("enableCameraRoll", true);
        ENABLE_CAMERA_FOV_EFFECTS = builder
                .comment("Enable dynamic FOV push and kick effects during dash, grapple, and finisher.")
                .define("enableCameraFovEffects", true);
        ENABLE_FINISHER_HITSTOP = builder
                .comment("Enable brief client-side visual hitstop on finisher impact.")
                .define("enableFinisherHitstop", true);
        ENABLE_EXECUTE_PROMPT = builder
                .comment("Show a keybind prompt below the crosshair when an execution target is ready.")
                .define("enableExecutePrompt", true);
        ENABLE_EXECUTE_TARGET_MARKER = builder
                .comment("Show a tactical lock-on reticle on the best executable target.")
                .define("enableExecuteTargetMarker", true);
        ENABLE_EXECUTE_FAIL_HINT = builder
                .comment("Show a brief ActionBar reason when pressing the execute key cannot trigger.")
                .define("enableExecuteFailHint", true);
        ENABLE_BLOOD_PARTICLES = builder
                .comment("Enable realistic dark-crimson blood mist, impact splatter, and blade-flick droplet particles during executions.")
                .define("enableBloodParticles", true);
        ENABLE_CINEMATIC_LETTERBOX = builder
                .comment("Enable subtle top/bottom cinematic letterbox bars during grapple and execution.")
                .define("enableCinematicLetterbox", true);
        ENABLE_WORLD_SLASH_VFX = builder
                .comment("Enable restrained 3D metallic slash glint and shockwave ring effects during finishers.")
                .define("enableWorldSlashVfx", true);
        builder.pop();

        SPEC = builder.build();
    }

    private ExecutionClientConfig() {
    }
}
