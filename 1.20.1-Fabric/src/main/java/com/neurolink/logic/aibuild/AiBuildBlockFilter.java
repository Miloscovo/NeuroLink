package com.neurolink.logic.aibuild;

import com.neurolink.logic.VirtualSpaceInteractionRules;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.registry.Registries;
import net.minecraft.state.StateManager;
import net.minecraft.state.property.Property;
import net.minecraft.util.Identifier;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Parses and validates block state syntax (e.g. {@code minecraft:oak_stairs[facing=north,half=bottom]})
 * while enforcing Neural Network Space anti-grief blacklists (reusing {@link VirtualSpaceInteractionRules}
 * plus blocking fluid sources and fire).
 */
public final class AiBuildBlockFilter {
    private static final Set<String> EXTRA_BLACKLISTED_IDS = Set.of(
            "minecraft:water",
            "minecraft:flowing_water",
            "minecraft:lava",
            "minecraft:flowing_lava",
            "minecraft:fire",
            "minecraft:soul_fire",
            "minecraft:powder_snow",
            "minecraft:bubble_column"
    );

    public record BlockSpec(String blockId, Map<String, String> properties) {
        public BlockSpec {
            blockId = blockId == null ? "" : blockId;
            properties = properties == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(properties));
        }

        public String withMergedProperties(Map<String, String> overrides) {
            if (overrides == null || overrides.isEmpty()) {
                return toStateString();
            }
            java.util.TreeMap<String, String> merged = new java.util.TreeMap<>(properties);
            merged.putAll(overrides);
            return formatStateString(blockId, merged);
        }

