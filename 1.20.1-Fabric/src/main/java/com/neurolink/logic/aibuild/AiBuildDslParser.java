package com.neurolink.logic.aibuild;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.neurolink.logic.aibuild.AiBuildPlan.Clear;
import com.neurolink.logic.aibuild.AiBuildPlan.Cone;
import com.neurolink.logic.aibuild.AiBuildPlan.Cylinder;
import com.neurolink.logic.aibuild.AiBuildPlan.Dome;
import com.neurolink.logic.aibuild.AiBuildPlan.Door;
import com.neurolink.logic.aibuild.AiBuildPlan.Fill;
import com.neurolink.logic.aibuild.AiBuildPlan.GableRoof;
import com.neurolink.logic.aibuild.AiBuildPlan.HollowBox;
import com.neurolink.logic.aibuild.AiBuildPlan.LocalPos;
import com.neurolink.logic.aibuild.AiBuildPlan.LocalXZ;
import com.neurolink.logic.aibuild.AiBuildPlan.Pillars;
import com.neurolink.logic.aibuild.AiBuildPlan.Place;
import com.neurolink.logic.aibuild.AiBuildPlan.Primitive;
import com.neurolink.logic.aibuild.AiBuildPlan.Replace;
import com.neurolink.logic.aibuild.AiBuildPlan.WindowRow;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Fault-tolerant parser converting LLM text (raw JSON, Markdown fenced code blocks,
 * or prose wrapping JSON) into a clamped, size-limited {@link AiBuildPlan}.
 */
public final class AiBuildDslParser {
    private AiBuildDslParser() {
    }

    public static AiBuildPlan parse(String rawResponse, int maxBuildSize, int maxPrimitives) {
        int safeSize = Math.max(1, maxBuildSize);
        int safeMaxPrim = Math.max(1, maxPrimitives);
        String jsonText = extractJsonPayload(rawResponse);
        if (jsonText == null || jsonText.isBlank()) {
            return new AiBuildPlan("", List.of(), 0, 0);
        }

        JsonElement rootEl;
        try {
            rootEl = JsonParser.parseString(jsonText);
        } catch (Exception ex) {
            return new AiBuildPlan("", List.of(), 0, 0);
        }

        String summary = "";
        JsonArray array = null;
        if (rootEl.isJsonObject()) {
            JsonObject root = rootEl.getAsJsonObject();
            summary = optString(root, "summary", "description", "notes");
            if (summary.isEmpty() && root.has("layout") && root.get("layout").isJsonObject()) {
                summary = optString(root.getAsJsonObject("layout"), "style", "theme", "summary");
            }
            if (root.has("buildings") || root.has("layoutType")) {
                try {
                    return new AiBuildPlan(summary, ArchitectPlan.compile(SiteLayouts.expand(root,safeSize), safeSize, safeMaxPrim), 0, 0);
                } catch (RuntimeException invalidLayout) {
                    return new AiBuildPlan(summary, List.of(), 1, 0);
                }
            }
            array = firstArray(root, "primitives", "operations", "plan", "actions");
        } else if (rootEl.isJsonArray()) {
            array = rootEl.getAsJsonArray();
        }
        if (safeSize>48 || array == null || array.isEmpty()) {
            return new AiBuildPlan(summary, List.of(), 0, 0);
        }

        int maxCoord = safeSize - 1;
        List<Primitive> result = new ArrayList<>();
        int skipped = 0;
        int truncated = 0;

        for (JsonElement el : array) {
            if (!el.isJsonObject()) {
                skipped++;
                continue;
            }
            Primitive parsed = parsePrimitive(el.getAsJsonObject(), maxCoord);
            if (parsed == null) {
                skipped++;
                continue;
            }
            if (result.size() >= safeMaxPrim) {
                truncated++;
                continue;
            }
            result.add(parsed);
        }

        return new AiBuildPlan(summary, result, skipped, truncated);
    }

