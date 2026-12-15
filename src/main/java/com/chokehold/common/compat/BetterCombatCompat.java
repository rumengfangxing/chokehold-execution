package com.chokehold.common.compat;

import com.chokehold.ChokeholdMod;
import com.chokehold.common.state.ExecutionStyle;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.DiggerItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TridentItem;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.lang.reflect.Method;
import java.util.Locale;

/**
 * Zero-dependency reflection bridge for Better Combat (1.20.1 Forge).
 * Automatically classifies any Better Combat–attributed modded weapon into an {@link ExecutionStyle}
 * and falls back gracefully to vanilla item classes, tags, and item-ID heuristics when absent.
 */
public final class BetterCombatCompat {
    private static final String BETTER_COMBAT_MOD_ID = "bettercombat";
    private static final TagKey<Item> EXECUTION_WEAPONS_TAG =
            ItemTags.create(new ResourceLocation(ChokeholdMod.MOD_ID, "execution_weapons"));
    public static final TagKey<Item> KATANA_WEAPONS_TAG =
            ItemTags.create(new ResourceLocation(ChokeholdMod.MOD_ID, "katana_weapons"));

    private static volatile boolean initialized = false;
    private static volatile boolean loaded = false;
    @Nullable
    private static Method getAttributesMethod;
    @Nullable
    private static Method categoryMethod;
    @Nullable
    private static Method poseMethod;
    @Nullable
    private static Method isTwoHandedMethod;

    private BetterCombatCompat() {
    }

    public static boolean isBetterCombatLoaded() {
        ensureInit();
        return loaded;
    }

    private static void ensureInit() {
        if (initialized) {
            return;
        }
        synchronized (BetterCombatCompat.class) {
            if (initialized) {
                return;
            }
            try {
                if (ModList.get() != null && ModList.get().isLoaded(BETTER_COMBAT_MOD_ID)) {
                    Class<?> registryClass;
                    try {
                        registryClass = Class.forName("net.bettercombat.logic.WeaponRegistry");
                    } catch (ClassNotFoundException fallback) {
                        registryClass = Class.forName("net.bettercombat.api.WeaponRegistry");
                    }
                    Class<?> attrClass = Class.forName("net.bettercombat.api.WeaponAttributes");
                    getAttributesMethod = registryClass.getMethod("getAttributes", ItemStack.class);
                    try {
                        categoryMethod = attrClass.getMethod("category");
                    } catch (NoSuchMethodException ignored) {
                        categoryMethod = null;
                    }
                    try {
                        poseMethod = attrClass.getMethod("pose");
                    } catch (NoSuchMethodException ignored) {
                        poseMethod = null;
                    }
                    try {
                        isTwoHandedMethod = attrClass.getMethod("isTwoHanded");
                    } catch (NoSuchMethodException ignored) {
                        isTwoHandedMethod = null;
                    }
                    loaded = true;
                    ChokeholdMod.LOGGER.info("Better Combat detected ({}): soft weapon-style execution bridge enabled.", registryClass.getName());
                }
            } catch (Throwable t) {
                loaded = false;
                ChokeholdMod.LOGGER.warn("Better Combat detected but soft bridge failed to initialize: {}", t.toString());
            }
            initialized = true;
        }
    }

    public static boolean isKatanaWeapon(@Nullable LivingEntity entity) {
        return resolveStyle(entity) == ExecutionStyle.KATANA;
    }

    /**
     * Resolves the realistic finisher style for the initiator's current equipment.
     */
    public static ExecutionStyle resolveStyle(@Nullable LivingEntity initiator) {
        if (initiator == null) {
            return ExecutionStyle.UNARMED;
        }
        ItemStack mainHand = initiator.getMainHandItem();
        if (mainHand.isEmpty()) {
            return ExecutionStyle.UNARMED;
        }

        // Explicit katana tag takes top priority
        if (mainHand.is(KATANA_WEAPONS_TAG)) {
            return ExecutionStyle.KATANA;
        }

        ItemStack offHand = initiator.getOffhandItem();

        // 1. Try Better Combat WeaponRegistry via reflection
        if (isBetterCombatLoaded() && getAttributesMethod != null) {
            try {
                Object attrs = getAttributesMethod.invoke(null, mainHand);
                if (attrs != null) {
                    String category = categoryMethod != null ? asString(categoryMethod.invoke(attrs)) : "";
                    String pose = poseMethod != null ? asString(poseMethod.invoke(attrs)) : "";
                    boolean twoHanded = isTwoHandedMethod != null && Boolean.TRUE.equals(isTwoHandedMethod.invoke(attrs));

                    String combinedHint = (category + " " + pose).trim();
                    ExecutionStyle mapped = mapCategory(combinedHint, twoHanded);
                    if (mapped == ExecutionStyle.KATANA) {
                        return ExecutionStyle.KATANA;
                    }

                    // Dual-wielding one-handed weapons -> agile twin-strike dagger/dual style
                    if (!twoHanded && !offHand.isEmpty() && isWeaponLike(offHand, getAttributesMethod)) {
                        if (mapped == ExecutionStyle.DAGGER || mapped == ExecutionStyle.SWORD) {
                            return ExecutionStyle.DAGGER;
                        }
                    }

                    if (mapped != null) {
                        return mapped;
                    }
                }
            } catch (Throwable ignored) {
                // Fall back to vanilla/heuristic classification
            }
        }

        // 2. Vanilla / modded heuristic fallback
        return resolveFallbackStyle(mainHand, offHand);
    }

