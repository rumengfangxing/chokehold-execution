package com.chokehold.client.anim;

import com.chokehold.ChokeholdMod;
import com.chokehold.common.state.ExecutionStyle;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;

import javax.annotation.Nullable;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Loads and hot-reloads (via F3+T) all paired execution animation JSON files
 * under assets/chokehold_execution/animations/*.json.
 */
public final class ExecutionAnimationRegistry {
    private static final Gson GSON = new Gson();
    private static final Map<String, ExecutionClip> CLIPS = new ConcurrentHashMap<>();

    private ExecutionAnimationRegistry() {
    }

    public static void reload(ResourceManager resourceManager) {
        CLIPS.clear();
        Map<ResourceLocation, Resource> found = resourceManager.listResources(
                "animations",
                loc -> loc.getNamespace().equals(ChokeholdMod.MOD_ID) && loc.getPath().endsWith(".json")
        );

        for (Map.Entry<ResourceLocation, Resource> entry : found.entrySet()) {
            ResourceLocation loc = entry.getKey();
            String path = loc.getPath();
            String fileName = path.substring(path.lastIndexOf('/') + 1, path.length() - 5);
            try (InputStreamReader reader = new InputStreamReader(entry.getValue().open(), StandardCharsets.UTF_8)) {
                JsonObject json = GSON.fromJson(reader, JsonObject.class);
                if (json != null) {
                    ExecutionClip clip = ExecutionClip.fromJson(fileName, json);
                    CLIPS.put(clip.getId(), clip);
                }
            } catch (Exception e) {
                ChokeholdMod.LOGGER.error("Failed to load execution animation clip {}", loc, e);
            }
        }
        ChokeholdMod.LOGGER.info("Loaded {} chokehold execution animation clips.", CLIPS.size());
    }

    @Nullable
    public static ExecutionClip getClip(ExecutionStyle style) {
        ExecutionClip clip = CLIPS.get(style.getClipId());
        if (clip != null) {
            return clip;
        }
        return style.isWeapon() ? CLIPS.get(ExecutionStyle.SWORD.getClipId()) : CLIPS.get(ExecutionStyle.UNARMED.getClipId());
    }

    @Nullable
    public static ExecutionClip getClipById(String id) {
        return CLIPS.get(id);
    }

    public static int size() {
        return CLIPS.size();
    }
}