    /**
     * Extracts JSON from fenced markdown blocks or the outermost balanced JSON object/array.
     */
    public static String extractJsonPayload(String raw) {
        if (raw == null) {
            return null;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return null;
        }

        // 1. Prefer ```json ... ``` fenced block if present
        int fenceStart = findFenceStart(trimmed);
        if (fenceStart >= 0) {
            int newline = trimmed.indexOf('\n', fenceStart);
            if (newline >= 0) {
                int fenceEnd = trimmed.indexOf("```", newline + 1);
                if (fenceEnd > newline) {
                    String inner = trimmed.substring(newline + 1, fenceEnd).trim();
                    if (inner.startsWith("{") || inner.startsWith("[")) {
                        return inner;
                    }
                }
            }
        }

        // 2. Directly valid wrapper
        if ((trimmed.startsWith("{") && trimmed.endsWith("}"))
                || (trimmed.startsWith("[") && trimmed.endsWith("]"))) {
            return trimmed;
        }

        // 3. Scan for outermost balanced {...} or [...]
        int objIdx = trimmed.indexOf('{');
        int arrIdx = trimmed.indexOf('[');
        int start = -1;
        if (objIdx >= 0 && arrIdx >= 0) {
            start = Math.min(objIdx, arrIdx);
        } else {
            start = Math.max(objIdx, arrIdx);
        }
        if (start < 0) {
            return null;
        }
        char open = trimmed.charAt(start);
        char close = open == '{' ? '}' : ']';
        int depth = 0;
        boolean inString = false;
        boolean escaped = false;
        for (int i = start; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (inString) {
                if (escaped) {
                    escaped = false;
                } else if (c == '\\') {
                    escaped = true;
                } else if (c == '"') {
                    inString = false;
                }
                continue;
            }
            if (c == '"') {
                inString = true;
            } else if (c == open) {
                depth++;
            } else if (c == close) {
                depth--;
                if (depth == 0) {
                    return trimmed.substring(start, i + 1);
                }
            }
        }
        return null;
    }

    private static int findFenceStart(String text) {
        String lower = text.toLowerCase(Locale.ROOT);
        int jsonFence = lower.indexOf("```json");
        if (jsonFence >= 0) {
            return jsonFence;
        }
        return lower.indexOf("```");
    }

    private static Primitive parsePrimitive(JsonObject obj, int maxCoord) {
        String type = optString(obj, "type", "op", "action").toLowerCase(Locale.ROOT);
        return switch (type) {
            case "fill" -> parseFill(obj, maxCoord);
            case "hollow_box", "hollowbox", "box" -> parseHollowBox(obj, maxCoord);
            case "cylinder" -> parseCylinder(obj, maxCoord);
            case "gable_roof", "gableroof", "roof" -> parseGableRoof(obj, maxCoord);
            case "replace" -> parseReplace(obj, maxCoord);
            case "clear" -> parseClear(obj, maxCoord);
            case "place", "set" -> parsePlace(obj, maxCoord);
            case "door" -> parseDoor(obj, maxCoord);
            case "pillars", "pillar" -> parsePillars(obj, maxCoord);
            case "window_row", "windowrow", "windows" -> parseWindowRow(obj, maxCoord);
            case "cone", "spire" -> parseCone(obj, maxCoord);
            case "dome", "hemisphere" -> parseDome(obj, maxCoord);
            default -> null;
        };
    }

    private static Fill parseFill(JsonObject obj, int maxCoord) {
        LocalPos from = readPos(obj, "from", maxCoord);
        LocalPos to = readPos(obj, "to", maxCoord);
        String block = optString(obj, "block", "state", "material");
        if (from == null || to == null || block.isEmpty()) {
            return null;
        }
        LocalPos[] norm = normalizeBox(from, to);
        return new Fill(norm[0], norm[1], block);
    }

    private static HollowBox parseHollowBox(JsonObject obj, int maxCoord) {
        LocalPos from = readPos(obj, "from", maxCoord);
        LocalPos to = readPos(obj, "to", maxCoord);
        String wall = optString(obj, "wall", "block", "state");
        String floor = optNullableString(obj, "floor", "floorBlock", "floor_block");
        String roof = optNullableString(obj, "roof", "roofBlock", "roof_block");
        if (from == null || to == null || wall.isEmpty()) {
            return null;
        }
        LocalPos[] norm = normalizeBox(from, to);
        return new HollowBox(norm[0], norm[1], wall, floor, roof);
    }

    private static Cylinder parseCylinder(JsonObject obj, int maxCoord) {
        LocalXZ center = readXZ(obj, "center", maxCoord);
        Integer yStart = readInt(obj, "yStart", "y_start", "yMin", "y_min");
        Integer yEnd = readInt(obj, "yEnd", "y_end", "yMax", "y_max");
        Integer radius = readInt(obj, "radius", "r");
        String block = optString(obj, "block", "state", "material");
        boolean hollow = readBool(obj, "hollow", false);
        if (center == null || yStart == null || yEnd == null || radius == null || block.isEmpty()) {
            return null;
        }
        int cy0 = clamp(Math.min(yStart, yEnd), 0, maxCoord);
        int cy1 = clamp(Math.max(yStart, yEnd), 0, maxCoord);
        int clampedRadius = clamp(radius, 0, Math.max(1, maxCoord));
        return new Cylinder(center, cy0, cy1, clampedRadius, block, hollow);
    }

