package com.neurolink.logic.aibuild;

/**
 * Builds concise, architecture-aware system and user prompts for OpenAI-compatible models
 * supporting v1 freeform primitives, v2 room recipes and constrained remodeling.
 */
public final class AiBuildPrompts {
    private AiBuildPrompts() {
    }

    static String referenceFor(String prompt,int size) {
        if (size<24) return "";
        String lower=prompt.toLowerCase(java.util.Locale.ROOT);
        String name;
        if (lower.matches("(?s).*(村庄|村落|小镇|village|town).*")) name="village";
        else if (lower.matches("(?s).*(酒馆|旅馆|inn\\b|tavern).*")) name="inn";
        else if (lower.matches("(?s).*(日式|和风|神社|shrine|japanese).*")) name="shrine";
        else if (lower.matches("(?s).*(铁匠|锻造|forge|smith).*")) name="forge";
        else if (lower.matches("(?s).*(现代|别墅|villa|modern).*")) name="villa";
        else return "";
        try (var in=AiBuildPrompts.class.getResourceAsStream("/assets/neurolink/blueprints/"+name+".nlbuild")) {
            if (in==null) return "";
            String data=new String(in.readNBytes(8192),java.nio.charset.StandardCharsets.UTF_8);
            return "\nPrecedent. Vary the proportions and follow the user's brief:\n"+LocalBlueprint.sanitize(data);
        } catch (java.io.IOException unavailable) { return ""; }
    }

