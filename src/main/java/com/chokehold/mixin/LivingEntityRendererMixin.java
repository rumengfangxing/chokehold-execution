package com.chokehold.mixin;

import com.chokehold.client.ExecutionAnimationHandler;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Hooks after {@link EntityModel#setupAnim} inside {@link LivingEntityRenderer#render}
 * so execution poses override subclass arm/head/leg adjustments (e.g. Zombie, Skeleton, Piglin, Player).
 */
@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin<T extends LivingEntity, M extends EntityModel<T>> {
    @Shadow
    protected M model;

    @Shadow
    protected abstract float getBob(T livingBase, float partialTick);

    @Inject(
            method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/model/EntityModel;setupAnim(Lnet/minecraft/world/entity/Entity;FFFFF)V",
                    shift = At.Shift.AFTER
            )
    )
    private void chokehold$applyExecutionAnim(
            T entity,
            float entityYaw,
            float partialTicks,
            PoseStack poseStack,
            MultiBufferSource buffer,
            int packedLight,
            CallbackInfo ci
    ) {
        float ageInTicks = this.getBob(entity, partialTicks);
        if (this.model instanceof HumanoidModel<?> humanoid) {
            ExecutionAnimationHandler.applyExecutionPose(humanoid, entity, ageInTicks);
        } else if (this.model instanceof HierarchicalModel<?> hierarchical) {
            ExecutionAnimationHandler.applyHierarchicalPose(hierarchical, entity, ageInTicks);
        }
    }
}
