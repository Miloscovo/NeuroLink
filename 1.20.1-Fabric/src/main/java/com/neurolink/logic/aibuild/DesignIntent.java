package com.neurolink.logic.aibuild;

import com.google.gson.*;
import java.util.*;

/** Small bilingual vocabulary. Only explicit requirements and local ratings affect the geometric score. */
final class DesignIntent {
    private static final Map<String,String> TERMS=Map.ofEntries(
            Map.entry("modern","现代|modern"),Map.entry("medieval","中世纪|medieval"),
            Map.entry("cyberpunk","赛博|cyberpunk"),Map.entry("fantasy","奇幻|fantasy"),
            Map.entry("japanese","日式|和风|神社|japanese"),Map.entry("chinese","中式|古风|chinese"),
            Map.entry("industrial","工业|industrial"),Map.entry("gothic","哥特|gothic"),
            Map.entry("tavern","酒馆|旅店|tavern|inn\\b"),Map.entry("library","图书馆|藏书|library"),
            Map.entry("kitchen","厨房|kitchen"),Map.entry("forge","铁匠|锻造|forge"),
            Map.entry("bakery","面包|bakery"),Map.entry("chapel","教堂|chapel"),
            Map.entry("village","村庄|村落|village"),Map.entry("tower","高塔|tower"),
            Map.entry("2f","两层|二层|双层|2层|two.storey|two.story"),
            Map.entry("3f","三层|3层|three.storey|three.story"),
            Map.entry("flat","平顶|flat roof"),Map.entry("dome","穹顶|dome"),
            Map.entry("bare","空房|无家具|不要家具|unfurnished"));
    static Set<String> needs(String user) {
        var result=new TreeSet<String>();
        String brief=user.toLowerCase(Locale.ROOT).split("\\n(?:recent layout|suggested seed|revise the selected)",2)[0];
        TERMS.forEach((tag,words)->{
            if (java.util.regex.Pattern.compile(words).matcher(brief).find()) result.add(tag);
        });
        return result;
    }
    static Set<String> features(String recipe) {
        var result=new TreeSet<String>();
        String safe=LocalBlueprint.sanitize(recipe);
        if (safe.isBlank()) return result;
        JsonObject root=JsonParser.parseString(safe).getAsJsonObject();
        result.add(root.has("style") ? root.get("style").getAsString() : "medieval");
        if (root.has("interior") && !root.get("interior").getAsBoolean()) result.add("bare");
        int detached=0;
        for (var element:root.getAsJsonArray("buildings")) {
            var part=element.getAsJsonObject();
            if (!part.has("attachTo")) detached++;
            if (part.has("use")) result.add(part.get("use").getAsString());
            if (part.has("upperUse") && part.has("floors") && part.get("floors").getAsInt()>1)
                result.add(part.get("upperUse").getAsString());
            if (part.has("roof")) result.add(part.get("roof").getAsString());
            if (part.has("floors")) {
                int n=part.get("floors").getAsInt();
                result.add(n+"f");
                if (n>=3) result.add("tower");
            }
        }
        if (detached>=2) result.add("village");
        result.removeIf(tag->!tag.matches("[a-z0-9_]{1,32}"));
        return result;
    }
    static DesignReview rank(DesignReview geometry,String recipe,Set<String> needs,Map<String,Integer> ratings) {
        var tags=features(recipe);
        if (tags.isEmpty()) return geometry;
        var missing=new TreeSet<>(needs);
        missing.removeAll(tags);
        int bonus=tags.stream().mapToInt(t->ratings.getOrDefault(t,0)).sum();
        int score=geometry.score()+Math.max(-6,Math.min(6,bonus))+
                8*(needs.size()-missing.size())-16*missing.size();
        return new DesignReview(score,geometry.writes(),geometry.summary()+", missing requirements="+missing,
                geometry.heights(),geometry.front());
    }

    /** Supplement a solitary house with an optional annex, retaining the unmodified alternative. */
    static String annex(String recipe,Set<String> needs,int variant) {
        String safe=LocalBlueprint.sanitize(recipe);
        if (safe.isEmpty()) return "";
        var root=JsonParser.parseString(safe).getAsJsonObject();
        var parts=root.getAsJsonArray("buildings");
        if (parts.size()!=1) return "";
        var main=parts.get(0).getAsJsonObject();
        String id=main.has("id") ? main.get("id").getAsString() : "main";
        String use=main.has("use") ? main.get("use").getAsString() : "home";
        String secondary=use.equals("tavern") || use.equals("bakery") ? "kitchen" : "library";
        for (String tag:List.of("kitchen","library","forge","tavern","chapel","bakery"))
            if (needs.contains(tag) && !use.equals(tag)) { secondary=tag; break; }
        var wing=new JsonObject();
        wing.addProperty("id",id.equals("wing")?"annex":"wing");
        wing.addProperty("attachTo",id);
        wing.addProperty("anchor","auto");
        wing.addProperty("offset",variant==0?4:0);
        wing.addProperty("width",variant==0?7:9);
        wing.addProperty("depth",9);
        wing.addProperty("floors",variant==0?1:2);
        wing.addProperty("use",secondary);
        if (variant!=0) wing.addProperty("upperUse","study");
        String style=root.has("style")?root.get("style").getAsString():"";
        wing.addProperty("roof",switch (style) {
            case "modern","cyberpunk" -> variant==0?"flat":"shed";
            case "chinese","japanese" -> "curved";
            default -> variant==0?"hip":"mansard";
        });
        parts.add(wing);
        return LocalBlueprint.sanitize(root.toString());
    }

    static String patch(String base,JsonObject edit) {
        if (!edit.has("part") || !edit.has("changes")) return "";
        try {
            var root=JsonParser.parseString(LocalBlueprint.sanitize(base)).getAsJsonObject();
            int index=edit.get("part").getAsBigDecimal().intValueExact();
            var target=root.getAsJsonArray("buildings").get(index).getAsJsonObject();
            for (var field:edit.getAsJsonObject("changes").entrySet())
                if (Set.of("roof","use","upperUse","width","depth","floors","offset").contains(field.getKey()))
                    target.add(field.getKey(),field.getValue());
            return LocalBlueprint.sanitize(root.toString());
        } catch (RuntimeException malformed) { return ""; }
    }
}
