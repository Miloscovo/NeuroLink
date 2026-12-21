package com.neurolink.logic.aibuild;

import com.google.gson.*;
import java.util.Set;
import java.util.List;

/** Portable .nlbuild v2 recipe. Only named data fields are shareable, never prompts or transport metadata. */
public final class LocalBlueprint {
    public static final int MAX_LENGTH=8192;
    private static final Set<String> ROOT=Set.of("style","seed","interior","landscape","project");
    private static final Set<String> PART=Set.of("id","x","z","width","depth","floors","roof","use","upperUse","anchor","attachTo","offset");

    private static JsonObject pick(JsonObject source,Set<String> keys) {
        JsonObject result=new JsonObject();
        for (String key:keys) {
            JsonElement v=source.get(key);
            if (v==null) continue;
            if (!v.isJsonPrimitive() || v.getAsString().length()>48) throw new IllegalArgumentException();
            result.add(key,v);
        }
        return result;
    }

    static boolean isLayout(String json) {
        var root=JsonParser.parseString(json);
        return root.isJsonObject() && (root.getAsJsonObject().has("buildings") || root.getAsJsonObject().has("layoutType"));
    }

    // Input is already parsed and normalized by DesignSession.candidates.
    static String withProjectMode(String json,boolean project) {
        if (!isLayout(json)) return json;
        var root=JsonParser.parseString(json).getAsJsonObject();
        if (project) root.addProperty("project",true);
        else root.remove("project");
        return root.toString();
    }

    /** Apply only the matching room's attributes. Never trust generated ids or move unrelated rooms. */
    static String mergePart(String original,String response,int index) {
        try {
            var base=JsonParser.parseString(sanitize(original)).getAsJsonObject();
            var part=base.getAsJsonArray("buildings").get(index).getAsJsonObject();
            var parts=JsonParser.parseString(sanitize(response)).getAsJsonObject().getAsJsonArray("buildings");
            for (int i=0;i<parts.size();i++) {
                var candidate=parts.get(i).getAsJsonObject();
                if (part.has("id") ? !part.get("id").equals(candidate.get("id")) : index!=i) continue;
                for (String key:List.of("roof","use","upperUse","floors","width","depth","offset"))
                    if (candidate.has(key)) part.add(key,candidate.get(key));
                return sanitize(base.toString());
            }
        } catch (RuntimeException invalid) { return ""; }
        return "";
    }

    public static String sanitize(String raw) {
        if (raw==null || raw.length()>MAX_LENGTH) return "";
        try {
            JsonObject root=SiteLayouts.expand(JsonParser.parseString(raw).getAsJsonObject(),128);
            if (root.has("version") && root.get("version").getAsInt()!=2) return "";
            JsonObject result=pick(root,ROOT);
            result.addProperty("version",2);
            JsonArray parts=new JsonArray();
            for (var part:root.getAsJsonArray("buildings")) {
                if (parts.size()>=64) return "";
                parts.add(pick(part.getAsJsonObject(),PART));
            }
            if (parts.isEmpty()) return "";
            result.add("buildings",parts);
            String json=result.toString();
            return json.length()<=MAX_LENGTH ? json : "";
        } catch (RuntimeException malformed) { return ""; }
    }
}