    private static GableRoof parseGableRoof(JsonObject obj, int maxCoord) {
        LocalPos from = readPos(obj, "from", maxCoord);
        LocalPos to = readPos(obj, "to", maxCoord);
        String axis = optString(obj, "axis").toLowerCase(Locale.ROOT);
        if (!axis.equals("x") && !axis.equals("z")) {
            axis = "x";
        }
        String stairBlock = optString(obj, "stairBlock", "stair_block", "stairs", "stair");
        String fillBlock = optString(obj, "fillBlock", "fill_block", "gableBlock", "block");
        if (from == null || to == null || stairBlock.isEmpty()) {
            return null;
        }
        if (fillBlock.isEmpty()) {
            fillBlock = stairBlock;
        }
        boolean overhang = readBool(obj, "overhang", false);
        LocalPos[] norm = normalizeBox(from, to);
        return new GableRoof(norm[0], norm[1], axis, stairBlock, fillBlock, overhang);
    }

    private static Replace parseReplace(JsonObject obj, int maxCoord) {
        LocalPos from = readPos(obj, "from", maxCoord);
        LocalPos to = readPos(obj, "to", maxCoord);
        String target = optString(obj, "targetBlock", "target_block", "target", "oldBlock", "fromBlock");
        String next = optString(obj, "newBlock", "new_block", "block", "toBlock", "with");
        if (from == null || to == null || target.isEmpty() || next.isEmpty()) {
            return null;
        }
        LocalPos[] norm = normalizeBox(from, to);
        return new Replace(norm[0], norm[1], target, next);
    }

    private static Clear parseClear(JsonObject obj, int maxCoord) {
        LocalPos from = readPos(obj, "from", maxCoord);
        LocalPos to = readPos(obj, "to", maxCoord);
        if (from == null || to == null) {
            return null;
        }
        LocalPos[] norm = normalizeBox(from, to);
        return new Clear(norm[0], norm[1]);
    }

    private static Place parsePlace(JsonObject obj, int maxCoord) {
        LocalPos pos = readPos(obj, "pos", maxCoord);
        String block = optString(obj, "block", "state", "material");
        if (pos == null || block.isEmpty()) {
            return null;
        }
        return new Place(pos, block);
    }

    private static Door parseDoor(JsonObject obj, int maxCoord) {
        LocalPos pos = readPos(obj, "pos", maxCoord);
        if (pos == null) {
            return null;
        }
        String facing = optString(obj, "facing", "direction").toLowerCase(Locale.ROOT);
        if (!facing.equals("north") && !facing.equals("south") && !facing.equals("east") && !facing.equals("west")) {
            facing = "south";
        }
        String block = optString(obj, "block", "state", "material");
        if (block.isEmpty()) {
            block = "minecraft:oak_door";
        }
        return new Door(pos, facing, block);
    }

    private static Pillars parsePillars(JsonObject obj, int maxCoord) {
        Integer yStart = readInt(obj, "yStart", "y_start", "yMin", "y_min");
        Integer yEnd = readInt(obj, "yEnd", "y_end", "yMax", "y_max");
        String block = optString(obj, "block", "state", "material");
        if (block.isEmpty()) {
            return null;
        }
        List<LocalXZ> positions = new ArrayList<>();
        JsonElement posArrEl = obj.get("positions");
        if (posArrEl != null && posArrEl.isJsonArray()) {
            for (JsonElement item : posArrEl.getAsJsonArray()) {
                LocalXZ xz = parseSingleXZ(item, maxCoord);
                if (xz != null) {
                    positions.add(xz);
                }
            }
        }
        if (positions.isEmpty()) {
            LocalPos from = readPos(obj, "from", maxCoord);
            LocalPos to = readPos(obj, "to", maxCoord);
            if (from != null && to != null) {
                LocalPos[] norm = normalizeBox(from, to);
                int x0 = norm[0].x();
                int x1 = norm[1].x();
                int z0 = norm[0].z();
                int z1 = norm[1].z();
                if (yStart == null) {
                    yStart = norm[0].y();
                }
                if (yEnd == null) {
                    yEnd = norm[1].y();
                }
                Integer spacingObj = readInt(obj, "spacing", "step");
                int spacing = spacingObj != null && spacingObj >= 2 ? spacingObj : 0;
                addCornerAndSpacedPositions(positions, x0, x1, z0, z1, spacing);
            }
        }
        if (positions.isEmpty() || yStart == null || yEnd == null) {
            return null;
        }
        int cy0 = clamp(Math.min(yStart, yEnd), 0, maxCoord);
        int cy1 = clamp(Math.max(yStart, yEnd), 0, maxCoord);
        return new Pillars(positions, cy0, cy1, block);
    }

