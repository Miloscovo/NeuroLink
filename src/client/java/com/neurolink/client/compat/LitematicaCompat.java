package com.neurolink.client.compat;

import com.neurolink.NeuroLinkMod;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Path;

/**
 * Zero-strong-dependency reflection bridge for optional Litematica (1.20.1 pre-rewrite) integration.
 * Never imports {@code fi.dy.masa.*} classes directly so NeuroLink runs cleanly without Litematica or MaLiLib.
 */
public final class LitematicaCompat {
    private static final String MOD_ID = "litematica";
    private static final boolean LOADED = FabricLoader.getInstance().isModLoaded(MOD_ID);

    private static volatile boolean toolProbeDone = false;
    private static @Nullable Method hasToolItemMethod;
    private static @Nullable Method getToolItemMethod;
    private static @Nullable Object toolItemEnabledConfig;
    private static @Nullable Method configGetBooleanMethod;
    private static boolean loggedDirFailure = false;
    private static boolean loggedLoadFailure = false;
    private static boolean loggedToolFailure = false;

    private LitematicaCompat() {
    }

    public static boolean isLoaded() {
        return LOADED;
    }

    /**
     * Resolves Litematica's configured schematics root directory when loaded,
     * falling back to {@code <runDirectory>/schematics}.
     */
    public static Path resolveSchematicsBaseDirectory(@Nullable MinecraftClient client) {
        if (LOADED) {
            try {
                Class<?> dataManager = Class.forName("fi.dy.masa.litematica.data.DataManager");
                Method getter = dataManager.getMethod("getSchematicsBaseDirectory");
                Object result = getter.invoke(null);
                if (result instanceof File f) {
                    return f.toPath().toAbsolutePath().normalize();
                }
                if (result instanceof Path p) {
                    return p.toAbsolutePath().normalize();
                }
            } catch (Throwable t) {
                if (!loggedDirFailure) {
                    loggedDirFailure = true;
                    NeuroLinkMod.LOGGER.warn("Falling back to default schematics directory (Litematica reflection failed): {}",
                            t.toString());
                }
            }
        }
        Path runDir = (client != null && client.runDirectory != null)
                ? client.runDirectory.toPath()
                : Path.of(".");
        return runDir.resolve("schematics").toAbsolutePath().normalize();
    }

    /**
     * Registers an exported {@code .litematic} file in Litematica's {@code SchematicHolder} loaded list
     * without spawning an overlay placement inside Virtual Space.
     */
    public static boolean loadSchematicIntoHolder(Path schematicPath) {
        if (!LOADED || schematicPath == null) {
            return false;
        }
        try {
            File file = schematicPath.toAbsolutePath().normalize().toFile();
            File parentDir = file.getParentFile();
            String fileName = file.getName();

            Class<?> schematicClass = Class.forName("fi.dy.masa.litematica.schematic.LitematicaSchematic");
            Object schematic = invokeCreateFromFile(schematicClass, parentDir, file.toPath(), fileName);

            Class<?> holderClass = Class.forName("fi.dy.masa.litematica.world.SchematicHolder");
            Object holder = holderClass.getMethod("getInstance").invoke(null);

            if (schematic != null) {
                tryRemoveMatchingLoadedSchematic(holderClass, holder, schematicClass, file);
                try {
                    Method add2 = holderClass.getMethod("addSchematic", schematicClass, boolean.class);
                    add2.invoke(holder, schematic, true);
                    return true;
                } catch (NoSuchMethodException ignored) {
                    Method add1 = holderClass.getMethod("addSchematic", schematicClass);
                    add1.invoke(holder, schematic);
                    return true;
                }
            }

            // Fallback: SchematicHolder#getOrLoad(File)
            try {
                Method getOrLoad = holderClass.getMethod("getOrLoad", File.class);
                return getOrLoad.invoke(holder, file) != null;
            } catch (NoSuchMethodException ignored) {
                return false;
            }
        } catch (Throwable t) {
            if (!loggedLoadFailure) {
                loggedLoadFailure = true;
                NeuroLinkMod.LOGGER.warn("Failed to register schematic in Litematica SchematicHolder: {}", t.toString());
            }
            return false;
        }
    }

