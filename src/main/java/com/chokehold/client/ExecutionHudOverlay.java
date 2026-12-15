package com.chokehold.client;

import com.chokehold.ChokeholdMod;
import com.chokehold.common.state.ExecutionState;
import com.chokehold.config.ExecutionClientConfig;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;
import org.joml.Vector3f;

public class ExecutionHudOverlay implements IGuiOverlay {
    private static final ResourceLocation GRAPPLE_HUD_TEX =
            new ResourceLocation(ChokeholdMod.MOD_ID, "textures/gui/grapple_hud.png");
    private static final ResourceLocation GRAPPLE_VIGNETTE_TEX =
            new ResourceLocation(ChokeholdMod.MOD_ID, "textures/misc/grapple_vignette.png");
    private static final ResourceLocation IMPACT_FLASH_TEX =
            new ResourceLocation(ChokeholdMod.MOD_ID, "textures/misc/impact_flash.png");

    private static final int BAR_WIDTH = 160;
    private static final int BALANCE_HEIGHT = 10;
    private static final int PROGRESS_HEIGHT = 6;
    private static final int DANGER_ZONE_WIDTH = (int) (BAR_WIDTH * 0.20f);

    private static volatile boolean hasGrappleHudTex = false;
    private static volatile boolean hasGrappleVignetteTex = false;
    private static volatile boolean hasImpactFlashTex = false;

    private static float previewFade = 0.0f;
    private static float letterboxFade = 0.0f;
    private static float smoothedBalance = 0.0f;
    private static long lastFrameNanos = 0L;
    private static int lastPreviewTargetId = -1;

    public static void reset() {
        letterboxFade = 0.0f;
        previewFade = 0.0f;
        smoothedBalance = 0.0f;
        lastPreviewTargetId = -1;
        lastFrameNanos = 0L;
    }

    public static void reloadResourceFlags(ResourceManager resourceManager) {
        hasGrappleHudTex = resourceManager.getResource(GRAPPLE_HUD_TEX).isPresent();
        hasGrappleVignetteTex = resourceManager.getResource(GRAPPLE_VIGNETTE_TEX).isPresent();
        hasImpactFlashTex = resourceManager.getResource(IMPACT_FLASH_TEX).isPresent();
    }

