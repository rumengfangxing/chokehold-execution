package com.chokehold.mixin;

import com.chokehold.client.ExecutionCameraController;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow
    private boolean detached;

    @Shadow
    protected abstract void setPosition(double x, double y, double z);

    @Shadow
    protected abstract void setRotation(float yRot, float xRot);

    @Shadow
    public abstract Vec3 getPosition();

    @Shadow
    public abstract float getYRot();

    @Shadow
    public abstract float getXRot();

    @Inject(method = "setup", at = @At("TAIL"))
    private void chokehold$setupSideCamera(
            BlockGetter level,
            Entity entity,
            boolean detached,
            boolean thirdPersonReverse,
            float partialTick,
            CallbackInfo ci
    ) {
        ExecutionCameraController.onCameraSetup(
                level,
                entity,
                partialTick,
                this.getPosition(),
                this.getYRot(),
                this.getXRot(),
                (x, y, z, yRot, xRot, forceDetached) -> {
                    this.setPosition(x, y, z);
                    this.setRotation(yRot, xRot);
                    if (forceDetached) {
                        this.detached = true;
                    }
                }
        );
    }
}
