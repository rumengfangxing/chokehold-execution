package com.chokehold.client.anim;

import com.chokehold.common.state.ExecutionStyle;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ExecutionAnimationPipelineTest {
    private static final Gson GSON = new Gson();

    private static final List<String> LETHAL_CLIP_IDS = List.of(
            "unarmed_neck_snap",
            "unarmed_choke_slam",
            "unarmed_elbow_crush",
            "sword_execute",
            "sword_back_impale",
            "sword_throat_draw",
            "dagger_execute",
            "dagger_triple_flurry",
            "dagger_kidney_drop",
            "heavy_execute",
            "heavy_gut_hook",
            "heavy_executioner_drop",
            "polearm_execute",
            "polearm_sweep_skew",
            "polearm_hook_slash",
            "katana_iai_flash",
            "katana_kesa_counter",
            "katana_double_draw"
    );

    private static final List<String> WOUND_CLIP_IDS = List.of(
            "wound_blade_riposte",
            "wound_heavy_break",
            "wound_unarmed_knee"
    );

    @Test
    void allLethalExecutionClipsParseAndSampleCleanly() throws Exception {
        Map<ExecutionStyle, Integer> counts = new EnumMap<>(ExecutionStyle.class);
        for (ExecutionStyle style : ExecutionStyle.values()) {
            counts.put(style, 0);
        }

        for (String clipId : LETHAL_CLIP_IDS) {
            ExecutionClip clip = loadAndVerifyClip(clipId);
            assertFalse(clip.isWound(), "Expected lethal clip (wound=false): " + clipId);
            counts.merge(clip.getStyle(), 1, Integer::sum);
        }

        for (ExecutionStyle style : ExecutionStyle.values()) {
            assertEquals(3, counts.get(style), "Expected 3 lethal variants for style " + style);
        }
    }

    @Test
    void allHeavyWoundClipsParseAndSampleCleanly() throws Exception {
        for (String clipId : WOUND_CLIP_IDS) {
            ExecutionClip clip = loadAndVerifyClip(clipId);
            assertTrue(clip.isWound(), "Expected heavy wound clip (wound=true): " + clipId);
        }
    }

    private ExecutionClip loadAndVerifyClip(String clipId) throws Exception {
        String path = "/assets/chokehold_execution/execution_animations/" + clipId + ".json";
        try (InputStream in = getClass().getResourceAsStream(path)) {
            assertNotNull(in, "Missing clip resource: " + path);
            JsonObject json = GSON.fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), JsonObject.class);
            ExecutionClip clip = ExecutionClip.fromJson(clipId, json);

            assertEquals(clipId, clip.getId());
            assertNotNull(clip.getStyle());
            assertTrue(clip.getDurationTicks() >= 18.0f, "Clip too short: " + clipId);
            assertTrue(clip.getHitTick() > 0.0f && clip.getHitTick() < clip.getDurationTicks(), "Invalid hitTick in " + clipId);
            assertFalse(clip.getEvents().isEmpty(), "Expected timed VFX events in " + clipId);

            for (float t = 0.0f; t <= clip.getDurationTicks(); t += 3.0f) {
                PoseTransform iBody = clip.sampleInitiatorBone("body", t);
                PoseTransform iRightArm = clip.sampleInitiatorBone("rightArm", t);
                PoseTransform tHead = clip.sampleTargetBone("head", t);
                assertNotNull(iBody);
                assertNotNull(iRightArm);
                assertNotNull(tHead);
                assertFalse(Float.isNaN(iBody.rotX()));
                assertFalse(Float.isNaN(clip.sampleInitiatorRoot(t).posY()));
                assertFalse(Float.isNaN(clip.sampleTargetRoot(t).posY()));
                assertFalse(Float.isNaN(clip.sampleNonHumanoidTarget(t).rotY()));
                assertFalse(Float.isNaN(clip.sampleWeapon(t).rotX()));
                assertFalse(Float.isNaN(clip.sampleCamera(t).fovOffset()));
            }
            return clip;
        }
    }

    @Test
    void easingBoundariesAreValid() {
        for (Easing easing : Easing.values()) {
            assertEquals(0.0f, easing.apply(0.0f), 1e-4f, "Easing start failed: " + easing);
            assertEquals(1.0f, easing.apply(1.0f), 1e-4f, "Easing end failed: " + easing);
        }
    }
}
