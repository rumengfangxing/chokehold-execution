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
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Loads and hot-reloads (via F3+T) all paired execution animation JSON files
 * under assets/chokehold_execution/animations/*.json, automatically grouping multiple
 * variants per {@link ExecutionStyle} in deterministic sorted order for multiplayer sync.
 */
public final class ExecutionAnimationRegistry {
    private static final Gson GSON = new Gson();
    private static final Map<String, ExecutionClip> CLIPS_BY_ID = new ConcurrentHashMap<>();
    private static volatile Map<ExecutionStyle, List<ExecutionClip>> POOLS_BY_STYLE = new EnumMap<>(ExecutionStyle.class);

    private ExecutionAnimationRegistry() {
    }

    public static void reload(ResourceManager resourceManager) {
        CLIPS_BY_ID.clear();
        Map<ExecutionStyle, List<ExecutionClip>> nextPools = new EnumMap<>(ExecutionStyle.class);
        for (ExecutionStyle style : ExecutionStyle.values()) {
            nextPools.put(style, new ArrayList<>());
        }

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
                    CLIPS_BY_ID.put(clip.getId(), clip);
                    nextPools.get(clip.getStyle()).add(clip);
                }
            } catch (Exception e) {
                ChokeholdMod.LOGGER.error("Failed to load execution animation clip {}", loc, e);
            }
        }

        for (List<ExecutionClip> list : nextPools.values()) {
            list.sort(Comparator.comparing(ExecutionClip::getId));
        }
        POOLS_BY_STYLE = nextPools;

        ChokeholdMod.LOGGER.info(
                "Loaded {} chokehold execution animation clips across {} weapon styles.",
                CLIPS_BY_ID.size(),
                nextPools.size()
        );
    }

    @Nullable
    public static ExecutionClip getClip(ExecutionStyle style) {
        return getClip(style, 0);
    }

    /**
     * Deterministically selects one of the registered variants for {@code style} using {@code variantSeed}.
     */
    @Nullable
    public static ExecutionClip getClip(ExecutionStyle style, int variantSeed) {
        ExecutionStyle safeStyle = style != null ? style : ExecutionStyle.UNARMED;
        List<ExecutionClip> pool = POOLS_BY_STYLE.get(safeStyle);
        if (pool != null && !pool.isEmpty()) {
            int idx = Math.floorMod(variantSeed, pool.size());
            return pool.get(idx);
        }
        ExecutionClip direct = CLIPS_BY_ID.get(safeStyle.getClipId());
        if (direct != null) {
            return direct;
        }
        ExecutionStyle fallbackStyle = safeStyle.isWeapon() ? ExecutionStyle.SWORD : ExecutionStyle.UNARMED;
        List<ExecutionClip> fallbackPool = POOLS_BY_STYLE.get(fallbackStyle);
        if (fallbackPool != null && !fallbackPool.isEmpty()) {
            return fallbackPool.get(Math.floorMod(variantSeed, fallbackPool.size()));
        }
        return CLIPS_BY_ID.get(fallbackStyle.getClipId());
    }

    public static List<ExecutionClip> getVariants(ExecutionStyle style) {
        List<ExecutionClip> pool = POOLS_BY_STYLE.get(style);
        return pool != null ? Collections.unmodifiableList(pool) : Collections.emptyList();
    }

    @Nullable
    public static ExecutionClip getClipById(String id) {
        return CLIPS_BY_ID.get(id);
    }

    public static int size() {
        return CLIPS_BY_ID.size();
    }
}
