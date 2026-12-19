package com.neurolink.logic;

import java.util.Locale;

/**
 * Pure keybind label formatting and client keybind lookup bridge shared by tooltips, HUD renderers,
 * and screens. Safely falls back to default labels on dedicated servers or in unit tests.
 */
public final class KeybindLabelFormatter {
    public static final String UNKNOWN_KEY = "key.keyboard.unknown";
    public static final String MOUSE_LEFT_KEY = "key.mouse.left";
    public static final String MOUSE_RIGHT_KEY = "key.mouse.right";
    public static final String MOUSE_MIDDLE_KEY = "key.mouse.middle";
    private static final String MOUSE_PREFIX = "key.mouse.";

    public record ShortKeyStrings(String lmb, String rmb, String mmb, String lmbRmb) {
        public static final ShortKeyStrings ENGLISH_DEFAULT =
                new ShortKeyStrings("LMB", "RMB", "MMB", "L/RMB");
    }

    public interface KeyLabelProvider {
        String openGuiKey();

        String activeAbilityKey();

        String sneakKey();

        String attackKey();

        String useKey();

        String attackOrUseKey();

        default String neuralDiveKey() {
            return "V";
        }
    }

    private static final KeyLabelProvider DEFAULT_PROVIDER = new KeyLabelProvider() {
        @Override
        public String openGuiKey() {
            return "N";
        }

        @Override
        public String activeAbilityKey() {
            return "R";
        }

        @Override
        public String sneakKey() {
            return "Shift";
        }

        @Override
        public String attackKey() {
            return ShortKeyStrings.ENGLISH_DEFAULT.lmb();
        }

        @Override
        public String useKey() {
            return ShortKeyStrings.ENGLISH_DEFAULT.rmb();
        }

        @Override
        public String attackOrUseKey() {
            return ShortKeyStrings.ENGLISH_DEFAULT.lmbRmb();
        }
    };

    private static volatile KeyLabelProvider activeProvider = DEFAULT_PROVIDER;

    private KeybindLabelFormatter() {
    }

    public static void setClientProvider(KeyLabelProvider provider) {
        activeProvider = provider != null ? provider : DEFAULT_PROVIDER;
    }

    public static void resetProvider() {
        activeProvider = DEFAULT_PROVIDER;
    }

    public static String getOpenGuiKeyLabel() {
        return activeProvider.openGuiKey();
    }

    public static String getActiveAbilityKeyLabel() {
        return activeProvider.activeAbilityKey();
    }

    public static String getSneakKeyLabel() {
        return activeProvider.sneakKey();
    }

    public static String getAttackKeyLabel() {
        return activeProvider.attackKey();
    }

    public static String getUseKeyLabel() {
        return activeProvider.useKey();
    }

    public static String getAttackOrUseKeyLabel() {
        return activeProvider.attackOrUseKey();
    }

    public static String getSneakAbilityComboLabel() {
        return formatPlusCombo(getSneakKeyLabel(), getActiveAbilityKeyLabel());
    }

    public static String getSneakUseComboLabel() {
        return formatSpacedCombo(getSneakKeyLabel(), getUseKeyLabel());
    }

    public static String getNeuralDiveKeyLabel() {
        return activeProvider.neuralDiveKey();
    }

    public static String getSneakDiveComboLabel() {
        return formatPlusCombo(getSneakKeyLabel(), getNeuralDiveKeyLabel());
    }

    public static String getSneakAttackComboLabel() {
        return formatPlusCombo(getSneakKeyLabel(), getAttackKeyLabel());
    }

    /**
     * Formats a single bound key into a compact HUD/tooltip label:
     * - Unbound keys keep Minecraft's native localized label (e.g. "Not Bound" / "未指定")
     * - Mouse primary/secondary/middle map to localized short names (e.g. "LMB"/"左键")
     * - Extra mouse buttons (key.mouse.4..) compress to M4, M5, ...
     * - Left/Right Shift, Control, Alt compress to Shift, Ctrl, Alt
     * - Single-character labels normalize to uppercase; other keys keep localized text
     */
    public static String formatKeyLabel(
            String boundTranslationKey,
            String localizedRaw,
            boolean unbound,
            String fallback,
            ShortKeyStrings shortStrings
    ) {
        ShortKeyStrings resolvedShort = shortStrings != null ? shortStrings : ShortKeyStrings.ENGLISH_DEFAULT;
        if (unbound || UNKNOWN_KEY.equals(boundTranslationKey)) {
            return (localizedRaw != null && !localizedRaw.isBlank()) ? localizedRaw : fallback;
        }

        if (boundTranslationKey != null) {
            switch (boundTranslationKey) {
                case MOUSE_LEFT_KEY -> {
                    return resolvedShort.lmb();
                }
                case MOUSE_RIGHT_KEY -> {
                    return resolvedShort.rmb();
                }
                case MOUSE_MIDDLE_KEY -> {
                    return resolvedShort.mmb();
                }
                case "key.keyboard.left.shift", "key.keyboard.right.shift" -> {
                    return "Shift";
                }
                case "key.keyboard.left.control", "key.keyboard.right.control" -> {
                    return "Ctrl";
                }
                case "key.keyboard.left.alt", "key.keyboard.right.alt" -> {
                    return "Alt";
                }
                default -> {
                    if (boundTranslationKey.startsWith(MOUSE_PREFIX)) {
                        String suffix = boundTranslationKey.substring(MOUSE_PREFIX.length());
                        if (!suffix.isEmpty() && isAsciiDigits(suffix)) {
                            return "M" + suffix;
                        }
                    }
                }
            }
        }

        if (localizedRaw == null || localizedRaw.isBlank()) {
            return fallback;
        }
        return localizedRaw.length() == 1 ? localizedRaw.toUpperCase(Locale.ROOT) : localizedRaw;
    }

    /**
     * Formats combined Attack/Use cockpit ability prompts cleanly.
     * Uses compact localized "L/RMB" ("左/右键") when at vanilla mouse defaults,
     * otherwise joins the two rebound labels explicitly (e.g. "RMB/LMB", "F/RMB", "J/K").
     */
    public static String formatDualActionLabel(
            String attackTranslationKey,
            String attackFormattedLabel,
            String useTranslationKey,
            String useFormattedLabel,
            ShortKeyStrings shortStrings
    ) {
        ShortKeyStrings resolvedShort = shortStrings != null ? shortStrings : ShortKeyStrings.ENGLISH_DEFAULT;
        if (MOUSE_LEFT_KEY.equals(attackTranslationKey) && MOUSE_RIGHT_KEY.equals(useTranslationKey)) {
            return resolvedShort.lmbRmb();
        }
        return attackFormattedLabel + "/" + useFormattedLabel;
    }

    public static String formatPlusCombo(String modifier, String action) {
        return modifier + "+" + action;
    }

    public static String formatSpacedCombo(String modifier, String action) {
        return modifier + " + " + action;
    }

    private static boolean isAsciiDigits(String value) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }
}