    private static void addCornerAndSpacedPositions(List<LocalXZ> out, int x0, int x1, int z0, int z1, int spacing) {
        java.util.LinkedHashSet<LocalXZ> unique = new java.util.LinkedHashSet<>();
        unique.add(new LocalXZ(x0, z0));
        unique.add(new LocalXZ(x1, z0));
        unique.add(new LocalXZ(x0, z1));
        unique.add(new LocalXZ(x1, z1));
        if (spacing >= 2) {
            for (int x = x0 + spacing; x < x1; x += spacing) {
                unique.add(new LocalXZ(x, z0));
                unique.add(new LocalXZ(x, z1));
            }
            for (int z = z0 + spacing; z < z1; z += spacing) {
                unique.add(new LocalXZ(x0, z));
                unique.add(new LocalXZ(x1, z));
            }
        }
        out.addAll(unique);
    }

    private static WindowRow parseWindowRow(JsonObject obj, int maxCoord) {
        LocalPos from = readPos(obj, "from", maxCoord);
        LocalPos to = readPos(obj, "to", maxCoord);
        if (from == null || to == null) {
            return null;
        }
        String block = optString(obj, "block", "state", "material");
        if (block.isEmpty()) {
            block = "minecraft:glass_pane";
        }
        String sill = optNullableString(obj, "sill", "sillBlock", "sill_block");
        Integer stepObj = readInt(obj, "step", "spacing");
        int step = stepObj != null ? clamp(stepObj, 1, Math.max(1, maxCoord)) : 2;
        LocalPos[] norm = normalizeBox(from, to);
        return new WindowRow(norm[0], norm[1], block, sill, step);
    }

    private static Cone parseCone(JsonObject obj, int maxCoord) {
        LocalXZ center = readXZ(obj, "center", maxCoord);
        Integer yStart = readInt(obj, "yStart", "y_start", "y");
        Integer radius = readInt(obj, "radius", "r");
        Integer height = readInt(obj, "height", "h");
        String block = optString(obj, "block", "state", "material");
        boolean hollow = readBool(obj, "hollow", true);
        if (center == null || yStart == null || radius == null || block.isEmpty()) {
            return null;
        }
        int clampedR = clamp(radius, 1, Math.max(1, maxCoord));
        int clampedH = clamp(height != null ? height : clampedR + 1, 1, Math.max(1, maxCoord + 1));
        int cy0 = clamp(yStart, 0, maxCoord);
        return new Cone(center, cy0, clampedR, clampedH, block, hollow);
    }

    private static Dome parseDome(JsonObject obj, int maxCoord) {
        LocalXZ center = readXZ(obj, "center", maxCoord);
        Integer yStart = readInt(obj, "yStart", "y_start", "y");
        Integer radius = readInt(obj, "radius", "r");
        String block = optString(obj, "block", "state", "material");
        boolean hollow = readBool(obj, "hollow", true);
        if (center == null || yStart == null || radius == null || block.isEmpty()) {
            return null;
        }
        int clampedR = clamp(radius, 1, Math.max(1, maxCoord));
        int cy0 = clamp(yStart, 0, maxCoord);
        return new Dome(center, cy0, clampedR, block, hollow);
    }

    private static LocalXZ parseSingleXZ(JsonElement el, int maxCoord) {
        if (el == null || el.isJsonNull()) {
            return null;
        }
        if (el.isJsonArray()) {
            JsonArray arr = el.getAsJsonArray();
            if (arr.size() >= 2) {
                Integer x = asInt(arr.get(0));
                Integer z = asInt(arr.size() == 3 ? arr.get(2) : arr.get(1));
                if (x != null && z != null) {
                    return new LocalXZ(clamp(x, 0, maxCoord), clamp(z, 0, maxCoord));
                }
            }
            return null;
        }
        if (el.isJsonObject()) {
            JsonObject p = el.getAsJsonObject();
            Integer x = asInt(p.get("x"));
            Integer z = asInt(p.get("z"));
            if (x != null && z != null) {
                return new LocalXZ(clamp(x, 0, maxCoord), clamp(z, 0, maxCoord));
            }
        }
        return null;
    }

