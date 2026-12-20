package com.neurolink.logic.aibuild;

/**
 * Builds concise, architecture-aware system and user prompts for OpenAI-compatible models
 * targeting NeuroLink's extended voxel primitive DSL, with optional {@code layout} planning
 * and a compact few-shot cottage example for strong silhouettes without extra API latency.
 */
public final class AiBuildPrompts {
    private AiBuildPrompts() {
    }

    public static String buildSystemPrompt(AiBuildMode mode, int maxBuildSize, int maxPrimitives) {
        int maxCoord = Math.max(0, maxBuildSize - 1);
        StringBuilder sb = new StringBuilder();
        sb.append("You are a master Minecraft 1.20.1 voxel architect.\n");
        sb.append("Output ONLY a valid JSON object matching this exact schema (no prose, no extra keys):\n");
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
        sb.append("- Prefer 16-45 high-craft primitives (compact minified JSON on one line when possible).\n\n");
        sb.append("Minecraft architectural quality rules:\n");
        sb.append("- Layering & Depth: avoid flat boxes! Build a stone/cobble foundation (y=0), recessed walls inside protruding corner log/stone pillars, framed windows with glass_pane + slab sills, and a pitched gable_roof (overhang:true) or cone/dome roof extending past walls.\n");
        sb.append("- Palette Discipline: pick 1 structural stone, 1 primary wall material, 1 contrasting roof/trim wood, 1 glass, and lantern/glowstone lighting.\n");
        sb.append("- Entry & Symmetry: use \"door\" centered on the main facade with a small porch/step, flanked by symmetric window_row openings, chimney or dormers, and warm lanterns beside the door.\n");
        sb.append("- Floor & Door Alignment: NEVER stack a hollow_box \"floor\" at y=1 on top of a y=0 foundation! Keep foundation and interior floor on the SAME plane (y=0), start walls at y=1, and place \"door\" at y=1 so both sides of y=1..2 remain open walkable air.\n");
        sb.append("- Good blocks: stone_bricks, mossy_stone_bricks, cobblestone, deepslate_bricks, deepslate_tile_stairs, polished_andesite, oak_planks, spruce_planks, dark_oak_planks, stripped_spruce_log, stripped_oak_log, glass_pane, tinted_glass, spruce_stairs, oak_stairs, spruce_slab, lantern, sea_lantern, bricks, smooth_quartz, terracotta, cut_copper, iron_bars, spruce_fence, spruce_trapdoor, spruce_door.\n");

        if (mode == AiBuildMode.REMODEL) {
            sb.append("\nMODE: PARTIAL REMODEL\n");
            sb.append("- Study the ASCII top-down plan and N/S/W/E facade profiles in the user message to locate walls, windows (W), doors (D), stairs (S), and lights (L).\n");
            sb.append("- Emit ONLY incremental primitives (prefer replace, clear, door, window_row, gable_roof, fill, place).\n");
            sb.append("- Do NOT clear or wipe the entire building unless explicitly asked.\n");
        } else {
            sb.append("\nMODE: BUILD FROM SCRATCH\n");
            sb.append("- Ground structures firmly at y=0, keep roofs/overhangs inside [0,").append(maxCoord).append("].\n");
            sb.append("- Compact example (small spruce cottage):\n");
            sb.append("{\"layout\":{\"style\":\"spruce cottage\",\"footprint\":\"9x9\",\"palette\":[\"stone_bricks\",\"spruce_planks\",\"stripped_spruce_log\",\"deepslate_tile_stairs\",\"glass_pane\"],\"notes\":\"single y0 foundation+oak floor, walls y1-4, gable overhang roof y5-8, south door y1-2\"},\"summary\":\"Cozy spruce cottage with stone base, overhanging roof, porch, and chimney\",\"primitives\":[{\"type\":\"fill\",\"from\":[2,0,2],\"to\":[10,0,10],\"block\":\"minecraft:stone_bricks\"},{\"type\":\"fill\",\"from\":[4,0,4],\"to\":[8,0,8],\"block\":\"minecraft:oak_planks\"},{\"type\":\"hollow_box\",\"from\":[3,1,3],\"to\":[9,4,9],\"wall\":\"minecraft:spruce_planks\"},{\"type\":\"pillars\",\"from\":[3,1,3],\"to\":[9,4,9],\"block\":\"minecraft:stripped_spruce_log\"},{\"type\":\"door\",\"pos\":[6,1,9],\"facing\":\"south\",\"block\":\"minecraft:spruce_door\"},{\"type\":\"fill\",\"from\":[5,0,10],\"to\":[7,0,11],\"block\":\"minecraft:cobblestone\"},{\"type\":\"place\",\"pos\":[5,2,10],\"block\":\"minecraft:lantern\"},{\"type\":\"place\",\"pos\":[7,2,10],\"block\":\"minecraft:lantern\"},{\"type\":\"window_row\",\"from\":[4,2,3],\"to\":[8,3,3],\"step\":2,\"block\":\"minecraft:glass_pane\",\"sill\":\"minecraft:spruce_slab\"},{\"type\":\"window_row\",\"from\":[3,2,4],\"to\":[3,3,8],\"step\":2,\"block\":\"minecraft:glass_pane\",\"sill\":\"minecraft:spruce_slab\"},{\"type\":\"window_row\",\"from\":[9,2,4],\"to\":[9,3,8],\"step\":2,\"block\":\"minecraft:glass_pane\",\"sill\":\"minecraft:spruce_slab\"},{\"type\":\"gable_roof\",\"from\":[2,5,2],\"to\":[10,9,10],\"axis\":\"x\",\"overhang\":true,\"stairBlock\":\"minecraft:deepslate_tile_stairs\",\"fillBlock\":\"minecraft:spruce_planks\"},{\"type\":\"fill\",\"from\":[8,5,4],\"to\":[8,9,4],\"block\":\"minecraft:bricks\"},{\"type\":\"place\",\"pos\":[6,4,6],\"block\":\"minecraft:lantern[hanging=true]\"}]}\n");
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
