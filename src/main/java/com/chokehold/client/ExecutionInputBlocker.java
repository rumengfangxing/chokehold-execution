package com.chokehold.client;

import com.chokehold.ChokeholdMod;
import com.chokehold.common.compat.BetterCombatCompat;
import com.chokehold.common.network.C2SGrappleInputPacket;
import com.chokehold.common.network.C2SKatanaParryPacket;
import com.chokehold.common.network.NetworkHandler;
import com.chokehold.common.state.ExecutionState;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

@Mod.EventBusSubscriber(modid = ChokeholdMod.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
public final class ExecutionInputBlocker {
    private static boolean prevLeftHeld = false;
    private static boolean prevRightHeld = false;
    private static long lastParryPacketTick = -100L;

    private ExecutionInputBlocker() {
    }

    public static void reset() {
        prevLeftHeld = false;
        prevRightHeld = false;
        lastParryPacketTick = -100L;
    }

    private static boolean isMovementBlocked(ExecutionState state) {
        return state == ExecutionState.DASHING
                || state == ExecutionState.GRAPPLING
                || state == ExecutionState.EXECUTING;
    }

    private static boolean isLocalPlayerLocked() {
        if (ClientExecutionCache.isLocalPlayerUnawareChargeTarget()) {
            return false;
        }
        return isMovementBlocked(ClientExecutionCache.getLocalState());
    }

    private static boolean isSystemOrDebugKey(int keyCode) {
        return keyCode == GLFW.GLFW_KEY_ESCAPE
                || (keyCode >= GLFW.GLFW_KEY_F1 && keyCode <= GLFW.GLFW_KEY_F12);
    }

    @SubscribeEvent
    public static void onMovementInputUpdate(MovementInputUpdateEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || event.getEntity() != mc.player) {
            return;
        }

        ClientExecutionCache.SessionSnapshot localSession = ClientExecutionCache.getLocalSession();
        // If local player is the unaware target of an in-place Katana charge, do not lock their movement!
        if (localSession != null && localSession.inPlaceCharge() && localSession.targetId() == mc.player.getId()) {
            prevLeftHeld = false;
            prevRightHeld = false;
            return;
        }

        ExecutionState state = ClientExecutionCache.getLocalState();
        if (!isMovementBlocked(state)) {
            prevLeftHeld = false;
            prevRightHeld = false;
            return;
        }

        Input input = event.getInput();
        boolean rawLeft = input.left || mc.options.keyLeft.isDown();
        boolean rawRight = input.right || mc.options.keyRight.isDown();

        input.forwardImpulse = 0.0f;
        input.leftImpulse = 0.0f;
        input.jumping = false;
        input.shiftKeyDown = false;
        input.up = false;
        input.down = false;
        input.left = false;
        input.right = false;

        if (state == ExecutionState.GRAPPLING && mc.screen == null) {
            long window = mc.getWindow().getWindow();
            boolean altPressed = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_LEFT_ALT)
                    || InputConstants.isKeyDown(window, GLFW.GLFW_KEY_RIGHT_ALT);

            if ((rawLeft && !prevLeftHeld) || (rawRight && !prevRightHeld)) {
                if (localSession != null && !localSession.inPlaceCharge()) {
                    float balRatio = localSession.balanceRatio();
                    if ((rawLeft && balRatio > 0.15f) || (rawRight && balRatio < -0.15f)) {
                        ExecutionCameraController.onPlayerCounterTwist(rawLeft ? -1 : 1);
                    }
                }
            }
            prevLeftHeld = rawLeft;
            prevRightHeld = rawRight;

            NetworkHandler.sendToServer(new C2SGrappleInputPacket(rawLeft, rawRight, altPressed));
        } else {
            prevLeftHeld = false;
            prevRightHeld = false;
        }
    }

    @SubscribeEvent
    public static void onInteractionKey(InputEvent.InteractionKeyMappingTriggered event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        ExecutionState state = ClientExecutionCache.getLocalState();

        // When IDLE, intercept Use key for Katana Mikiri-Issen parry if KATANA_PARRY_KEY shares keyUse
        if (!state.isActive()) {
            if (event.isUseItem()
                    && player != null
                    && mc.level != null
                    && mc.screen == null
                    && !player.isUsingItem()
                    && ExecutionKeybinds.isKatanaParrySharingUseKey(mc)
                    && ClientExecutionCache.getKatanaParryWindowTicks() <= 0
                    && ClientExecutionCache.getKatanaParryCooldownTicks() <= 0
                    && !ExecutionKeybinds.hasInvalidInitiatorState(player)
                    && BetterCombatCompat.isKatanaWeapon(player)) {
                // Respect offhand usable items (shield, food, bow, blocks/torches)
                ItemStack offhand = player.getOffhandItem();
                boolean offhandUsable = !offhand.isEmpty()
                        && (offhand.getUseAnimation() != UseAnim.NONE || offhand.getItem() instanceof BlockItem);
                // Respect interacting with blocks (chests, doors, crafting tables) or non-hostile entities (villagers, mounts)
                boolean lookingAtInteractable = false;
                HitResult hit = mc.hitResult;
                if (hit instanceof BlockHitResult bhr && hit.getType() == HitResult.Type.BLOCK) {
                    if (offhandUsable || mc.level.getBlockState(bhr.getBlockPos()).hasBlockEntity()
                            || mc.level.getBlockState(bhr.getBlockPos()).getMenuProvider(mc.level, bhr.getBlockPos()) != null) {
                        lookingAtInteractable = true;
                    }
                } else if (hit instanceof EntityHitResult ehr) {
                    Entity target = ehr.getEntity();
                    if (!(target instanceof Enemy)) {
                        lookingAtInteractable = true;
                    }
                }
                long nowTick = mc.level.getGameTime();
                if (!offhandUsable && !lookingAtInteractable && (nowTick - lastParryPacketTick) >= 5L) {
                    lastParryPacketTick = nowTick;
                    NetworkHandler.sendToServer(new C2SKatanaParryPacket());
                    event.setCanceled(true);
                    event.setSwingHand(false);
                }
            }
            return;
        }

        if (ClientExecutionCache.isLocalPlayerUnawareChargeTarget()) {
            return;
        }

        if (event.isAttack() || event.isUseItem() || event.isPickBlock()) {
            event.setCanceled(true);
            event.setSwingHand(false);
        }
    }

    @SubscribeEvent
    public static void onMouseScroll(InputEvent.MouseScrollingEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null) {
            return;
        }
        if (isLocalPlayerLocked()) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onKeyInput(InputEvent.Key event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null || isSystemOrDebugKey(event.getKey())) {
            return;
        }
        if (isLocalPlayerLocked()) {
            suppressBlockedKeyMappings(mc, event.getKey());
        }
    }

    @SubscribeEvent
    public static void onClientTickStart(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.START) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.screen != null) {
            return;
        }
        if (isLocalPlayerLocked()) {
            suppressBlockedKeyMappings(mc, GLFW.GLFW_KEY_UNKNOWN);
        }
    }

    private static void suppressBlockedKeyMappings(Minecraft mc, int keyCode) {
        for (KeyMapping hotbarKey : mc.options.keyHotbarSlots) {
            drainIfMatchesOrAll(hotbarKey, keyCode);
        }
        drainIfMatchesOrAll(mc.options.keyDrop, keyCode);
        drainIfMatchesOrAll(mc.options.keySwapOffhand, keyCode);
        drainIfMatchesOrAll(mc.options.keyInventory, keyCode);
        drainIfMatchesOrAll(mc.options.keyAttack, keyCode);
        drainIfMatchesOrAll(mc.options.keyUse, keyCode);
        drainIfMatchesOrAll(mc.options.keyPickItem, keyCode);
    }

    private static void drainIfMatchesOrAll(KeyMapping mapping, int keyCode) {
        if (keyCode == GLFW.GLFW_KEY_UNKNOWN
                || mapping.getKey().getType() == InputConstants.Type.KEYSYM && mapping.getKey().getValue() == keyCode) {
            mapping.setDown(false);
            while (mapping.consumeClick()) {
                // Consume queued clicks without altering the user's KeyMapping binding
            }
        }
    }
}
