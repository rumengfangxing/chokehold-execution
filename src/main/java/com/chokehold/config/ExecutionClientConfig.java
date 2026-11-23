package com.chokehold.config;

import net.minecraftforge.common.ForgeConfigSpec;

public final class ExecutionClientConfig {
    public static final ForgeConfigSpec SPEC;

    public static final ForgeConfigSpec.DoubleValue CAMERA_SHAKE_INTENSITY;
    public static final ForgeConfigSpec.BooleanValue ENABLE_CAMERA_ROLL;
    public static final ForgeConfigSpec.BooleanValue ENABLE_CAMERA_FOV_EFFECTS;
    public static final ForgeConfigSpec.BooleanValue ENABLE_FINISHER_HITSTOP;

    static {
        ForgeConfigSpec.Builder builder = new ForgeConfigSpec.Builder();

        builder.comment("Client Camera & Visual Effects").push("client");
        CAMERA_SHAKE_INTENSITY = builder
                .comment("Multiplier for camera trauma shake intensity (0.0 disables shake).")
                .defineInRange("cameraShakeIntensity", 1.0, 0.0, 2.0);
        ENABLE_CAMERA_ROLL = builder
                .comment("Enable dynamic Dutch-angle camera roll driven by grapple balance.")
                .define("enableCameraRoll", true);
        ENABLE_CAMERA_FOV_EFFECTS = builder
                .comment("Enable dynamic FOV push and kick effects during dash, grapple, and finisher.")
                .define("enableCameraFovEffects", true);
        ENABLE_FINISHER_HITSTOP = builder
                .comment("Enable 3-tick client-side visual hitstop on finisher impact.")
                .define("enableFinisherHitstop", true);
        builder.pop();

        SPEC = builder.build();
    }

    private ExecutionClientConfig() {
    }
}
