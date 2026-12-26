package com.neurolink.registry;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

class ModSoundsJsonTest {
    private static final Pattern EVENT_ID_PATTERN = Pattern.compile("^[a-z0-9_.-]+:[a-z0-9_./-]+$");
    private static final Path SOUNDS_JSON = Path.of("src/main/resources/assets/neurolink/sounds.json");
    private static final Path EN_US_JSON = Path.of("src/main/resources/assets/neurolink/lang/en_us.json");
    private static final Path ZH_CN_JSON = Path.of("src/main/resources/assets/neurolink/lang/zh_cn.json");

    @Test
    void modSoundsMatchSoundsJsonAndBilingualSubtitles() throws Exception {
        List<String> registeredPaths = ModSounds.ALL_SOUND_PATHS;
        assertEquals(28, registeredPaths.size());
        Set<String> registeredSet = new LinkedHashSet<>(registeredPaths);
        assertEquals(registeredPaths.size(), registeredSet.size(), "Duplicate entries in ModSounds.ALL_SOUND_PATHS");

        JsonObject soundsJson = readJsonObject(SOUNDS_JSON);
        JsonObject enUs = readJsonObject(EN_US_JSON);
        JsonObject zhCn = readJsonObject(ZH_CN_JSON);

        assertEquals(registeredSet, soundsJson.keySet(),
                "sounds.json keys must match ModSounds.ALL_SOUND_PATHS exactly with no missing or orphan entries");

        for (Map.Entry<String, JsonElement> entry : soundsJson.entrySet()) {
            String soundPath = entry.getKey();
            assertTrue(entry.getValue().isJsonObject(), "Sound entry must be an object: " + soundPath);
            JsonObject obj = entry.getValue().getAsJsonObject();

            assertTrue(obj.has("subtitle") && obj.get("subtitle").isJsonPrimitive()
                    && obj.get("subtitle").getAsJsonPrimitive().isString(),
                    "Sound entry missing string subtitle: " + soundPath);
            String subtitleKey = obj.get("subtitle").getAsString();
            assertFalse(subtitleKey.isBlank(), "Subtitle key must not be blank: " + soundPath);

            assertTrue(enUs.has(subtitleKey) && enUs.get(subtitleKey).isJsonPrimitive(),
                    "Missing en_us.json subtitle key: " + subtitleKey);
            assertFalse(enUs.get(subtitleKey).getAsString().isBlank(),
                    "Blank en_us.json subtitle value: " + subtitleKey);

            assertTrue(zhCn.has(subtitleKey) && zhCn.get(subtitleKey).isJsonPrimitive(),
                    "Missing zh_cn.json subtitle key: " + subtitleKey);
            assertFalse(zhCn.get(subtitleKey).getAsString().isBlank(),
                    "Blank zh_cn.json subtitle value: " + subtitleKey);

            assertTrue(obj.has("sounds") && obj.get("sounds").isJsonArray(),
                    "Sound entry missing sounds array: " + soundPath);
            JsonArray soundsArr = obj.getAsJsonArray("sounds");
            assertFalse(soundsArr.isEmpty(), "sounds array must not be empty: " + soundPath);

            for (JsonElement elem : soundsArr) {
                assertTrue(elem.isJsonObject(), "Sound item must be an object: " + soundPath);
                JsonObject item = elem.getAsJsonObject();
                assertEquals("event", item.has("type") ? item.get("type").getAsString() : null,
                        "Sound item must use type='event': " + soundPath);
                assertTrue(item.has("name") && item.get("name").isJsonPrimitive(),
                        "Sound item missing name: " + soundPath);
                String name = item.get("name").getAsString();
                assertTrue(EVENT_ID_PATTERN.matcher(name).matches(),
                        "Sound item name must match namespace:path: " + soundPath + " -> " + name);
            }
        }
    }

    private static JsonObject readJsonObject(Path path) throws Exception {
        assertTrue(Files.exists(path), "Required resource missing: " + path);
        String raw = Files.readString(path, StandardCharsets.UTF_8);
        JsonElement parsed = JsonParser.parseString(raw);
        assertTrue(parsed.isJsonObject(), "Resource root must be JSON object: " + path);
        return parsed.getAsJsonObject();
    }
}
