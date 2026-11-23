package com.chokehold.client;

import com.chokehold.common.network.C2STryExecutePacket;
import com.chokehold.common.network.NetworkHandler;
import com.chokehold.common.state.ExecutionState;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.settings.KeyConflictContext;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;
import java.util.List;

public final class ExecutionKeybinds {
    private static final double MAX_SEARCH_RANGE = 5.0;
    private static final double MIN_LOOK_DOT = 0.5;

    public static final KeyMapping EXECUTE_KEY = new KeyMapping(
            "key.chokehold_execution.execute",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_V,
            "key.categories.chokehold_execution"
    );

    private ExecutionKeybinds() {
    }

    public static void onClientTick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.screen != null) {
            while (EXECUTE_KEY.consumeClick()) {
                // Drain clicks while GUI is open or player is unavailable
            }
            return;
        }

        while (EXECUTE_KEY.consumeClick()) {
            if (ClientExecutionCache.getLocalState() != ExecutionState.IDLE) {
                continue;
            }
            LivingEntity target = findBestTarget(player);
            if (target != null) {
                NetworkHandler.sendToServer(new C2STryExecutePacket(target.getId()));
            }
        }
    }

    @Nullable
    private static LivingEntity findBestTarget(LocalPlayer player) {
        Vec3 eyePos = player.getEyePosition();
        Vec3 lookVec = player.getLookAngle().normalize();
        AABB searchBox = player.getBoundingBox().inflate(MAX_SEARCH_RANGE);

        List<LivingEntity> candidates = player.level().getEntitiesOfClass(
                LivingEntity.class,
                searchBox,
                entity -> entity != player && entity.isAlive() && !entity.isSpectator()
        );

        LivingEntity bestTarget = null;
        double bestScore = Double.NEGATIVE_INFINITY;

        for (LivingEntity candidate : candidates) {
            double dist = player.distanceTo(candidate);
            if (dist > MAX_SEARCH_RANGE) {
                continue;
            }

            Vec3 toTarget = candidate.getBoundingBox().getCenter().subtract(eyePos);
            double len = toTarget.length();
            if (len < 1.0e-4) {
                continue;
            }

            double dot = lookVec.dot(toTarget.scale(1.0 / len));
            if (dot < MIN_LOOK_DOT) {
                continue;
            }

            double score = dot - (dist / MAX_SEARCH_RANGE) * 0.25;
            if (score > bestScore) {
                bestScore = score;
                bestTarget = candidate;
            }
        }

        return bestTarget;
    }
}
