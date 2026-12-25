package com.neurolink.logic;

import com.neurolink.NeuroLinkMod;
import com.neurolink.logic.DatapackProjectionProfile.CustomProfileEntry;
import com.neurolink.logic.DatapackProjectionProfile.ParseResult;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.server.packs.resources.ResourceManager;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Loads custom projection profile JSON definitions from
 * {@code data/<namespace>/neurolink/projection_profiles/*.json} on server data pack reloads.
 */
public final class ProjectionProfileReloader implements ResourceManagerReloadListener {
    public static final ResourceLocation RELOADER_ID = new ResourceLocation(NeuroLinkMod.MOD_ID, "projection_profiles");
    public static final String RESOURCE_DIRECTORY = "neurolink/projection_profiles";

    @Override
    public void onResourceManagerReload(ResourceManager manager) {
        Map<String, CustomProfileEntry> loaded = new LinkedHashMap<>();
        int errorCount = 0;

        Map<ResourceLocation, List<Resource>> grouped = manager.listResourceStacks(
                RESOURCE_DIRECTORY,
                id -> id.getPath().endsWith(".json")
        );

        for (Map.Entry<ResourceLocation, List<Resource>> fileEntry : grouped.entrySet()) {
            ResourceLocation fileId = fileEntry.getKey();
            for (Resource resource : fileEntry.getValue()) {
                try (InputStream stream = resource.open()) {
                    String raw = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
                    String sourceLabel = fileId + " (" + resource.sourcePackId() + ")";
                    ParseResult result = DatapackProjectionProfile.parseJson(sourceLabel, raw);
                    for (String warning : result.warnings()) {
                        NeuroLinkMod.LOGGER.warn("Projection profile warning: {}", warning);
                    }
                    if (!result.success() || result.entry() == null) {
                        errorCount++;
                        NeuroLinkMod.LOGGER.error("Failed to load projection profile: {}", result.error());
                        continue;
                    }
                    CustomProfileEntry entry = result.entry();
                    if (!entry.entityType().startsWith("minecraft:")
                            && ProjectionMobRegistry.findBuiltInIdForEntityKey(entry.entityType()).isEmpty()
                            && entry.parseRequiredChip() == null) {
                        NeuroLinkMod.LOGGER.warn(
                                "Skipping projection profile '{}' from {}: missing required 'requiredChip' for non-builtin entity.",
                                entry.entityType(), sourceLabel
                        );
                        continue;
                    }
                    loaded.put(entry.entityType(), entry);
                } catch (Exception ex) {
                    errorCount++;
                    NeuroLinkMod.LOGGER.error("Failed to read projection profile {}: {}", fileId, ex.getMessage());
                }
            }
        }

        ProjectionMobRegistry.setDatapackProfiles(loaded);
        if (!loaded.isEmpty() || errorCount > 0) {
            NeuroLinkMod.LOGGER.info(
                    "Loaded {} datapack projection profile(s) ({} error(s)).",
                    loaded.size(), errorCount
            );
        }
    }
}
