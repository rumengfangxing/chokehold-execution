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
 * under assets/chokehold_execution/execution_animations/*.json, automatically grouping multiple
 * lethal variants and non-lethal heavy-wound variants per {@link ExecutionStyle}
 * in deterministic sorted order for multiplayer sync.
 */
public final class ExecutionAnimationRegistry {
    private static final Gson GSON = new Gson();
    private static final Map<String, ExecutionClip> CLIPS_BY_ID = new ConcurrentHashMap<>();
    private static volatile Map<ExecutionStyle, List<ExecutionClip>> LETHAL_POOLS = new EnumMap<>(ExecutionStyle.class);
    private static volatile Map<ExecutionStyle, List<ExecutionClip>> WOUND_POOLS = new EnumMap<>(ExecutionStyle.class);

    private ExecutionAnimationRegistry() {
    }

    public static void reload(ResourceManager resourceManager) {
        CLIPS_BY_ID.clear();
        Map<ExecutionStyle, List<ExecutionClip>> nextLethal = new EnumMap<>(ExecutionStyle.class);
        Map<ExecutionStyle, List<ExecutionClip>> nextWound = new EnumMap<>(ExecutionStyle.class);
        for (ExecutionStyle style : ExecutionStyle.values()) {
            nextLethal.put(style, new ArrayList<>());
            nextWound.put(style, new ArrayList<>());
        }

        Map<ResourceLocation, Resource> found = resourceManager.listResources(
                "execution_animations",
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
                    if (clip.isWound()) {
                        nextWound.get(clip.getStyle()).add(clip);
                    } else {
                        nextLethal.get(clip.getStyle()).add(clip);
                    }
                }
            } catch (Exception e) {
                ChokeholdMod.LOGGER.error("Failed to load execution animation clip {}", loc, e);
            }
        }

        for (List<ExecutionClip> list : nextLethal.values()) {
            list.sort(Comparator.comparing(ExecutionClip::getId));
        }
        for (List<ExecutionClip> list : nextWound.values()) {
            list.sort(Comparator.comparing(ExecutionClip::getId));
        }
        LETHAL_POOLS = nextLethal;
        WOUND_POOLS = nextWound;

        ChokeholdMod.LOGGER.info(
                "Loaded {} chokehold execution animation clips across {} weapon styles.",
                CLIPS_BY_ID.size(),
                nextLethal.size()
        );
    }

    @Nullable
    public static ExecutionClip getClip(ExecutionStyle style) {
        return getClip(style, 0, false);
    }

    @Nullable
    public static ExecutionClip getClip(ExecutionStyle style, int variantSeed) {
        return getClip(style, variantSeed, false);
    }

    /**
     * Deterministically selects one of the registered variants for {@code style} using {@code variantSeed},
     * routing to dedicated heavy-wound break clips when {@code woundOnly} is true.
     */
    @Nullable
    public static ExecutionClip getClip(ExecutionStyle style, int variantSeed, boolean woundOnly) {
        ExecutionStyle safeStyle = style != null ? style : ExecutionStyle.UNARMED;

        if (woundOnly) {
            List<ExecutionClip> woundPool = WOUND_POOLS.get(safeStyle);
            if (woundPool != null && !woundPool.isEmpty()) {
                return woundPool.get(Math.floorMod(variantSeed, woundPool.size()));
            }
            // Fallback to category-appropriate wound break clip
            String fallbackWoundId = switch (safeStyle) {
                case UNARMED -> "wound_unarmed_knee";
                case HEAVY, POLEARM -> "wound_heavy_break";
                case SWORD, DAGGER, KATANA -> "wound_blade_riposte";
            };
            ExecutionClip fallbackWound = CLIPS_BY_ID.get(fallbackWoundId);
            if (fallbackWound != null) {
                return fallbackWound;
            }
        }

        List<ExecutionClip> pool = LETHAL_POOLS.get(safeStyle);
        if (pool != null && !pool.isEmpty()) {
            return pool.get(Math.floorMod(variantSeed, pool.size()));
        }
        ExecutionClip direct = CLIPS_BY_ID.get(safeStyle.getClipId());
        if (direct != null) {
            return direct;
        }
        ExecutionStyle fallbackStyle = safeStyle.isWeapon() ? ExecutionStyle.SWORD : ExecutionStyle.UNARMED;
        List<ExecutionClip> fallbackPool = LETHAL_POOLS.get(fallbackStyle);
        if (fallbackPool != null && !fallbackPool.isEmpty()) {
            return fallbackPool.get(Math.floorMod(variantSeed, fallbackPool.size()));
        }
        return CLIPS_BY_ID.get(fallbackStyle.getClipId());
    }

    public static List<ExecutionClip> getVariants(ExecutionStyle style) {
        List<ExecutionClip> pool = LETHAL_POOLS.get(style);
        return pool != null ? Collections.unmodifiableList(pool) : Collections.emptyList();
    }

    public static List<ExecutionClip> getWoundVariants(ExecutionStyle style) {
        List<ExecutionClip> pool = WOUND_POOLS.get(style);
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
