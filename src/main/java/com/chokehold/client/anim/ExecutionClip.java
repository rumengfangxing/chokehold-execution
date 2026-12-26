package com.chokehold.client.anim;

import com.chokehold.common.state.ExecutionStyle;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.util.Mth;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Data-driven paired execution clip loaded from JSON (assets/chokehold_execution/execution_animations/*.json).
 * Synchronizes initiator bones, target bones, root PoseStack motion, camera offsets, and timed VFX events.
 */
public final class ExecutionClip {

    public record TransformKeyframe(float tick, PoseTransform transform, Easing easing) {
    }

    public record CameraSample(float yawOffset, float pitchOffset, float distOffset, float fovOffset, float rollOffset) {
        public static final CameraSample ZERO = new CameraSample(0, 0, 0, 0, 0);

        public CameraSample lerp(CameraSample other, float t) {
            return new CameraSample(
                    Mth.lerp(t, yawOffset, other.yawOffset),
                    Mth.lerp(t, pitchOffset, other.pitchOffset),
                    Mth.lerp(t, distOffset, other.distOffset),
                    Mth.lerp(t, fovOffset, other.fovOffset),
                    Mth.lerp(t, rollOffset, other.rollOffset)
            );
        }
    }

    public record CameraKeyframe(float tick, CameraSample sample, Easing easing) {
    }

    public record ClipEvent(
            float tick,
            String type,
            float intensity,
            float angleDeg,
            float pitchDeg,
            int colorHex
    ) {
    }

    private final String id;
    private final ExecutionStyle style;
    private final boolean wound;
    private final float durationTicks;
    private final float hitTick;
    private final Map<String, List<TransformKeyframe>> initiatorBones;
    private final List<TransformKeyframe> initiatorRoot;
    private final Map<String, List<TransformKeyframe>> targetBones;
    private final List<TransformKeyframe> targetRoot;
    private final List<TransformKeyframe> nonHumanoidTarget;
    private final List<TransformKeyframe> weaponTrack;
    private final List<CameraKeyframe> cameraTrack;
    private final List<ClipEvent> events;

    public ExecutionClip(
            String id,
            ExecutionStyle style,
            boolean wound,
            float durationTicks,
            float hitTick,
            Map<String, List<TransformKeyframe>> initiatorBones,
            List<TransformKeyframe> initiatorRoot,
            Map<String, List<TransformKeyframe>> targetBones,
            List<TransformKeyframe> targetRoot,
            List<TransformKeyframe> nonHumanoidTarget,
            List<TransformKeyframe> weaponTrack,
            List<CameraKeyframe> cameraTrack,
            List<ClipEvent> events
    ) {
        this.id = id;
        this.style = style != null ? style : inferStyleFromId(id);
        this.wound = wound;
        this.durationTicks = Math.max(1.0f, durationTicks);
        this.hitTick = Math.max(1.0f, hitTick);
        this.initiatorBones = initiatorBones;
        this.initiatorRoot = initiatorRoot;
        this.targetBones = targetBones;
        this.targetRoot = targetRoot;
        this.nonHumanoidTarget = nonHumanoidTarget;
        this.weaponTrack = weaponTrack != null ? weaponTrack : Collections.emptyList();
        this.cameraTrack = cameraTrack;
        this.events = events;
    }

    public String getId() {
        return id;
    }

    public ExecutionStyle getStyle() {
        return style;
    }

    public boolean isWound() {
        return wound;
    }

    public float getDurationTicks() {
        return durationTicks;
    }

    public float getHitTick() {
        return hitTick;
    }

    public List<ClipEvent> getEvents() {
        return events;
    }

    @Nullable
    public PoseTransform sampleInitiatorBone(String bone, float tick) {
        return sampleBoneTrack(initiatorBones.get(bone), tick);
    }

    @Nullable
    public PoseTransform sampleTargetBone(String bone, float tick) {
        return sampleBoneTrack(targetBones.get(bone), tick);
    }

    public PoseTransform sampleInitiatorRoot(float tick) {
        PoseTransform t = sampleBoneTrack(initiatorRoot, tick);
        return t != null ? t : PoseTransform.IDENTITY;
    }

    public PoseTransform sampleTargetRoot(float tick) {
        PoseTransform t = sampleBoneTrack(targetRoot, tick);
        return t != null ? t : PoseTransform.IDENTITY;
    }

    public PoseTransform sampleNonHumanoidTarget(float tick) {
        PoseTransform t = sampleBoneTrack(nonHumanoidTarget, tick);
        return t != null ? t : PoseTransform.IDENTITY;
    }

    public boolean hasWeaponTrack() {
        return !weaponTrack.isEmpty();
    }

    public PoseTransform sampleWeapon(float tick) {
        PoseTransform t = sampleBoneTrack(weaponTrack, tick);
        return t != null ? t : PoseTransform.IDENTITY;
    }

    public CameraSample sampleCamera(float tick) {
        if (cameraTrack.isEmpty()) {
            return CameraSample.ZERO;
        }
        if (tick <= cameraTrack.get(0).tick()) {
            return cameraTrack.get(0).sample();
        }
        int last = cameraTrack.size() - 1;
        if (tick >= cameraTrack.get(last).tick()) {
            return cameraTrack.get(last).sample();
        }
        for (int i = 0; i < last; i++) {
            CameraKeyframe a = cameraTrack.get(i);
            CameraKeyframe b = cameraTrack.get(i + 1);
            if (tick >= a.tick() && tick <= b.tick()) {
                float span = Math.max(1e-4f, b.tick() - a.tick());
                float rawT = (tick - a.tick()) / span;
                float eased = b.easing().apply(rawT);
                return a.sample().lerp(b.sample(), eased);
            }
        }
        return cameraTrack.get(last).sample();
    }

    /**
     * Remaps runtime execution ticks to clip timeline ticks so custom server config durations
     * still align the exact hitTick with the clip's authored impact frame.
     */
    public float mapRuntimeTick(float animTicks, float runtimeHitTick, float runtimeMaxTicks) {
        float safeHit = Math.max(1.0f, runtimeHitTick);
        float safeMax = Math.max(safeHit + 1.0f, runtimeMaxTicks);
        if (animTicks <= safeHit) {
            return (animTicks / safeHit) * this.hitTick;
        }
        float postRatio = Mth.clamp((animTicks - safeHit) / (safeMax - safeHit), 0.0f, 1.0f);
        return Mth.lerp(postRatio, this.hitTick, this.durationTicks);
    }

    @Nullable
    private static PoseTransform sampleBoneTrack(@Nullable List<TransformKeyframe> track, float tick) {
        if (track == null || track.isEmpty()) {
            return null;
        }
        if (tick <= track.get(0).tick()) {
            return track.get(0).transform();
        }
        int last = track.size() - 1;
        if (tick >= track.get(last).tick()) {
            return track.get(last).transform();
        }
        for (int i = 0; i < last; i++) {
            TransformKeyframe a = track.get(i);
            TransformKeyframe b = track.get(i + 1);
            if (tick >= a.tick() && tick <= b.tick()) {
                float span = Math.max(1e-4f, b.tick() - a.tick());
                float rawT = (tick - a.tick()) / span;
                float eased = b.easing().apply(rawT);
                return a.transform().lerp(b.transform(), eased);
            }
        }
        return track.get(last).transform();
    }

    // ---- JSON Deserialization ----

    public static ExecutionClip fromJson(String fallbackId, JsonObject root) {
        String id = root.has("id") ? root.get("id").getAsString() : fallbackId;
        ExecutionStyle style = root.has("style")
                ? parseStyle(root.get("style").getAsString(), id)
                : inferStyleFromId(id);
        boolean wound = root.has("wound") ? root.get("wound").getAsBoolean() : id.startsWith("wound_");
        float duration = root.has("durationTicks") ? root.get("durationTicks").getAsFloat() : 30.0f;
        float hitTick = root.has("hitTick") ? root.get("hitTick").getAsFloat() : 18.0f;

        Map<String, List<TransformKeyframe>> initiatorBones = parseBoneMap(root.getAsJsonObject("initiatorBones"), true);
        List<TransformKeyframe> initiatorRoot = parseTrack(root.getAsJsonArray("initiatorRoot"), false);
        Map<String, List<TransformKeyframe>> targetBones = parseBoneMap(root.getAsJsonObject("targetBones"), true);
        List<TransformKeyframe> targetRoot = parseTrack(root.getAsJsonArray("targetRoot"), false);
        List<TransformKeyframe> nonHumanoid = parseTrack(root.getAsJsonArray("nonHumanoidTarget"), false);
        List<TransformKeyframe> weapon = parseTrack(root.getAsJsonArray("weapon"), false);
        List<CameraKeyframe> camera = parseCameraTrack(root.getAsJsonArray("camera"));
        List<ClipEvent> events = parseEvents(root.getAsJsonArray("events"));

        return new ExecutionClip(
                id, style, wound, duration, hitTick,
                initiatorBones, initiatorRoot,
                targetBones, targetRoot,
                nonHumanoid, weapon, camera, events
        );
    }

    private static Map<String, List<TransformKeyframe>> parseBoneMap(@Nullable JsonObject obj, boolean degreesToRadians) {
        if (obj == null) {
            return Collections.emptyMap();
        }
        Map<String, List<TransformKeyframe>> map = new HashMap<>();
        for (Map.Entry<String, JsonElement> entry : obj.entrySet()) {
            if (entry.getValue().isJsonArray()) {
                map.put(entry.getKey(), parseTrack(entry.getValue().getAsJsonArray(), degreesToRadians));
            }
        }
        return map;
    }

    private static List<TransformKeyframe> parseTrack(@Nullable JsonArray arr, boolean degreesToRadians) {
        if (arr == null) {
            return Collections.emptyList();
        }
        List<TransformKeyframe> list = new ArrayList<>(arr.size());
        float mult = degreesToRadians ? Mth.DEG_TO_RAD : 1.0f;
        for (JsonElement el : arr) {
            if (!el.isJsonObject()) {
                continue;
            }
            JsonObject o = el.getAsJsonObject();
            float tick = getFloat(o, "tick", 0.0f);
            float[] rot = getVec3(o, "rot");
            float[] pos = getVec3(o, "pos");
            Easing easing = Easing.parse(o.has("easing") ? o.get("easing").getAsString() : "EASE_IN_OUT_QUAD");
            list.add(new TransformKeyframe(
                    tick,
                    new PoseTransform(rot[0] * mult, rot[1] * mult, rot[2] * mult, pos[0], pos[1], pos[2]),
                    easing
            ));
        }
        list.sort(Comparator.comparingDouble(TransformKeyframe::tick));
        return list;
    }

    private static List<CameraKeyframe> parseCameraTrack(@Nullable JsonArray arr) {
        if (arr == null) {
            return Collections.emptyList();
        }
        List<CameraKeyframe> list = new ArrayList<>(arr.size());
        for (JsonElement el : arr) {
            if (!el.isJsonObject()) {
                continue;
            }
            JsonObject o = el.getAsJsonObject();
            float tick = getFloat(o, "tick", 0.0f);
            float yaw = getFloat(o, "yaw", 0.0f);
            float pitch = getFloat(o, "pitch", 0.0f);
            float dist = getFloat(o, "dist", 0.0f);
            float fov = getFloat(o, "fov", 0.0f);
            float roll = getFloat(o, "roll", 0.0f);
            Easing easing = Easing.parse(o.has("easing") ? o.get("easing").getAsString() : "EASE_IN_OUT_QUAD");
            list.add(new CameraKeyframe(tick, new CameraSample(yaw, pitch, dist, fov, roll), easing));
        }
        list.sort(Comparator.comparingDouble(CameraKeyframe::tick));
        return list;
    }

    private static List<ClipEvent> parseEvents(@Nullable JsonArray arr) {
        if (arr == null) {
            return Collections.emptyList();
        }
        List<ClipEvent> list = new ArrayList<>(arr.size());
        for (JsonElement el : arr) {
            if (!el.isJsonObject()) {
                continue;
            }
            JsonObject o = el.getAsJsonObject();
            float tick = getFloat(o, "tick", 0.0f);
            String type = o.has("type") ? o.get("type").getAsString() : "";
            float intensity = getFloat(o, "intensity", 1.0f);
            float angle = getFloat(o, "angle", 0.0f);
            float pitch = getFloat(o, "pitch", 0.0f);
            int color = parseColor(o, "color", 0xDDE2EC);
            list.add(new ClipEvent(tick, type, intensity, angle, pitch, color));
        }
        list.sort(Comparator.comparingDouble(ClipEvent::tick));
        return list;
    }

    private static ExecutionStyle parseStyle(String raw, String id) {
        if (raw != null && !raw.isBlank()) {
            try {
                return ExecutionStyle.valueOf(raw.trim().toUpperCase(java.util.Locale.ROOT));
            } catch (IllegalArgumentException ignored) {
            }
        }
        return inferStyleFromId(id);
    }

    public static ExecutionStyle inferStyleFromId(String id) {
        if (id == null) {
            return ExecutionStyle.UNARMED;
        }
        String low = id.toLowerCase(java.util.Locale.ROOT);
        if (low.startsWith("sword")) return ExecutionStyle.SWORD;
        if (low.startsWith("dagger")) return ExecutionStyle.DAGGER;
        if (low.startsWith("heavy")) return ExecutionStyle.HEAVY;
        if (low.startsWith("polearm")) return ExecutionStyle.POLEARM;
        if (low.startsWith("katana")) return ExecutionStyle.KATANA;
        return ExecutionStyle.UNARMED;
    }

    private static float getFloat(JsonObject o, String key, float fallback) {
        return o.has(key) ? o.get(key).getAsFloat() : fallback;
    }

    private static float[] getVec3(JsonObject o, String key) {
        if (!o.has(key) || !o.get(key).isJsonArray()) {
            return new float[]{0, 0, 0};
        }
        JsonArray a = o.getAsJsonArray(key);
        return new float[]{
                a.size() > 0 ? a.get(0).getAsFloat() : 0.0f,
                a.size() > 1 ? a.get(1).getAsFloat() : 0.0f,
                a.size() > 2 ? a.get(2).getAsFloat() : 0.0f
        };
    }

    private static int parseColor(JsonObject o, String key, int fallback) {
        if (!o.has(key)) {
            return fallback;
        }
        JsonElement el = o.get(key);
        if (el.isJsonPrimitive() && el.getAsJsonPrimitive().isString()) {
            String hex = el.getAsString().trim();
            if (hex.startsWith("#")) {
                hex = hex.substring(1);
            } else if (hex.startsWith("0x") || hex.startsWith("0X")) {
                hex = hex.substring(2);
            }
            try {
                return Integer.parseInt(hex, 16);
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return el.getAsInt();
    }
}