    /**
     * Returns {@code true} when Litematica is loaded and the player is holding Litematica's configured tool item
     * (default {@code minecraft:stick}), allowing click guards to prevent accidental Virtual Space instant-breaking.
     */
    public static boolean isHoldingLitematicaTool(@Nullable PlayerEntity player) {
        if (!LOADED || player == null) {
            return false;
        }
        ensureToolHandlesProbed();
        try {
            if (toolItemEnabledConfig != null && configGetBooleanMethod != null) {
                Object enabled = configGetBooleanMethod.invoke(toolItemEnabledConfig);
                if (Boolean.FALSE.equals(enabled)) {
                    return false;
                }
            }
            if (hasToolItemMethod != null) {
                Object result = hasToolItemMethod.invoke(null, player);
                if (result instanceof Boolean b) {
                    return b;
                }
            }
            if (getToolItemMethod != null) {
                Object toolObj = getToolItemMethod.invoke(null);
                if (toolObj instanceof ItemStack tool && !tool.isEmpty()) {
                    return ItemStack.areItemsEqual(player.getMainHandStack(), tool)
                            || ItemStack.areItemsEqual(player.getOffHandStack(), tool);
                }
            }
        } catch (Throwable t) {
            if (!loggedToolFailure) {
                loggedToolFailure = true;
                NeuroLinkMod.LOGGER.warn("Litematica tool-item check failed; disabling guard: {}", t.toString());
            }
        }
        return false;
    }

    private static @Nullable Object invokeCreateFromFile(
            Class<?> schematicClass,
            @Nullable File parentDir,
            Path filePath,
            String fileName
    ) throws Exception {
        if (parentDir != null) {
            try {
                Method m = schematicClass.getMethod("createFromFile", File.class, String.class);
                Object res = m.invoke(null, parentDir, fileName);
                if (res != null) {
                    return res;
                }
                if (fileName.toLowerCase(java.util.Locale.ROOT).endsWith(".litematic")) {
                    String stem = fileName.substring(0, fileName.length() - ".litematic".length());
                    return m.invoke(null, parentDir, stem);
                }
            } catch (NoSuchMethodException ignored) {
                // Probe alternate overloads
            }
            try {
                Method m = schematicClass.getMethod("createFromFile", Path.class, String.class);
                Object res = m.invoke(null, parentDir.toPath(), fileName);
                if (res != null) {
                    return res;
                }
            } catch (NoSuchMethodException ignored) {
                // Probe alternate overloads
            }
        }
        try {
            Method m = schematicClass.getMethod("createFromFile", File.class);
            return m.invoke(null, filePath.toFile());
        } catch (NoSuchMethodException ignored) {
            return null;
        }
    }

    private static void tryRemoveMatchingLoadedSchematic(
            Class<?> holderClass,
            Object holder,
            Class<?> schematicClass,
            File targetFile
    ) {
        try {
            Method getAll = holderClass.getMethod("getAllSchematics");
            Object listObj = getAll.invoke(holder);
            if (!(listObj instanceof Iterable<?> iterable)) {
                return;
            }
            Method getFile = schematicClass.getMethod("getFile");
            Method remove = holderClass.getMethod("removeSchematic", schematicClass);
            String targetNorm = targetFile.getAbsoluteFile().toPath().normalize().toString();
            for (Object existing : new java.util.ArrayList<>(toCollection(iterable))) {
                if (existing == null || !schematicClass.isInstance(existing)) {
                    continue;
                }
                Object fObj = getFile.invoke(existing);
                if (fObj instanceof File ef) {
                    String norm = ef.getAbsoluteFile().toPath().normalize().toString();
                    if (targetNorm.equalsIgnoreCase(norm)) {
                        remove.invoke(holder, existing);
                    }
                }
            }
        } catch (Throwable ignored) {
            // Duplicate removal is best-effort only
        }
    }

    private static java.util.List<Object> toCollection(Iterable<?> iterable) {
        java.util.List<Object> copy = new java.util.ArrayList<>();
        for (Object o : iterable) {
            copy.add(o);
        }
        return copy;
    }

    private static synchronized void ensureToolHandlesProbed() {
        if (toolProbeDone) {
            return;
        }
        toolProbeDone = true;
        try {
            Class<?> genericCfg = Class.forName("fi.dy.masa.litematica.config.Configs$Generic");
            Field enabledField = genericCfg.getField("TOOL_ITEM_ENABLED");
            Object cfgObj = enabledField.get(null);
            if (cfgObj != null) {
                toolItemEnabledConfig = cfgObj;
                configGetBooleanMethod = cfgObj.getClass().getMethod("getBooleanValue");
            }
        } catch (Throwable ignored) {
            // Optional check
        }
        try {
            Class<?> entityUtils = Class.forName("fi.dy.masa.litematica.util.EntityUtils");
            hasToolItemMethod = entityUtils.getMethod("hasToolItem", LivingEntity.class);
        } catch (Throwable ignored) {
            hasToolItemMethod = null;
        }
        try {
            Class<?> dataManager = Class.forName("fi.dy.masa.litematica.data.DataManager");
            getToolItemMethod = dataManager.getMethod("getToolItem");
        } catch (Throwable ignored) {
            getToolItemMethod = null;
        }
    }
}