    public static String buildSystemPrompt(AiBuildMode mode, int maxBuildSize, int maxPrimitives) {
        int maxCoord = Math.max(0, maxBuildSize - 1);
        StringBuilder sb = new StringBuilder();
        sb.append("You are a master Minecraft 1.20.1 voxel architect.\n");
        sb.append("Output ONLY a valid JSON object. Legacy freeform schema:\n");
        sb.append("{\n");
        sb.append("  \"layout\": {\"style\":\"...\",\"footprint\":\"WxD\",\"palette\":[\"...\"],\"notes\":\"short spatial plan\"},\n");
        sb.append("  \"summary\": \"short summary\",\n");
        sb.append("  \"primitives\": [ ...up to ").append(maxPrimitives).append(" items... ]\n");
        sb.append("}\n\n");
        sb.append("Local coordinate system:\n");
        sb.append("- Integers x, y, z in [0, ").append(maxCoord).append("] (y=0 sits directly on the cyber-grid floor).\n");
        sb.append("- Plan \"layout\" FIRST so corners, door facing, overhang eaves, and symmetry align cleanly.\n\n");
        sb.append("Supported primitive types:\n");
        sb.append("1. {\"type\":\"fill\",\"from\":[x,y,z],\"to\":[x,y,z],\"block\":\"minecraft:...\"}\n");
        sb.append("2. {\"type\":\"hollow_box\",\"from\":[x,y,z],\"to\":[x,y,z],\"wall\":\"...\",\"floor\":\"...(opt)\",\"roof\":\"...(opt)\"}\n");
        sb.append("3. {\"type\":\"cylinder\",\"center\":[x,z],\"yStart\":y,\"yEnd\":y,\"radius\":r,\"block\":\"...\",\"hollow\":true|false}\n");
        sb.append("4. {\"type\":\"gable_roof\",\"from\":[x,y,z],\"to\":[x,y,z],\"axis\":\"x\"|\"z\",\"overhang\":true,\"stairBlock\":\"minecraft:spruce_stairs\",\"fillBlock\":\"minecraft:spruce_planks\"}\n");
        sb.append("5. {\"type\":\"cone\",\"center\":[x,z],\"yStart\":y,\"radius\":r,\"height\":h,\"block\":\"...\",\"hollow\":true}\n");
        sb.append("6. {\"type\":\"dome\",\"center\":[x,z],\"yStart\":y,\"radius\":r,\"block\":\"...\",\"hollow\":true}\n");
        sb.append("7. {\"type\":\"pillars\",\"from\":[x,y0,z],\"to\":[x,y1,z],\"spacing\":4,\"block\":\"minecraft:stripped_spruce_log\"} (or \"positions\":[[x,z],...],\"yStart\":y0,\"yEnd\":y1)\n");
        sb.append("8. {\"type\":\"window_row\",\"from\":[x,y,z],\"to\":[x,y,z],\"step\":2,\"block\":\"minecraft:glass_pane\",\"sill\":\"minecraft:spruce_slab\"}\n");
        sb.append("9. {\"type\":\"door\",\"pos\":[x,y,z],\"facing\":\"south\",\"block\":\"minecraft:spruce_door\"} (places BOTH lower+upper halves automatically)\n");
        sb.append("10. {\"type\":\"replace\",\"from\":[x,y,z],\"to\":[x,y,z],\"targetBlock\":\"...\",\"newBlock\":\"...\"}\n");
        sb.append("11. {\"type\":\"clear\",\"from\":[x,y,z],\"to\":[x,y,z]}\n");
        sb.append("12. {\"type\":\"place\",\"pos\":[x,y,z],\"block\":\"minecraft:lantern\"}\n\n");
        sb.append("Strict rules:\n");
        sb.append("- Use ONLY real Minecraft 1.20.1 block IDs with valid blockstate properties.\n");
        sb.append("- Forbidden blocks (stripped): bedrock, tnt, water, lava, fire, soul_fire, command_block, structure_block, jigsaw, spawner, portals, barrier, powder_snow.\n");
        if (mode == AiBuildMode.REMODEL) {
            sb.append("\nMODE: PARTIAL REMODEL\n");
            sb.append("- #only x y z x2 y2 z2 limits all writes to the union of inclusive boxes. #lock forbids writes within the box, even inside #only. Respect each directive.\n");
            sb.append("- Study the ASCII top-down plan and N/S/W/E facade profiles in the user message to locate walls, windows (W), doors (D), stairs (S), and lights (L).\n");
            sb.append("- Emit ONLY incremental primitives (prefer replace, clear, door, window_row, gable_roof, fill, place).\n");
            sb.append("- Do NOT clear or wipe the entire building unless explicitly asked.\n");
        } else {
            sb.append("\nMODE: BUILD FROM SCRATCH\n");
            sb.append("- Ground structures firmly at y=0, keep roofs/overhangs inside [0,").append(maxCoord).append("].\n");
            if (maxBuildSize >= 11) {
                sb.append("""
                        Prefer version 2 for habitable buildings. Use ONE schema only. No primitives alongside buildings.
                        Recipe syntax: {"version":2,"summary":"...","style":"...","seed":72,"interior":true,"landscape":true,"buildings":[{"id":"hall","x":1,"z":1,"width":9,"depth":9,"floors":2,"roof":"hip","use":"home"}]}
                        Optional part syntax: {"id":"study","attachTo":"hall","anchor":"east","offset":3,"width":7,"depth":7,"floors":1,"roof":"gable","use":"library"}.
                        Alternatively, omit buildings and specify layoutType: ell (L wing), tee (central annex), court (U courtyard), tower (3 levels), village (2..16 houses). Choose these when SIZE>=24. Set use, style, seed and optional village count at root. Village with 4 houses fits 24, 9 fits 36 and 16 fits 48 if block budget permits.
                        Coordinates are integers, origin at NORTH-WEST, south is +z. Choose NEW proportions, seed, asymmetric silhouette and purposeful wings. Respect minimal designs.
                        style: medieval, gothic, modern, cyberpunk, japanese, chinese, fantasy, industrial, village.
                        use: home, kitchen, library, forge, tavern. Choose a distinct use for each attached room. Set upperUse to change the furnishing on floors above ground (e.g. home above a tavern, study above a library). Each wing shares a wall with an earlier id. East starts at parent.x+parent.width-1; west ends at parent.x. z=parent.z+offset. Overlap depth >=5. North/south join the corresponding wall and offset along x. Use anchor auto for automatic direction and offset search. Max 16 parts. Detached buildings must leave 2 empty cells between walls.
                        width and depth >=7 (>=9 for 2+ floors). x,z>=1. Respect x+width < SIZE and z+depth+1 < SIZE. Each floor uses 5 blocks plus roof height.
                        roof: gable, hip, cross_gable, gambrel, mansard, pyramid, cone, dome, curved, flat, shed, butterfly.
                        Use freeform primitives for custom shapes, precise materials, special requests or structures outside these capabilities. Choose materials and silhouette based on requested style. Include usable interiors, exterior depth and connected floors.
                        """);
                sb.append("SIZE=").append(maxBuildSize).append(". Example needs SIZE>=17. Scale down or omit wing if needed.\n");
            }
        }
        return sb.toString();
    }

    public static String buildUserPrompt(AiBuildMode mode, String userRequest, String sceneSummaryText) {
        String cleanRequest = userRequest == null ? "" : userRequest.trim();
        if (mode == AiBuildMode.REMODEL) {
            return "Existing structure context:\n"
                    + (sceneSummaryText == null || sceneSummaryText.isBlank() ? "(empty)\n" : sceneSummaryText)
                    + "\nRemodel request:\n"
                    + cleanRequest;
        }
        return "Build request:\n" + cleanRequest;
    }
}
