package com.neurolink.logic;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.neurolink.logic.KeybindLabelFormatter.KeyLabelProvider;
import com.neurolink.logic.KeybindLabelFormatter.ShortKeyStrings;
import com.neurolink.logic.ProjectionMobRegistry.CockpitAbilityInput;
import com.neurolink.logic.ProjectionMobRegistry.MobProfile;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class KeybindLabelFormatterTest {
    @AfterEach
    void tearDown() {
        KeybindLabelFormatter.resetProvider();
    }

    @Test
    void mouseAndModifierKeysFormatCompactlyAcrossLanguages() {
        ShortKeyStrings zh = new ShortKeyStrings("左键", "右键", "中键", "左/右键");

        assertEquals("LMB", KeybindLabelFormatter.formatKeyLabel(
                "key.mouse.left", "Left Button", false, "LMB", ShortKeyStrings.ENGLISH_DEFAULT));
        assertEquals("右键", KeybindLabelFormatter.formatKeyLabel(
                "key.mouse.right", "鼠标右键", false, "RMB", zh));
        assertEquals("MMB", KeybindLabelFormatter.formatKeyLabel(
                "key.mouse.middle", "Middle Button", false, "MMB", ShortKeyStrings.ENGLISH_DEFAULT));
        assertEquals("M4", KeybindLabelFormatter.formatKeyLabel(
                "key.mouse.4", "Button 4", false, "M4", ShortKeyStrings.ENGLISH_DEFAULT));
        assertEquals("M5", KeybindLabelFormatter.formatKeyLabel(
                "key.mouse.5", "鼠标按键5", false, "M5", zh));

        assertEquals("Shift", KeybindLabelFormatter.formatKeyLabel(
                "key.keyboard.left.shift", "Left Shift", false, "Shift", ShortKeyStrings.ENGLISH_DEFAULT));
        assertEquals("Shift", KeybindLabelFormatter.formatKeyLabel(
                "key.keyboard.right.shift", "右Shift", false, "Shift", zh));
        assertEquals("Ctrl", KeybindLabelFormatter.formatKeyLabel(
                "key.keyboard.left.control", "左Ctrl", false, "Ctrl", zh));
        assertEquals("Alt", KeybindLabelFormatter.formatKeyLabel(
                "key.keyboard.right.alt", "Right Alt", false, "Alt", ShortKeyStrings.ENGLISH_DEFAULT));
    }

    @Test
    void singleCharactersUppercaseWhileLongAndUnboundKeysPreserveLocalizedText() {
        ShortKeyStrings zh = new ShortKeyStrings("左键", "右键", "中键", "左/右键");

        assertEquals("R", KeybindLabelFormatter.formatKeyLabel(
                "key.keyboard.r", "r", false, "R", ShortKeyStrings.ENGLISH_DEFAULT));
        assertEquals("V", KeybindLabelFormatter.formatKeyLabel(
                "key.keyboard.v", "v", false, "V", zh));
        assertEquals("Caps Lock", KeybindLabelFormatter.formatKeyLabel(
                "key.keyboard.caps.lock", "Caps Lock", false, "Caps", ShortKeyStrings.ENGLISH_DEFAULT));
        assertEquals("空格", KeybindLabelFormatter.formatKeyLabel(
                "key.keyboard.space", "空格", false, "Space", zh));

        assertEquals("Not Bound", KeybindLabelFormatter.formatKeyLabel(
                "key.keyboard.unknown", "Not Bound", true, "R", ShortKeyStrings.ENGLISH_DEFAULT));
        assertEquals("未指定", KeybindLabelFormatter.formatKeyLabel(
                "key.keyboard.unknown", "未指定", true, "R", zh));
        assertEquals("未指定", KeybindLabelFormatter.formatKeyLabel(
                "key.keyboard.r", "未指定", true, "R", zh));
    }

    @Test
    void dualActionCompactsDefaultMousePairAndExpandsWhenRebound() {
        ShortKeyStrings zh = new ShortKeyStrings("左键", "右键", "中键", "左/右键");

        assertEquals("L/RMB", KeybindLabelFormatter.formatDualActionLabel(
                "key.mouse.left", "LMB", "key.mouse.right", "RMB", ShortKeyStrings.ENGLISH_DEFAULT));
        assertEquals("左/右键", KeybindLabelFormatter.formatDualActionLabel(
                "key.mouse.left", "左键", "key.mouse.right", "右键", zh));

        assertEquals("右键/左键", KeybindLabelFormatter.formatDualActionLabel(
                "key.mouse.right", "右键", "key.mouse.left", "左键", zh));
        assertEquals("F/RMB", KeybindLabelFormatter.formatDualActionLabel(
                "key.keyboard.f", "F", "key.mouse.right", "RMB", ShortKeyStrings.ENGLISH_DEFAULT));
        assertEquals("J/M4", KeybindLabelFormatter.formatDualActionLabel(
                "key.keyboard.j", "J", "key.mouse.4", "M4", ShortKeyStrings.ENGLISH_DEFAULT));
    }

    @Test
    void clientProviderCombosUpdateDynamicallyAndResetCleanly() {
        assertEquals("N", KeybindLabelFormatter.getOpenGuiKeyLabel());
        assertEquals("R", KeybindLabelFormatter.getActiveAbilityKeyLabel());
        assertEquals("V", KeybindLabelFormatter.getNeuralDiveKeyLabel());
        assertEquals("Shift+R", KeybindLabelFormatter.getSneakAbilityComboLabel());
        assertEquals("Shift+V", KeybindLabelFormatter.getSneakDiveComboLabel());
        assertEquals("Shift + RMB", KeybindLabelFormatter.getSneakUseComboLabel());

        KeybindLabelFormatter.setClientProvider(new KeyLabelProvider() {
            @Override public String openGuiKey() { return "G"; }
            @Override public String activeAbilityKey() { return "M4"; }
            @Override public String sneakKey() { return "Ctrl"; }
            @Override public String attackKey() { return "F"; }
            @Override public String useKey() { return "K"; }
            @Override public String attackOrUseKey() { return "F/K"; }
            @Override public String neuralDiveKey() { return "Z"; }
        });

        assertEquals("G", KeybindLabelFormatter.getOpenGuiKeyLabel());
        assertEquals("M4", KeybindLabelFormatter.getActiveAbilityKeyLabel());
        assertEquals("Z", KeybindLabelFormatter.getNeuralDiveKeyLabel());
        assertEquals("Ctrl+M4", KeybindLabelFormatter.getSneakAbilityComboLabel());
        assertEquals("Ctrl+Z", KeybindLabelFormatter.getSneakDiveComboLabel());
        assertEquals("Ctrl + K", KeybindLabelFormatter.getSneakUseComboLabel());
    }

    @Test
    void allLangFilesAndMobProfilesMatchDynamicKeyPlaceholders() throws Exception {
        Map<String, String> en = loadLang("/assets/neurolink/lang/en_us.json");
        Map<String, String> zh = loadLang("/assets/neurolink/lang/zh_cn.json");
        assertEquals(en.keySet(), zh.keySet(), "EN and ZH translation keys must match");

        for (String langKey : new String[]{
                "key.neurolink.short.lmb",
                "key.neurolink.short.rmb",
                "key.neurolink.short.mmb",
                "key.neurolink.short.lmb_rmb",
                "tooltip.neurolink.builtin_open_gui"
        }) {
            assertTrue(en.containsKey(langKey), "Missing EN key: " + langKey);
        }

        // Non-GUI world key prompts must use placeholders rather than hardcoded Shift / mouse strings
        for (Map.Entry<String, String> entry : en.entrySet()) {
            String key = entry.getKey();
            if (key.equals("gui.neurolink.remote_terminal_actions")) {
                continue;
            }
            String enVal = entry.getValue();
            String zhVal = zh.get(key);
            assertFalse(enVal.contains("[LMB]") || enVal.contains("[RMB]") || enVal.contains("[L/RMB]"),
                    "Hardcoded mouse key tag in EN key " + key + ": " + enVal);
            assertFalse(enVal.contains("Shift+") || enVal.contains("Sneak +"),
                    "Hardcoded sneak modifier in EN key " + key + ": " + enVal);
            assertFalse(zhVal.contains("[左键]") || zhVal.contains("[右键]") || zhVal.contains("[左/右键]"),
                    "Hardcoded mouse key tag in ZH key " + key + ": " + zhVal);
            assertFalse(zhVal.contains("Shift+") || zhVal.contains("潜行+"),
                    "Hardcoded sneak modifier in ZH key " + key + ": " + zhVal);
        }

        for (MobProfile profile : ProjectionMobRegistry.getAllProfiles()) {
            assertNotNull(profile.abilityInput(), "Null abilityInput for " + profile.id());
            String enVal = en.get(profile.abilityKey());
            String zhVal = zh.get(profile.abilityKey());
            assertNotNull(enVal, "Missing ability key in EN: " + profile.abilityKey());
            assertNotNull(zhVal, "Missing ability key in ZH: " + profile.abilityKey());
            if (profile.abilityInput() != CockpitAbilityInput.PASSIVE) {
                assertTrue(enVal.contains("[%s]"), "Expected [%s] in EN for " + profile.id() + ": " + enVal);
                assertTrue(zhVal.contains("[%s]"), "Expected [%s] in ZH for " + profile.id() + ": " + zhVal);
            }
        }
    }

    private static Map<String, String> loadLang(String resourcePath) throws Exception {
        try (InputStream is = KeybindLabelFormatterTest.class.getResourceAsStream(resourcePath)) {
            assertNotNull(is, "Missing resource: " + resourcePath);
            return new Gson().fromJson(
                    new InputStreamReader(is, StandardCharsets.UTF_8),
                    new TypeToken<Map<String, String>>() {
                    }.getType()
            );
        }
    }
}