    private static LocalPos[] normalizeBox(LocalPos a, LocalPos b) {
        return new LocalPos[]{
                new LocalPos(Math.min(a.x(), b.x()), Math.min(a.y(), b.y()), Math.min(a.z(), b.z())),
                new LocalPos(Math.max(a.x(), b.x()), Math.max(a.y(), b.y()), Math.max(a.z(), b.z()))
        };
    }

    private static LocalPos readPos(JsonObject obj, String key, int maxCoord) {
        JsonElement el = obj.get(key);
        if (el == null || el.isJsonNull()) {
            return null;
        }
        if (el.isJsonArray()) {
            JsonArray arr = el.getAsJsonArray();
            if (arr.size() != 3) {
                return null;
            }
            Integer x = asInt(arr.get(0));
            Integer y = asInt(arr.get(1));
            Integer z = asInt(arr.get(2));
            if (x == null || y == null || z == null) {
                return null;
            }
            return new LocalPos(clamp(x, 0, maxCoord), clamp(y, 0, maxCoord), clamp(z, 0, maxCoord));
        }
        if (el.isJsonObject()) {
            JsonObject p = el.getAsJsonObject();
            Integer x = asInt(p.get("x"));
            Integer y = asInt(p.get("y"));
            Integer z = asInt(p.get("z"));
            if (x == null || y == null || z == null) {
                return null;
            }
            return new LocalPos(clamp(x, 0, maxCoord), clamp(y, 0, maxCoord), clamp(z, 0, maxCoord));
        }
        return null;
    }

    private static LocalXZ readXZ(JsonObject obj, String key, int maxCoord) {
        JsonElement el = obj.get(key);
        if (el == null || el.isJsonNull()) {
            return null;
        }
        if (el.isJsonArray()) {
            JsonArray arr = el.getAsJsonArray();
            if (arr.size() == 2) {
                Integer x = asInt(arr.get(0));
                Integer z = asInt(arr.get(1));
                if (x == null || z == null) {
                    return null;
                }
                return new LocalXZ(clamp(x, 0, maxCoord), clamp(z, 0, maxCoord));
            }
            if (arr.size() == 3) {
                Integer x = asInt(arr.get(0));
                Integer z = asInt(arr.get(2));
                if (x == null || z == null) {
                    return null;
                }
                return new LocalXZ(clamp(x, 0, maxCoord), clamp(z, 0, maxCoord));
            }
            return null;
        }
        if (el.isJsonObject()) {
            JsonObject p = el.getAsJsonObject();
            Integer x = asInt(p.get("x"));
            Integer z = asInt(p.get("z"));
            if (x == null || z == null) {
                return null;
            }
            return new LocalXZ(clamp(x, 0, maxCoord), clamp(z, 0, maxCoord));
        }
        return null;
    }

    private static JsonArray firstArray(JsonObject root, String... keys) {
        for (String key : keys) {
            JsonElement el = root.get(key);
            if (el != null && el.isJsonArray()) {
                return el.getAsJsonArray();
            }
        }
        return null;
    }

    private static String optString(JsonObject obj, String... keys) {
        String val = optNullableString(obj, keys);
        return val == null ? "" : val;
    }

    private static String optNullableString(JsonObject obj, String... keys) {
        for (String key : keys) {
            JsonElement el = obj.get(key);
            if (el != null && el.isJsonPrimitive() && el.getAsJsonPrimitive().isString()) {
                String s = el.getAsString().trim();
                if (!s.isEmpty()) {
                    return s;
                }
            }
        }
        return null;
    }

    private static Integer readInt(JsonObject obj, String... keys) {
        for (String key : keys) {
            Integer v = asInt(obj.get(key));
            if (v != null) {
                return v;
            }
        }
        return null;
    }

    private static Integer asInt(JsonElement el) {
        if (el == null || !el.isJsonPrimitive() || !el.getAsJsonPrimitive().isNumber()) {
            return null;
        }
        try {
            double d = el.getAsDouble();
            if (!Double.isFinite(d)) {
                return null;
            }
            return (int) Math.round(d);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static boolean readBool(JsonObject obj, String key, boolean fallback) {
        JsonElement el = obj.get(key);
        if (el != null && el.isJsonPrimitive() && el.getAsJsonPrimitive().isBoolean()) {
            return el.getAsBoolean();
        }
        return fallback;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
