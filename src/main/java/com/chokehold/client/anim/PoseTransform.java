package com.chokehold.client.anim;

import net.minecraft.util.Mth;

/**
 * 6-DOF transform for either a HumanoidModel bone (rotations in radians, local pivot offset)
 * or an entity-level PoseStack root motion offset (rotations in degrees, translation in blocks).
 */
public record PoseTransform(
        float rotX,
        float rotY,
        float rotZ,
        float posX,
        float posY,
        float posZ
) {
    public static final PoseTransform IDENTITY = new PoseTransform(0, 0, 0, 0, 0, 0);

    public PoseTransform lerp(PoseTransform target, float t) {
        return new PoseTransform(
                Mth.lerp(t, rotX, target.rotX),
                Mth.lerp(t, rotY, target.rotY),
                Mth.lerp(t, rotZ, target.rotZ),
                Mth.lerp(t, posX, target.posX),
                Mth.lerp(t, posY, target.posY),
                Mth.lerp(t, posZ, target.posZ)
        );
    }

    public boolean isIdentity() {
        return Math.abs(rotX) < 1e-4f
                && Math.abs(rotY) < 1e-4f
                && Math.abs(rotZ) < 1e-4f
                && Math.abs(posX) < 1e-4f
                && Math.abs(posY) < 1e-4f
                && Math.abs(posZ) < 1e-4f;
    }
}
