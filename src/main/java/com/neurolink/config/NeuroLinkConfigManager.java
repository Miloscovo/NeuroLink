package com.neurolink.config;

import com.neurolink.NeuroLinkMod;
import net.fabricmc.loader.api.FabricLoader;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Loads, validates, saves, and synchronizes {@link NeuroLinkConfig} backed by {@code config/neurolink.json}.
 * Safe to inspect in offline unit tests without FabricLoader bootstrapped (defaults cleanly until loaded).
 */
public final class NeuroLinkConfigManager {
    public static final String CONFIG_FILE_NAME = "neurolink.json";

    private static volatile NeuroLinkConfig localConfig = NeuroLinkConfig.DEFAULTS;
    private static volatile NeuroLinkConfig.@Nullable ServerSyncSnapshot serverSyncedGameplay = null;

    private NeuroLinkConfigManager() {
    }

    public static NeuroLinkConfig getLocal() {
        return localConfig;
    }

    public static NeuroLinkConfig getActive() {
        NeuroLinkConfig local = localConfig;
        NeuroLinkConfig.ServerSyncSnapshot synced = serverSyncedGameplay;
        return synced != null ? local.withServerSync(synced) : local;
    }

    public static boolean hasServerSync() {
        return serverSyncedGameplay != null;
    }

    public static void applyServerSync(NeuroLinkConfig.@Nullable ServerSyncSnapshot snapshot) {
        serverSyncedGameplay = snapshot;
    }

    public static void clearServerSync() {
        serverSyncedGameplay = null;
    }

    public static Path getDefaultConfigPath() {
        return FabricLoader.getInstance().getConfigDir().resolve(CONFIG_FILE_NAME);
    }

    public static synchronized NeuroLinkConfig loadLocal() {
        NeuroLinkConfig loaded = loadOrCreate(getDefaultConfigPath());
        localConfig = loaded;
        if (serverSyncedGameplay != null) {
            // Preserve active server gameplay override on client; only integrated/server reload updates server sync via packet.
        }
        return loaded;
    }

    public static synchronized NeuroLinkConfig saveLocal(NeuroLinkConfig updated) {
        NeuroLinkConfig sanitized = updated != null ? updated : NeuroLinkConfig.DEFAULTS;
        saveToPath(getDefaultConfigPath(), sanitized);
        localConfig = sanitized;
        return sanitized;
    }

    /**
     * Updates both local disk config and active gameplay snapshot (used on client-only edits when
     * in a multiplayer session, or full save in main menu / singleplayer).
     */
    public static synchronized NeuroLinkConfig saveClientOnly(NeuroLinkConfig.ClientConfig updatedClient) {
        NeuroLinkConfig currentLocal = localConfig;
        NeuroLinkConfig nextLocal = new NeuroLinkConfig(
                currentLocal.interfaces(),
                currentLocal.energy(),
                currentLocal.overload(),
                currentLocal.abilities(),
                updatedClient,
                currentLocal.aiBuilder()
        );
        return saveLocal(nextLocal);
    }

    public static NeuroLinkConfig loadOrCreate(Path path) {
        if (path == null) {
            return NeuroLinkConfig.DEFAULTS;
        }
        if (!Files.exists(path)) {
            NeuroLinkConfig defaults = NeuroLinkConfig.DEFAULTS;
            saveToPath(path, defaults);
            return defaults;
        }
        try {
            String raw = Files.readString(path, StandardCharsets.UTF_8);
            NeuroLinkConfig.ParseResult parsed = NeuroLinkConfig.parseJson(raw);
            for (String warning : parsed.warnings()) {
                NeuroLinkMod.LOGGER.warn("[Config] {}", warning);
            }
            if (parsed.modified()) {
                saveToPath(path, parsed.config());
            }
            return parsed.config();
        } catch (IOException ex) {
            NeuroLinkMod.LOGGER.warn("Failed to read config file {}, using defaults: {}", path, ex.getMessage());
            return NeuroLinkConfig.DEFAULTS;
        }
    }

    public static void saveToPath(Path path, NeuroLinkConfig config) {
        if (path == null || config == null) {
            return;
        }
        try {
            Path parent = path.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            String json = config.toJson();
            Path tmp = path.resolveSibling(path.getFileName() + ".tmp");
            Files.writeString(tmp, json, StandardCharsets.UTF_8);
            try {
                Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException atomicEx) {
                Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException ex) {
            NeuroLinkMod.LOGGER.warn("Failed to write config file {}: {}", path, ex.getMessage());
        }
    }

    /**
     * Test/reset helper to restore in-memory state cleanly without touching filesystem.
     */
    public static void setActiveForTesting(@Nullable NeuroLinkConfig config) {
        localConfig = config != null ? config : NeuroLinkConfig.DEFAULTS;
        serverSyncedGameplay = null;
    }
}
