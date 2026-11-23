package com.chokehold.client;

import com.chokehold.ChokeholdMod;
import com.chokehold.common.state.ExecutionState;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;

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

    @Override
    public void render(ForgeGui gui, GuiGraphics guiGraphics, float partialTick, int screenWidth, int screenHeight) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui) {
            return;
        }

        int flashTicks = ClientExecutionCache.getImpactFlashTicksRemaining();
        if (flashTicks > 0) {
            renderImpactFlash(mc, guiGraphics, partialTick, screenWidth, screenHeight, flashTicks);
        }

        ClientExecutionCache.SessionSnapshot session = ClientExecutionCache.getLocalSession();
        if (session == null || !session.active() || session.state() != ExecutionState.GRAPPLING) {
            return;
        }

        renderVignette(mc, guiGraphics, screenWidth, screenHeight, session);
        renderGrappleBars(mc, guiGraphics, screenWidth, screenHeight, session);
    }

    private static boolean hasResource(Minecraft mc, ResourceLocation location) {
        return mc.getResourceManager().getResource(location).isPresent();
    }

    private static void renderVignette(
            Minecraft mc,
            GuiGraphics guiGraphics,
            int screenWidth,
            int screenHeight,
            ClientExecutionCache.SessionSnapshot session
    ) {
        float absBalance = Math.abs(session.balanceRatio());
        boolean inDanger = absBalance > 0.75f;
        float pulse = inDanger ? (0.65f + 0.35f * Mth.sin((mc.level != null ? mc.level.getGameTime() : 0) * 0.55f)) : 1.0f;
        float alpha = Mth.clamp((0.20f + 0.45f * session.progress()) * pulse, 0.10f, 0.78f);

        if (hasResource(mc, GRAPPLE_VIGNETTE_TEX)) {
            RenderSystem.enableBlend();
            if (inDanger) {
                RenderSystem.setShaderColor(0.95f, 0.15f, 0.15f, alpha);
            } else {
                RenderSystem.setShaderColor(0.05f, 0.05f, 0.08f, alpha);
            }
            guiGraphics.blit(GRAPPLE_VIGNETTE_TEX, 0, 0, 0, 0, screenWidth, screenHeight, screenWidth, screenHeight);
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
            RenderSystem.disableBlend();
            return;
        }

        int edgeSize = Math.max(28, Math.min(screenWidth, screenHeight) / 6);
        int a = ((int) (alpha * 255.0f)) & 0xFF;
        int edgeColor = inDanger ? ((a << 24) | 0xA81414) : ((a << 24) | 0x06060A);
        int transparent = inDanger ? 0x00A81414 : 0x0006060A;

        guiGraphics.fillGradient(0, 0, screenWidth, edgeSize, edgeColor, transparent);
        guiGraphics.fillGradient(0, screenHeight - edgeSize, screenWidth, screenHeight, transparent, edgeColor);
        guiGraphics.fill(0, 0, edgeSize / 2, screenHeight, (a / 2 << 24) | (inDanger ? 0xA81414 : 0x06060A));
        guiGraphics.fill(screenWidth - edgeSize / 2, 0, screenWidth, screenHeight, (a / 2 << 24) | (inDanger ? 0xA81414 : 0x06060A));
    }

    private static void renderImpactFlash(
            Minecraft mc,
            GuiGraphics guiGraphics,
            float partialTick,
            int screenWidth,
            int screenHeight,
            int flashTicks
    ) {
        float t = Mth.clamp((flashTicks - partialTick) / 3.0f, 0.0f, 1.0f);
        float alpha = 0.18f * t;
        if (alpha <= 0.005f) {
            return;
        }

        if (hasResource(mc, IMPACT_FLASH_TEX)) {
            RenderSystem.enableBlend();
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, alpha * 2.5f);
            guiGraphics.blit(IMPACT_FLASH_TEX, 0, 0, 0, 0, screenWidth, screenHeight, screenWidth, screenHeight);
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
            RenderSystem.disableBlend();
            return;
        }

        int a = ((int) (alpha * 255.0f)) & 0xFF;
        guiGraphics.fill(0, 0, screenWidth, screenHeight, (a << 24) | 0xFFFFFF);
    }

    private static void renderGrappleBars(
            Minecraft mc,
            GuiGraphics guiGraphics,
            int screenWidth,
            int screenHeight,
            ClientExecutionCache.SessionSnapshot session
    ) {
        int centerX = screenWidth / 2;
        int topY = screenHeight / 2 + 48;
        int barLeft = centerX - BAR_WIDTH / 2;
        int barRight = centerX + BAR_WIDTH / 2;

        float balanceRatio = session.balanceRatio();
        boolean inDanger = Math.abs(balanceRatio) > 0.60f;
        long gameTime = mc.level != null ? mc.level.getGameTime() : 0L;

        if (hasResource(mc, GRAPPLE_HUD_TEX)) {
            RenderSystem.enableBlend();
            guiGraphics.blit(GRAPPLE_HUD_TEX, barLeft, topY, 0, 0, BAR_WIDTH, BALANCE_HEIGHT, 256, 256);
            guiGraphics.blit(GRAPPLE_HUD_TEX, barLeft, topY + BALANCE_HEIGHT + 4, 0, 16, BAR_WIDTH, PROGRESS_HEIGHT, 256, 256);
            int fillW = (int) (BAR_WIDTH * Mth.clamp(session.progress(), 0.0f, 1.0f));
            if (fillW > 0) {
                guiGraphics.blit(GRAPPLE_HUD_TEX, barLeft, topY + BALANCE_HEIGHT + 4, 0, 24, fillW, PROGRESS_HEIGHT, 256, 256);
            }
            int cursorX = centerX + (int) (balanceRatio * (BAR_WIDTH / 2.0f - 4.0f));
            guiGraphics.blit(GRAPPLE_HUD_TEX, cursorX - 4, topY + 1, 168, 0, 8, 8, 256, 256);
            RenderSystem.disableBlend();
        } else {
            // Balance bar background + border
            guiGraphics.fill(barLeft - 1, topY - 1, barRight + 1, topY + BALANCE_HEIGHT + 1, 0xCC09090C);
            guiGraphics.fill(barLeft, topY, barRight, topY + BALANCE_HEIGHT, 0xAA24262E);

            // 20% left & right danger zones
            guiGraphics.fill(barLeft, topY, barLeft + DANGER_ZONE_WIDTH, topY + BALANCE_HEIGHT, 0x77C82828);
            guiGraphics.fill(barRight - DANGER_ZONE_WIDTH, topY, barRight, topY + BALANCE_HEIGHT, 0x77C82828);

            // White center tick
            guiGraphics.fill(centerX - 1, topY - 1, centerX + 1, topY + BALANCE_HEIGHT + 1, 0xEEFFFFFF);

            // Diamond cursor with high-frequency jitter in danger zone
            float jitterX = inDanger ? Mth.sin(gameTime * 2.4f) * 1.8f : 0.0f;
            float jitterY = inDanger ? Mth.cos(gameTime * 3.1f) * 0.9f : 0.0f;
            float cursorX = centerX + balanceRatio * (BAR_WIDTH / 2.0f - 4.0f) + jitterX;
            float cursorY = topY + BALANCE_HEIGHT / 2.0f + jitterY;

            PoseStack pose = guiGraphics.pose();
            pose.pushPose();
            pose.translate(cursorX, cursorY, 0.0f);
            pose.mulPose(Axis.ZP.rotationDegrees(45.0f));
            guiGraphics.fill(-4, -4, 4, 4, 0xFF101014);
            guiGraphics.fill(-3, -3, 3, 3, inDanger ? 0xFFFF5555 : 0xFFFFFFFF);
            pose.popPose();

            // Keycaps [A] and [D] with directional guidance highlight
            boolean highlightA = balanceRatio > 0.12f;
            boolean highlightD = balanceRatio < -0.12f;
            boolean blink = ((gameTime / 3) % 2) == 0;
            renderKeycap(guiGraphics, mc.font, "A", barLeft - 20, topY - 2, highlightA && blink);
            renderKeycap(guiGraphics, mc.font, "D", barRight + 6, topY - 2, highlightD && blink);

            // Progress bar (gold -> crimson)
            int progTop = topY + BALANCE_HEIGHT + 4;
            guiGraphics.fill(barLeft - 1, progTop - 1, barRight + 1, progTop + PROGRESS_HEIGHT + 1, 0xCC09090C);
            guiGraphics.fill(barLeft, progTop, barRight, progTop + PROGRESS_HEIGHT, 0xAA1B1B22);

            int fillW = (int) (BAR_WIDTH * Mth.clamp(session.progress(), 0.0f, 1.0f));
            if (fillW > 0) {
                // Horizontal gradient from dark gold (0xFFD49B27) to crimson (0xFFB81D2A)
                int rightColor = lerpColor(0xFFD49B27, 0xFFB81D2A, session.progress());
                guiGraphics.fillGradient(barLeft, progTop, barLeft + fillW, progTop + PROGRESS_HEIGHT, 0xFFD49B27, rightColor);
            }
        }

        // Hint text: Weakness x{stack}   [ALT] Release
        Component hint = Component.translatable("hud.chokehold_execution.grapple_hint", session.debuffStacks());
        int hintWidth = mc.font.width(hint);
        guiGraphics.drawString(mc.font, hint, centerX - hintWidth / 2, topY + BALANCE_HEIGHT + PROGRESS_HEIGHT + 8, 0xFFEAEAEA, true);
    }

    private static void renderKeycap(GuiGraphics guiGraphics, Font font, String label, int x, int y, boolean highlighted) {
        int w = 14;
        int h = 14;
        int border = highlighted ? 0xFFFFD15C : 0xAA555866;
        int bg = highlighted ? 0xDD6B4B16 : 0xBB1C1D24;
        int textColor = highlighted ? 0xFFFFF0A8 : 0xFFD0D4DC;

        guiGraphics.fill(x - 1, y - 1, x + w + 1, y + h + 1, border);
        guiGraphics.fill(x, y, x + w, y + h, bg);
        int textW = font.width(label);
        guiGraphics.drawString(font, label, x + (w - textW) / 2, y + 3, textColor, false);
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