        public String toStateString() {
            return formatStateString(blockId, properties);
        }
    }

    private AiBuildBlockFilter() {
    }

    public static String normalizeBlockId(String rawId) {
        if (rawId == null) {
            return "";
        }
        String trimmed = rawId.trim().toLowerCase(Locale.ROOT);
        if (trimmed.isEmpty()) {
            return "";
        }
        return trimmed.contains(":") ? trimmed : "minecraft:" + trimmed;
    }

    public static BlockSpec parseBlockSpec(String rawSpec) {
        if (rawSpec == null) {
            return null;
        }
        String trimmed = rawSpec.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        int bracketStart = trimmed.indexOf('[');
        if (bracketStart < 0) {
            String normalized = normalizeBlockId(trimmed);
            return Identifier.tryParse(normalized) != null ? new BlockSpec(normalized, Map.of()) : null;
        }
        int bracketEnd = trimmed.lastIndexOf(']');
        if (bracketEnd <= bracketStart) {
            return null;
        }
        String rawId = normalizeBlockId(trimmed.substring(0, bracketStart));
        if (Identifier.tryParse(rawId) == null) {
            return null;
        }
        String propBody = trimmed.substring(bracketStart + 1, bracketEnd).trim();
        LinkedHashMap<String, String> props = new LinkedHashMap<>();
        if (!propBody.isEmpty()) {
            String[] pairs = propBody.split(",");
            for (String pair : pairs) {
                String p = pair.trim();
                if (p.isEmpty()) {
                    continue;
                }
                int eq = p.indexOf('=');
                if (eq <= 0 || eq >= p.length() - 1) {
                    return null;
                }
                String k = p.substring(0, eq).trim().toLowerCase(Locale.ROOT);
                String v = p.substring(eq + 1).trim().toLowerCase(Locale.ROOT);
                if (k.isEmpty() || v.isEmpty()) {
                    return null;
                }
                props.put(k, v);
            }
        }
        return new BlockSpec(rawId, props);
    }

    public static boolean isBlacklistedBlockId(String rawId) {
        String normalized = normalizeBlockId(rawId);
        if (normalized.isEmpty()) {
            return true;
        }
        Identifier id = Identifier.tryParse(normalized);
        if (id == null) {
            return true;
        }
        return VirtualSpaceInteractionRules.isDisallowedPlacementBlockId(id)
                || EXTRA_BLACKLISTED_IDS.contains(id.toString());
    }

    public static boolean isAirId(String rawId) {
        String normalized = normalizeBlockId(rawId);
        return normalized.equals("minecraft:air")
                || normalized.equals("minecraft:cave_air")
                || normalized.equals("minecraft:void_air");
    }

    /**
     * Resolves a raw block spec against Minecraft's {@link Registries#BLOCK}, strictly rejecting
     * unknown blocks, blacklisted IDs, and invalid state property names/values.
     */
    public static BlockState resolveMinecraftBlockState(String rawSpec) {
        BlockSpec spec = parseBlockSpec(rawSpec);
        if (spec == null) {
            return null;
        }
        if (isAirId(spec.blockId())) {
            return Blocks.AIR.getDefaultState();
        }
        if (isBlacklistedBlockId(spec.blockId())) {
            return null;
        }
        Identifier id = Identifier.tryParse(spec.blockId());
        if (id == null || !Registries.BLOCK.containsId(id)) {
            return null;
        }
        Block block = Registries.BLOCK.get(id);
        if (block == Blocks.AIR) {
            return null;
        }
        BlockState state = block.getDefaultState();
        if (spec.properties().isEmpty()) {
            return state;
        }
        StateManager<Block, BlockState> sm = block.getStateManager();
        for (Map.Entry<String, String> entry : spec.properties().entrySet()) {
            Property<?> property = sm.getProperty(entry.getKey());
            if (property == null) {
                return null;
            }
            BlockState updated = applyPropertyValue(state, property, entry.getValue());
            if (updated == null) {
                return null;
            }
            state = updated;
        }
        return state;
    }

    public static Set<String> allowedIds(String configured) {
        Set<String> result=new java.util.TreeSet<>();
        for (String entry:configured.split("[,\\s]+")) {
            if (entry.length()>128 || result.size()>=128 || !entry.contains(":")) continue;
            var id=Identifier.tryParse(entry);
            if (id!=null && !id.getNamespace().equals("minecraft") && !isBlacklistedBlockId(entry)) result.add(entry);
        }
        return java.util.Collections.unmodifiableSet(result);
    }

    public static AiBuildRasterizer.BlockValidator<BlockState> minecraftValidator() {
        var allowed=allowedIds(com.neurolink.config.NeuroLinkConfigManager.getLocal().aiBuilder().allowedModBlocks());
        return new AiBuildRasterizer.BlockValidator<>() {
            @Override
            public BlockState resolve(String rawSpec) {
                var spec=parseBlockSpec(rawSpec);
                if (spec==null) return null;
                boolean external=!spec.blockId().startsWith("minecraft:");
                if (external && !allowed.contains(spec.blockId())) return null;
                var state=resolveMinecraftBlockState(rawSpec);
                return external && state!=null && state.hasBlockEntity() ? null : state;
            }

            @Override
            public BlockState air() {
                return Blocks.AIR.getDefaultState();
            }

            @Override
            public boolean isAir(BlockState state) {
                return state == null || state.isAir();
            }

            @Override
            public String idOf(BlockState state) {
                if (state == null) {
                    return "minecraft:air";
                }
                return Registries.BLOCK.getId(state.getBlock()).toString();
            }

            @Override
            public boolean matchesBlockId(BlockState existing, String targetSpec) {
                if (existing == null || targetSpec == null) {
                    return false;
                }
                BlockSpec spec = parseBlockSpec(targetSpec);
                if (spec == null) {
                    return false;
                }
                String existingId = Registries.BLOCK.getId(existing.getBlock()).toString();
                if (!existingId.equals(spec.blockId())) {
                    return false;
                }
                if (spec.properties().isEmpty()) {
                    return true;
                }
                StateManager<Block, BlockState> sm = existing.getBlock().getStateManager();
                for (Map.Entry<String, String> entry : spec.properties().entrySet()) {
                    Property<?> prop = sm.getProperty(entry.getKey());
                    if (prop == null) {
                        return false;
                    }
                    if (!propertyValueMatches(existing, prop, entry.getValue())) {
                        return false;
                    }
                }
                return true;
            }
        };
    }

    private static <T extends Comparable<T>> BlockState applyPropertyValue(
            BlockState state,
            Property<T> property,
            String rawValue
    ) {
        Optional<T> parsed = property.parse(rawValue);
        return parsed.map(t -> state.with(property, t)).orElse(null);
    }

    private static <T extends Comparable<T>> boolean propertyValueMatches(
            BlockState state,
            Property<T> property,
            String rawValue
    ) {
        Optional<T> parsed = property.parse(rawValue);
        return parsed.isPresent() && state.get(property).equals(parsed.get());
    }

    private static String formatStateString(String blockId, Map<String, String> properties) {
        if (properties == null || properties.isEmpty()) {
            return blockId;
        }
        StringBuilder sb = new StringBuilder(blockId).append('[');
        boolean first = true;
        for (Map.Entry<String, String> e : properties.entrySet()) {
            if (!first) {
                sb.append(',');
            }
            first = false;
            sb.append(e.getKey()).append('=').append(e.getValue());
        }
        return sb.append(']').toString();
    }
}