    private static boolean isWeaponLike(ItemStack stack, @Nullable Method bcGetAttributes) {
        if (stack.isEmpty()) {
            return false;
        }
        if (bcGetAttributes != null) {
            try {
                if (bcGetAttributes.invoke(null, stack) != null) {
                    return true;
                }
            } catch (Throwable ignored) {
            }
        }
        return isFallbackWeapon(stack);
    }

    @Nullable
    static ExecutionStyle mapCategory(String rawCategory, boolean twoHanded) {
        if (rawCategory == null || rawCategory.isEmpty()) {
            return twoHanded ? ExecutionStyle.HEAVY : null;
        }
        String cat = rawCategory.toLowerCase(Locale.ROOT);
        if (cat.contains("fist") || cat.contains("gauntlet")) {
            return ExecutionStyle.UNARMED;
        }
        if (cat.contains("katana") || cat.contains("uchigatana") || cat.contains("tachi")
                || cat.contains("nodachi") || cat.contains("odachi") || cat.contains("wakizashi")
                || cat.contains("iai") || cat.contains("slashblade")) {
            return ExecutionStyle.KATANA;
        }
        if (cat.contains("dagger") || cat.contains("knife") || cat.contains("claw")
                || cat.contains("sickle") || cat.contains("sai") || cat.contains("twin_blade")) {
            return ExecutionStyle.DAGGER;
        }
        if (cat.contains("spear") || cat.contains("halberd") || cat.contains("glaive")
                || cat.contains("lance") || cat.contains("pike") || cat.contains("scythe")
                || cat.contains("trident") || cat.contains("staff") || cat.contains("polearm")
                || cat.contains("naginata")) {
            return ExecutionStyle.POLEARM;
        }
        if (cat.contains("claymore") || cat.contains("greatsword") || cat.contains("axe")
                || cat.contains("hammer") || cat.contains("mace") || cat.contains("anchor")
                || cat.contains("club") || cat.contains("heavy")) {
            return ExecutionStyle.HEAVY;
        }
        return twoHanded ? ExecutionStyle.HEAVY : ExecutionStyle.SWORD;
    }

    private static ExecutionStyle resolveFallbackStyle(ItemStack mainHand, ItemStack offHand) {
        if (!isFallbackWeapon(mainHand)) {
            return ExecutionStyle.UNARMED;
        }

        Item item = mainHand.getItem();
        ResourceLocation key = ForgeRegistries.ITEMS.getKey(item);
        String path = key != null ? key.getPath().toLowerCase(Locale.ROOT) : "";
        String ns = key != null ? key.getNamespace().toLowerCase(Locale.ROOT) : "";

        if (mainHand.is(KATANA_WEAPONS_TAG)
                || ns.contains("slashblade")
                || path.contains("katana") || path.contains("uchigatana") || path.contains("tachi")
                || path.contains("nodachi") || path.contains("odachi") || path.contains("wakizashi")
                || path.contains("nagakiba") || path.contains("slashblade") || path.contains("muramasa")
                || path.contains("yamato")) {
            return ExecutionStyle.KATANA;
        }
        if (item instanceof TridentItem || path.contains("spear") || path.contains("halberd")
                || path.contains("glaive") || path.contains("lance") || path.contains("scythe")
                || path.contains("trident") || path.contains("pike") || path.contains("naginata")) {
            return ExecutionStyle.POLEARM;
        }
        if (path.contains("dagger") || path.contains("knife") || path.contains("dirk")
                || path.contains("stiletto") || path.contains("tanto") || path.contains("claw")
                || path.contains("kunai") || path.contains("shiv")) {
            return ExecutionStyle.DAGGER;
        }
        if (item instanceof AxeItem || path.contains("greatsword") || path.contains("claymore")
                || path.contains("hammer") || path.contains("maul") || path.contains("mace")
                || path.contains("cleaver") || path.contains("battleaxe")) {
            return ExecutionStyle.HEAVY;
        }
        // Dual wielding two swords/weapons in vanilla or modded
        if (!offHand.isEmpty() && isFallbackWeapon(offHand)) {
            return ExecutionStyle.DAGGER;
        }
        if (item instanceof SwordItem || mainHand.is(EXECUTION_WEAPONS_TAG)) {
            return ExecutionStyle.SWORD;
        }
        return ExecutionStyle.SWORD;
    }

    public static boolean isFallbackWeapon(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        Item item = stack.getItem();
        if (item instanceof SwordItem || item instanceof AxeItem || item instanceof TridentItem) {
            return true;
        }
        if (stack.is(EXECUTION_WEAPONS_TAG) || stack.is(KATANA_WEAPONS_TAG)) {
            return true;
        }
        if (item instanceof DiggerItem) {
            return false;
        }
        double bonusDamage = stack.getAttributeModifiers(EquipmentSlot.MAINHAND)
                .get(Attributes.ATTACK_DAMAGE)
                .stream()
                .mapToDouble(mod -> mod.getAmount())
                .sum();
        return bonusDamage > 0.0;
    }

    private static String asString(@Nullable Object obj) {
        return obj == null ? "" : obj.toString();
    }
}
