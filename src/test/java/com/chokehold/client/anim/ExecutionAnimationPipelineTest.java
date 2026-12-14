package com.chokehold.client.anim;

import com.chokehold.common.state.ExecutionStyle;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class ExecutionAnimationPipelineTest {
    private static final Gson GSON = new Gson();

    @Test
    void allExecutionClipsParseAndSampleCleanly() throws Exception {
        for (ExecutionStyle style : ExecutionStyle.values()) {
            String path = "/assets/chokehold_execution/animations/" + style.getClipId() + ".json";
            try (InputStream in = getClass().getResourceAsStream(path)) {
                assertNotNull(in, "Missing clip resource: " + path);
                JsonObject json = GSON.fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), JsonObject.class);
                ExecutionClip clip = ExecutionClip.fromJson(style.getClipId(), json);

                assertEquals(style.getClipId(), clip.getId());
                assertTrue(clip.getDurationTicks() >= 20.0f);
                assertTrue(clip.getHitTick() > 0.0f && clip.getHitTick() < clip.getDurationTicks());
                assertFalse(clip.getEvents().isEmpty(), "Expected timed VFX events in " + style.getClipId());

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
                    assertFalse(Float.isNaN(clip.sampleCamera(t).fovOffset()));
                }
            }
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
