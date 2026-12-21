package com.neurolink;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class SanityTest {
    @Test
    void modIdMatchesSpec() {
        assertEquals("neurolink", NeuroLinkMod.MOD_ID);
    }

    @Test
    void t2InterfaceAndLightLinkRecipesStayMidGameWithoutDeepDarkGates() throws Exception {
        JsonObject t2 = loadRecipe("/data/neurolink/recipes/intermediate_neural_interface.json");
        assertEquals("neurolink:neural_upgrade_shaped", t2.get("type").getAsString());
        assertPatternMatchesKeys(t2);
        Set<String> t2Items = extractKeyItems(t2);
        assertTrue(t2Items.contains("neurolink:basic_neural_interface"));
        assertTrue(t2Items.contains("minecraft:diamond"));
        assertTrue(t2Items.contains("minecraft:amethyst_block"));
        assertTrue(t2Items.contains("minecraft:ender_pearl"));
        assertNoDeepDarkItems(t2Items);

        JsonObject lightLink = loadRecipe("/data/neurolink/recipes/chip_light_link.json");
        assertEquals("minecraft:crafting_shaped", lightLink.get("type").getAsString());
        assertPatternMatchesKeys(lightLink);
        Set<String> chipItems = extractKeyItems(lightLink);
        assertTrue(chipItems.contains("minecraft:ender_pearl"));
        assertTrue(chipItems.contains("minecraft:amethyst_shard"));
        assertTrue(chipItems.contains("minecraft:feather"));
        assertTrue(chipItems.contains("minecraft:lapis_lazuli"));
        assertNoDeepDarkItems(chipItems);
    }

    private static JsonObject loadRecipe(String resourcePath) throws Exception {
        try (InputStream is = SanityTest.class.getResourceAsStream(resourcePath)) {
            assertNotNull(is, "Missing recipe resource: " + resourcePath);
            return JsonParser.parseReader(new InputStreamReader(is, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    private static Set<String> extractKeyItems(JsonObject recipe) {
        Set<String> items = new HashSet<>();
        for (Map.Entry<String, JsonElement> entry : recipe.getAsJsonObject("key").entrySet()) {
            items.add(entry.getValue().getAsJsonObject().get("item").getAsString());
        }
        return items;
    }

    private static void assertPatternMatchesKeys(JsonObject recipe) {
        JsonObject keyObj = recipe.getAsJsonObject("key");
        Set<Character> definedKeys = new HashSet<>();
        for (String symbol : keyObj.keySet()) {
            assertEquals(1, symbol.length(), "Recipe key symbol must be 1 char: " + symbol);
            definedKeys.add(symbol.charAt(0));
        }
        Set<Character> usedKeys = new HashSet<>();
        for (JsonElement rowEl : recipe.getAsJsonArray("pattern")) {
            String row = rowEl.getAsString();
            assertTrue(row.length() >= 1 && row.length() <= 3);
            for (int i = 0; i < row.length(); i++) {
                char c = row.charAt(i);
                if (c != ' ') {
                    assertTrue(definedKeys.contains(c), "Undefined pattern char: " + c);
                    usedKeys.add(c);
                }
            }
        }
        assertEquals(definedKeys, usedKeys, "Unused key symbols in recipe pattern");
    }

    private static void assertNoDeepDarkItems(Set<String> items) {
        for (String item : items) {
            assertFalse(item.contains("echo_shard"), "Unexpected Deep Dark bottleneck: " + item);
            assertFalse(item.contains("sculk"), "Unexpected Deep Dark bottleneck: " + item);
        }
    }
}