    @Override
    public void render(ForgeGui gui, GuiGraphics guiGraphics, float partialTick, int screenWidth, int screenHeight) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui) {
            return;
        }

        long now = System.nanoTime();
        float dt = lastFrameNanos == 0L ? 0.016f : Mth.clamp((now - lastFrameNanos) / 1_000_000_000.0f, 0.001f, 0.1f);
        lastFrameNanos = now;

        ClientExecutionCache.SessionSnapshot session = ClientExecutionCache.getLocalSession();
        boolean unawareChargeTarget = ClientExecutionCache.isLocalPlayerUnawareChargeTarget();
        boolean inCinematic = !unawareChargeTarget && session != null && session.active()
                && (session.state() == ExecutionState.GRAPPLING || session.state() == ExecutionState.EXECUTING);

        // Smooth top/bottom cinematic letterbox bars
        if (ExecutionClientConfig.ENABLE_CINEMATIC_LETTERBOX.get()) {
            letterboxFade = inCinematic
                    ? Math.min(1.0f, letterboxFade + dt * 5.0f)
                    : Math.max(0.0f, letterboxFade - dt * 4.5f);
            if (letterboxFade > 0.005f) {
                renderLetterbox(guiGraphics, screenWidth, screenHeight, easeOutCubic(letterboxFade));
            }
        } else {
            letterboxFade = 0.0f;
        }

        int flashTicks = ClientExecutionCache.getImpactFlashTicksRemaining();
        if (flashTicks > 0) {
            renderImpactFlash(guiGraphics, partialTick, screenWidth, screenHeight, flashTicks);
        }

        if (unawareChargeTarget || session == null || !session.active() || session.state() == ExecutionState.IDLE) {
            smoothedBalance = 0.0f;
            renderExecutePreview(mc, guiGraphics, partialTick, dt, screenWidth, screenHeight);
            renderKatanaParryIndicator(mc, guiGraphics, screenWidth, screenHeight);
            return;
        }
        previewFade = 0.0f;
        if (session.state() != ExecutionState.GRAPPLING) {
            return;
        }

        if (session.inPlaceCharge()) {
            renderKatanaIaiChargeBar(mc, guiGraphics, screenWidth, screenHeight, session);
            return;
        }

        float damp = 1.0f - (float) Math.exp(-22.0 * dt);
        smoothedBalance = Mth.lerp(damp, smoothedBalance, session.balanceRatio());

        renderVignette(mc, guiGraphics, screenWidth, screenHeight, session);
        renderGrappleBars(mc, guiGraphics, screenWidth, screenHeight, session);
    }

    private static void renderKatanaIaiChargeBar(
            Minecraft mc,
            GuiGraphics guiGraphics,
            int screenWidth,
            int screenHeight,
            ClientExecutionCache.SessionSnapshot session
    ) {
        int barW = 148;
        int barH = 5;
        int x = (screenWidth - barW) / 2;
        int y = (int) (screenHeight * 0.72f);
        float progress = Mth.clamp(session.progress(), 0.0f, 1.0f);

        guiGraphics.fill(x - 2, y - 2, x + barW + 2, y + barH + 2, 0xCC0A0D12);
        guiGraphics.fill(x, y, x + barW, y + barH, 0xFF1A202C);
        int fillW = Math.round(barW * progress);
        int fillColor = progress >= 0.85f ? 0xFFF2F7FF : 0xFFA6C8E8;
        guiGraphics.fill(x, y, x + fillW, y + barH, fillColor);

        Component hint = Component.translatable("hud.chokehold_execution.iai_charge_hint");
        int hintW = mc.font.width(hint);
        guiGraphics.drawString(mc.font, hint, (screenWidth - hintW) / 2, y + 10, 0xFFDCE6F2, true);
    }

    private static void renderKatanaParryIndicator(Minecraft mc, GuiGraphics guiGraphics, int screenWidth, int screenHeight) {
        int win = ClientExecutionCache.getKatanaParryWindowTicks();
        int cd = ClientExecutionCache.getKatanaParryCooldownTicks();
        if (win <= 0 && cd <= 0) {
            return;
        }
        int cx = screenWidth / 2;
        int y = screenHeight / 2 + 16;
        if (win > 0) {
            float ratio = win / (float) Math.max(1, ClientExecutionCache.getKatanaParryMaxWindowTicks());
            int w = 52;
            int x = cx - w / 2;
            guiGraphics.fill(x - 1, y - 1, x + w + 1, y + 4, 0xCC080B10);
            guiGraphics.fill(x, y, x + Math.round(w * ratio), y + 3, 0xFFE8F4FF);
            Component label = Component.translatable("hud.chokehold_execution.parry_ready");
            guiGraphics.drawString(mc.font, label, cx - mc.font.width(label) / 2, y + 6, 0xFFE8F4FF, true);
        } else {
            Component label = Component.translatable("hud.chokehold_execution.parry_cooldown", cd / 20.0f);
            guiGraphics.drawString(mc.font, label, cx - mc.font.width(label) / 2, y, 0xFFB8A28A, true);
        }
    }

    private static void renderLetterbox(GuiGraphics guiGraphics, int screenWidth, int screenHeight, float eased) {
        int barH = Math.max(10, Math.round(screenHeight * 0.062f * eased));
        int alpha = ((int) (0xEE * eased)) << 24;
        int rimAlpha = ((int) (0x44 * eased)) << 24;
        guiGraphics.fill(0, 0, screenWidth, barH, alpha | 0x050608);
        guiGraphics.fill(0, barH, screenWidth, barH + 1, rimAlpha | 0x6C7484);
        guiGraphics.fill(0, screenHeight - barH, screenWidth, screenHeight, alpha | 0x050608);
        guiGraphics.fill(0, screenHeight - barH - 1, screenWidth, screenHeight - barH, rimAlpha | 0x6C7484);
    }

    private static void renderVignette(
            Minecraft mc,
            GuiGraphics guiGraphics,
            int screenWidth,
            int screenHeight,
            ClientExecutionCache.SessionSnapshot session
    ) {
        float absBalance = Math.abs(session.balanceRatio());
        boolean inDanger = absBalance > 0.72f;
        float pulse = inDanger ? (0.68f + 0.32f * Mth.sin((mc.level != null ? mc.level.getGameTime() : 0) * 0.55f)) : 1.0f;
        float alpha = Mth.clamp((0.24f + 0.44f * session.progress()) * pulse, 0.12f, 0.76f);

        if (hasGrappleVignetteTex) {
            RenderSystem.enableBlend();
            if (inDanger) {
                RenderSystem.setShaderColor(0.86f, 0.12f, 0.14f, alpha);
            } else {
                RenderSystem.setShaderColor(0.03f, 0.04f, 0.06f, alpha);
            }
            guiGraphics.blit(GRAPPLE_VIGNETTE_TEX, 0, 0, 0, 0, screenWidth, screenHeight, screenWidth, screenHeight);
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
            RenderSystem.disableBlend();
            return;
        }

        int edgeSize = Math.max(28, Math.min(screenWidth, screenHeight) / 6);
        int a = ((int) (alpha * 255.0f)) & 0xFF;
        int edgeColor = inDanger ? ((a << 24) | 0x9C1418) : ((a << 24) | 0x050609);
        int transparent = inDanger ? 0x009C1418 : 0x00050609;

        guiGraphics.fillGradient(0, 0, screenWidth, edgeSize, edgeColor, transparent);
        guiGraphics.fillGradient(0, screenHeight - edgeSize, screenWidth, screenHeight, transparent, edgeColor);
        guiGraphics.fill(0, 0, edgeSize / 2, screenHeight, (a / 2 << 24) | (inDanger ? 0x9C1418 : 0x050609));
        guiGraphics.fill(screenWidth - edgeSize / 2, 0, screenWidth, screenHeight, (a / 2 << 24) | (inDanger ? 0x9C1418 : 0x050609));
    }

    private static void renderImpactFlash(
            GuiGraphics guiGraphics,
            float partialTick,
            int screenWidth,
            int screenHeight,
            int flashTicks
    ) {
        float t = Mth.clamp((flashTicks - partialTick) / 3.0f, 0.0f, 1.0f);
        float strength = ClientExecutionCache.getImpactFlashStrength();
        float alpha = 0.24f * t * strength;
        if (alpha <= 0.005f) {
            return;
        }

        if (hasImpactFlashTex) {
            RenderSystem.enableBlend();
            RenderSystem.setShaderColor(0.92f, 0.94f, 0.98f, Mth.clamp(alpha * 1.9f, 0.0f, 0.55f));
            guiGraphics.blit(IMPACT_FLASH_TEX, 0, 0, 0, 0, screenWidth, screenHeight, screenWidth, screenHeight);
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
            RenderSystem.disableBlend();
            return;
        }

        int a = ((int) (alpha * 255.0f)) & 0xFF;
        guiGraphics.fill(0, 0, screenWidth, screenHeight, (a << 24) | 0xE6ECF5);
    }

    private static void renderGrappleBars(
            Minecraft mc,
            GuiGraphics guiGraphics,
            int screenWidth,
            int screenHeight,
            ClientExecutionCache.SessionSnapshot session
    ) {
        int centerX = screenWidth / 2;
        int topY = screenHeight / 2 + 46;
        int barLeft = centerX - BAR_WIDTH / 2;
        int barRight = centerX + BAR_WIDTH / 2;

        float balanceRatio = smoothedBalance;
        boolean inDanger = Math.abs(balanceRatio) > 0.60f;
        long gameTime = mc.level != null ? mc.level.getGameTime() : 0L;
        float jitterX = inDanger ? Mth.sin(gameTime * 2.4f) * 1.6f : 0.0f;
        float jitterY = inDanger ? Mth.cos(gameTime * 3.1f) * 0.8f : 0.0f;

        if (hasGrappleHudTex) {
            RenderSystem.enableBlend();
            guiGraphics.blit(GRAPPLE_HUD_TEX, barLeft, topY, 0, 0, BAR_WIDTH, BALANCE_HEIGHT, 256, 256);
            guiGraphics.blit(GRAPPLE_HUD_TEX, barLeft, topY + BALANCE_HEIGHT + 4, 0, 16, BAR_WIDTH, PROGRESS_HEIGHT, 256, 256);
            int fillW = (int) (BAR_WIDTH * Mth.clamp(session.progress(), 0.0f, 1.0f));
            if (fillW > 0) {
                guiGraphics.blit(GRAPPLE_HUD_TEX, barLeft, topY + BALANCE_HEIGHT + 4, 0, 24, fillW, PROGRESS_HEIGHT, 256, 256);
            }
            int cursorX = centerX + Math.round(balanceRatio * (BAR_WIDTH / 2.0f - 4.0f) + jitterX);
            int cursorY = topY + 1 + Math.round(jitterY);
            int cursorU = inDanger ? 180 : 168;
            guiGraphics.blit(GRAPPLE_HUD_TEX, cursorX - 4, cursorY, cursorU, 0, 8, 8, 256, 256);

            // Direction-switch telegraph warning chevrons (uses synced pendingEnemyDir + countdown)
            if (session.pendingEnemyDir() != 0 && session.enemyDirSwitchCountdown() > 0) {
                float warnPulse = 0.55f + 0.45f * Mth.sin(gameTime * 0.9f);
                RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, warnPulse);
                if (session.pendingEnemyDir() < 0) {
                    // Enemy about to shove left -> warn left side
                    guiGraphics.blit(GRAPPLE_HUD_TEX, barLeft - 36, topY, 40, 36, 10, 10, 256, 256);
                } else {
                    // Enemy about to shove right -> warn right side
                    guiGraphics.blit(GRAPPLE_HUD_TEX, barRight + 26, topY, 52, 36, 10, 10, 256, 256);
                }
                RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
            }
            RenderSystem.disableBlend();
        } else {
            guiGraphics.fill(barLeft - 1, topY - 1, barRight + 1, topY + BALANCE_HEIGHT + 1, 0xCC09090C);
            guiGraphics.fill(barLeft, topY, barRight, topY + BALANCE_HEIGHT, 0xAA24262E);
            guiGraphics.fill(barLeft, topY, barLeft + DANGER_ZONE_WIDTH, topY + BALANCE_HEIGHT, 0x77C82828);
            guiGraphics.fill(barRight - DANGER_ZONE_WIDTH, topY, barRight, topY + BALANCE_HEIGHT, 0x77C82828);
            guiGraphics.fill(centerX - 1, topY - 1, centerX + 1, topY + BALANCE_HEIGHT + 1, 0xEEFFFFFF);

            float cursorX = centerX + balanceRatio * (BAR_WIDTH / 2.0f - 4.0f) + jitterX;
            float cursorY = topY + BALANCE_HEIGHT / 2.0f + jitterY;
            PoseStack pose = guiGraphics.pose();
            pose.pushPose();
            pose.translate(cursorX, cursorY, 0.0f);
            pose.mulPose(Axis.ZP.rotationDegrees(45.0f));
            guiGraphics.fill(-4, -4, 4, 4, 0xFF101014);
            guiGraphics.fill(-3, -3, 3, 3, inDanger ? 0xFFFF5555 : 0xFFFFFFFF);
            pose.popPose();

            int progTop = topY + BALANCE_HEIGHT + 4;
            guiGraphics.fill(barLeft - 1, progTop - 1, barRight + 1, progTop + PROGRESS_HEIGHT + 1, 0xCC09090C);
            guiGraphics.fill(barLeft, progTop, barRight, progTop + PROGRESS_HEIGHT, 0xAA1B1B22);
            int fillW = (int) (BAR_WIDTH * Mth.clamp(session.progress(), 0.0f, 1.0f));
            if (fillW > 0) {
                int rightColor = lerpColor(0xFFC8922E, 0xFFB41C28, session.progress());
                guiGraphics.fillGradient(barLeft, progTop, barLeft + fillW, progTop + PROGRESS_HEIGHT, 0xFFC8922E, rightColor);
            }
        }

        // Tactical keycaps [A] and [D] with smooth directional guidance
        boolean highlightA = balanceRatio > 0.12f || session.pendingEnemyDir() > 0;
        boolean highlightD = balanceRatio < -0.12f || session.pendingEnemyDir() < 0;
        boolean pulseOn = ((gameTime / 4) % 2) == 0;
        renderKeycap(guiGraphics, mc.font, "A", barLeft - 22, topY - 3, highlightA && pulseOn);
        renderKeycap(guiGraphics, mc.font, "D", barRight + 6, topY - 3, highlightD && pulseOn);

        Component hint = Component.translatable("hud.chokehold_execution.grapple_hint", session.debuffStacks());
        int hintWidth = mc.font.width(hint);
        guiGraphics.drawString(mc.font, hint, centerX - hintWidth / 2, topY + BALANCE_HEIGHT + PROGRESS_HEIGHT + 9, 0xFFDCE0E8, true);
    }

    private static void renderExecutePreview(
            Minecraft mc,
            GuiGraphics guiGraphics,
            float partialTick,
            float dt,
            int screenWidth,
            int screenHeight
    ) {
        if (mc.screen != null) {
            previewFade = 0.0f;
            return;
        }

        int targetId = ExecutionKeybinds.getPreviewTargetId();
        boolean activePreview = targetId >= 0 && mc.player != null && mc.player.isCrouching();
        if (activePreview) {
            lastPreviewTargetId = targetId;
        }

        if (activePreview) {
            previewFade = Math.min(1.0f, previewFade + dt * 4.5f);
        } else {
            previewFade = Math.max(0.0f, previewFade - dt * 5.5f);
        }

        if (previewFade <= 0.005f) {
            lastPreviewTargetId = -1;
            return;
        }

        float eased = easeOutCubic(previewFade);
        renderStealthShadowVignette(guiGraphics, screenWidth, screenHeight, eased);

        if (activePreview && ExecutionClientConfig.ENABLE_EXECUTE_TARGET_MARKER.get() && mc.level != null) {
            Entity target = mc.level.getEntity(lastPreviewTargetId);
            if (target != null && target.isAlive()) {
                renderTargetLockMarker(mc, guiGraphics, target, partialTick, screenWidth, screenHeight, eased);
            }
        }

        if (activePreview && ExecutionClientConfig.ENABLE_EXECUTE_PROMPT.get()) {
            renderBottomKeyPrompt(mc, guiGraphics, screenWidth, screenHeight, eased);
        }
    }

    private static void renderStealthShadowVignette(
            GuiGraphics guiGraphics,
            int screenWidth,
            int screenHeight,
            float fade
    ) {
        int dimAlpha = ((int) (0.14f * fade * 255.0f)) & 0xFF;
        if (dimAlpha > 0) {
            guiGraphics.fill(0, 0, screenWidth, screenHeight, (dimAlpha << 24) | 0x040508);
        }

        if (hasGrappleVignetteTex) {
            RenderSystem.enableBlend();
            RenderSystem.setShaderColor(0.02f, 0.03f, 0.05f, 0.60f * fade);
            guiGraphics.blit(GRAPPLE_VIGNETTE_TEX, 0, 0, 0, 0, screenWidth, screenHeight, screenWidth, screenHeight);
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
            RenderSystem.disableBlend();
            return;
        }

        int maxEdge = Math.max(48, (int) (Math.min(screenWidth, screenHeight) * 0.26f));
        int edgeSize = Math.max(4, (int) (maxEdge * fade));
        int edgeAlpha = ((int) (0.64f * fade * 255.0f)) & 0xFF;
        int sideAlpha = ((int) (0.42f * fade * 255.0f)) & 0xFF;
        int darkEdge = (edgeAlpha << 24) | 0x040508;
        int darkSide = (sideAlpha << 24) | 0x040508;

        guiGraphics.fillGradient(0, 0, screenWidth, edgeSize, darkEdge, 0x00040508);
        guiGraphics.fillGradient(0, screenHeight - edgeSize, screenWidth, screenHeight, 0x00040508, darkEdge);
        guiGraphics.fill(0, 0, edgeSize / 2, screenHeight, darkSide);
        guiGraphics.fill(screenWidth - edgeSize / 2, 0, screenWidth, screenHeight, darkSide);
    }

    private static void renderBottomKeyPrompt(
            Minecraft mc,
            GuiGraphics guiGraphics,
            int screenWidth,
            int screenHeight,
            float fade
    ) {
        String keyLabel = ExecutionKeybinds.EXECUTE_KEY.getTranslatedKeyMessage().getString().toUpperCase();
        if (keyLabel.length() > 6) {
            keyLabel = keyLabel.substring(0, 6);
        }
        String actionText = Component.translatable("hud.chokehold_execution.execute_prompt").getString();

        Font font = mc.font;
        int keyW = Math.max(16, font.width(keyLabel) + 8);
        int textW = font.width(actionText);
        int totalW = keyW + 7 + textW + 12;
        int boxH = 18;

        int left = screenWidth / 2 - totalW / 2;
        int top = Math.max(screenHeight / 2 + 62, screenHeight - 70);

        int topRimA = ((int) (0xCC * fade)) << 24;
        int botRimA = ((int) (0xEE * fade)) << 24;
        int accentA = ((int) (0xDD * fade)) << 24;
        int bgA = ((int) (0xC8 * fade)) << 24;
        int textA = Math.max(8, (int) (0xFF * fade)) << 24;

        // Sleek chamfered dark-metal tactical prompt bar
        guiGraphics.fill(left, top, left + totalW, top + boxH, bgA | 0x111319);
        guiGraphics.fill(left + 1, top - 1, left + totalW - 1, top, topRimA | 0x6F7888);
        guiGraphics.fill(left + 1, top + boxH, left + totalW - 1, top + boxH + 1, botRimA | 0x0A0B0F);
        // Subtle crimson left accent strip
        guiGraphics.fill(left, top + 1, left + 2, top + boxH - 1, accentA | 0xB8242A);

        int keyX = left + 5;
        int keyY = top + 3;
        guiGraphics.fill(keyX - 1, keyY - 1, keyX + keyW + 1, keyY + 12 + 1, topRimA | 0xC8963A);
        guiGraphics.fill(keyX, keyY, keyX + keyW, keyY + 12, bgA | 0x2B1814);
        guiGraphics.drawString(font, keyLabel, keyX + (keyW - font.width(keyLabel)) / 2, keyY + 2, textA | 0xF5DC9C, false);

        guiGraphics.drawString(font, actionText, keyX + keyW + 6, top + 5, textA | 0xE2E6EE, true);
    }

    /**
     * Contracting 4-corner tactical assassination reticle with subtle breathing pulse.
     */
    private static void renderTargetLockMarker(
            Minecraft mc,
            GuiGraphics guiGraphics,
            Entity target,
            float partialTick,
            int screenWidth,
            int screenHeight,
            float fade
    ) {
        Camera camera = mc.gameRenderer.getMainCamera();
        Vec3 camPos = camera.getPosition();

        double tx = Mth.lerp(partialTick, target.xo, target.getX());
        double ty = Mth.lerp(partialTick, target.yo, target.getY()) + target.getBbHeight() * 0.72;
        double tz = Mth.lerp(partialTick, target.zo, target.getZ());

        Vec3 rel = new Vec3(tx - camPos.x, ty - camPos.y, tz - camPos.z);
        Vector3f forward = camera.getLookVector();
        Vector3f left = camera.getLeftVector();
        Vector3f up = camera.getUpVector();

        double z = rel.x * forward.x + rel.y * forward.y + rel.z * forward.z;
        if (z <= 0.15) {
            return;
        }
        double xCam = -(rel.x * left.x + rel.y * left.y + rel.z * left.z);
        double yCam = rel.x * up.x + rel.y * up.y + rel.z * up.z;

        double fovRad = Math.toRadians(Math.max(30.0, mc.options.fov().get()));
        double tanHalfFov = Math.tan(fovRad * 0.5);
        double aspect = (double) screenWidth / Math.max(1, screenHeight);

        double ndcX = xCam / (z * tanHalfFov * aspect);
        double ndcY = yCam / (z * tanHalfFov);
        if (Math.abs(ndcX) > 1.05 || Math.abs(ndcY) > 1.05) {
            return;
        }

        float screenX = (float) ((ndcX * 0.5 + 0.5) * screenWidth);
        float screenY = (float) ((0.5 - ndcY * 0.5) * screenHeight);

        // Reticle snaps inward as fade completes, then breathes gently
        float breathe = 0.6f * Mth.sin((mc.level.getGameTime() + partialTick) * 0.28f);
        int radius = Math.round(Mth.lerp(fade, 14.0f, 8.0f) + breathe);
        int arm = 4;

        int shadowA = ((int) (0xAA * fade)) << 24;
        int bracketA = ((int) (0xEE * fade)) << 24;
        int dotA = ((int) (0xFF * fade)) << 24;

        PoseStack pose = guiGraphics.pose();
        pose.pushPose();
        pose.translate(screenX, screenY, 0.0f);

        int shadowCol = shadowA | 0x0A0B0F;
        int bracketCol = bracketA | 0xE2E6EE;
        int coreCol = dotA | 0xD6282E;

        // Top-left bracket
        guiGraphics.fill(-radius - 1, -radius - 1, -radius + arm + 1, -radius + 2, shadowCol);
        guiGraphics.fill(-radius - 1, -radius - 1, -radius + 2, -radius + arm + 1, shadowCol);
        guiGraphics.fill(-radius, -radius, -radius + arm, -radius + 1, bracketCol);
        guiGraphics.fill(-radius, -radius, -radius + 1, -radius + arm, bracketCol);

        // Top-right bracket
        guiGraphics.fill(radius - arm - 1, -radius - 1, radius + 1, -radius + 2, shadowCol);
        guiGraphics.fill(radius - 2, -radius - 1, radius + 1, -radius + arm + 1, shadowCol);
        guiGraphics.fill(radius - arm, -radius, radius, -radius + 1, bracketCol);
        guiGraphics.fill(radius - 1, -radius, radius, -radius + arm, bracketCol);

        // Bottom-left bracket
        guiGraphics.fill(-radius - 1, radius - 2, -radius + arm + 1, radius + 1, shadowCol);
        guiGraphics.fill(-radius - 1, radius - arm - 1, -radius + 2, radius + 1, shadowCol);
        guiGraphics.fill(-radius, radius - 1, -radius + arm, radius, bracketCol);
        guiGraphics.fill(-radius, radius - arm, -radius + 1, radius, bracketCol);

        // Bottom-right bracket
        guiGraphics.fill(radius - arm - 1, radius - 2, radius + 1, radius + 1, shadowCol);
        guiGraphics.fill(radius - 2, radius - arm - 1, radius + 1, radius + 1, shadowCol);
        guiGraphics.fill(radius - arm, radius - 1, radius, radius, bracketCol);
        guiGraphics.fill(radius - 1, radius - arm, radius, radius, bracketCol);

        // Subtle crimson center lethal pip
        guiGraphics.fill(-2, -2, 2, 2, shadowCol);
        guiGraphics.fill(-1, -1, 1, 1, coreCol);

        pose.popPose();
    }

    private static void renderKeycap(GuiGraphics guiGraphics, Font font, String label, int x, int y, boolean highlighted) {
        int textColor = highlighted ? 0xFFFFF0B8 : 0xFFD0D6E0;
        if (hasGrappleHudTex) {
            RenderSystem.enableBlend();
            guiGraphics.blit(GRAPPLE_HUD_TEX, x, y, highlighted ? 20 : 0, 36, 16, 16, 256, 256);
            RenderSystem.disableBlend();
            int textW = font.width(label);
            guiGraphics.drawString(font, label, x + (16 - textW) / 2, y + 4, textColor, false);
            return;
        }
        int w = 14;
        int h = 14;
        int border = highlighted ? 0xFFD8A444 : 0xAA555866;
        int bg = highlighted ? 0xDD6B4616 : 0xBB1C1D24;
        guiGraphics.fill(x - 1, y - 1, x + w + 1, y + h + 1, border);
        guiGraphics.fill(x, y, x + w, y + h, bg);
        int textW = font.width(label);
        guiGraphics.drawString(font, label, x + (w - textW) / 2, y + 3, textColor, false);
    }

    private static float easeOutCubic(float t) {
        float inv = 1.0f - t;
        return 1.0f - inv * inv * inv;
    }

    private static int lerpColor(int colorA, int colorB, float t) {
        float clamped = Mth.clamp(t, 0.0f, 1.0f);
        int aA = (colorA >>> 24) & 0xFF;
        int rA = (colorA >>> 16) & 0xFF;
        int gA = (colorA >>> 8) & 0xFF;
        int bA = colorA & 0xFF;

        int aB = (colorB >>> 24) & 0xFF;
        int rB = (colorB >>> 16) & 0xFF;
        int gB = (colorB >>> 8) & 0xFF;
        int bB = colorB & 0xFF;

        int a = (int) Mth.lerp(clamped, aA, aB);
        int r = (int) Mth.lerp(clamped, rA, rB);
        int g = (int) Mth.lerp(clamped, gA, gB);
        int b = (int) Mth.lerp(clamped, bA, bB);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }
}
