package com.chokehold.client.anim;

import net.minecraft.util.Mth;

import java.util.Locale;

/**
 * Action-game easing curves for keyframe animation interpolation.
 */
public enum Easing {
    LINEAR,
    EASE_IN_QUAD,
    EASE_OUT_QUAD,
    EASE_IN_OUT_QUAD,
    EASE_IN_CUBIC,
    EASE_OUT_CUBIC,
    EASE_IN_OUT_CUBIC,
    EASE_IN_QUART,
    EASE_OUT_EXPO,
    EASE_OUT_BACK,
    STEP;

    public float apply(float rawT) {
        float t = Mth.clamp(rawT, 0.0f, 1.0f);
        return switch (this) {
            case LINEAR -> t;
            case EASE_IN_QUAD -> t * t;
            case EASE_OUT_QUAD -> 1.0f - (1.0f - t) * (1.0f - t);
            case EASE_IN_OUT_QUAD -> t < 0.5f
                    ? 2.0f * t * t
                    : 1.0f - ((-2.0f * t + 2.0f) * (-2.0f * t + 2.0f)) * 0.5f;
            case EASE_IN_CUBIC -> t * t * t;
            case EASE_OUT_CUBIC -> {
                float inv = 1.0f - t;
                yield 1.0f - inv * inv * inv;
            }
            case EASE_IN_OUT_CUBIC -> t < 0.5f
                    ? 4.0f * t * t * t
                    : 1.0f - (float) Math.pow(-2.0f * t + 2.0f, 3) * 0.5f;
            case EASE_IN_QUART -> t * t * t * t;
            case EASE_OUT_EXPO -> t >= 1.0f ? 1.0f : 1.0f - (float) Math.pow(2.0, -10.0 * t);
            case EASE_OUT_BACK -> {
                float c1 = 1.70158f;
                float c3 = c1 + 1.0f;
                float u = t - 1.0f;
                yield 1.0f + c3 * u * u * u + c1 * u * u;
            }
            case STEP -> t < 1.0f ? 0.0f : 1.0f;
        };
    }

    public static Easing parse(String name) {
        if (name == null || name.isBlank()) {
            return EASE_IN_OUT_QUAD;
        }
        try {
            return Easing.valueOf(name.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return EASE_IN_OUT_QUAD;
        }
    }
}
