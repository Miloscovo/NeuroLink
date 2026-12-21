package com.neurolink.logic.litematica;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Pure filename sanitization and safe relative-path resolution helpers for {@code .litematic}
 * import/export operations (preventing path traversal and Windows-reserved filenames).
 */
public final class LitematicaPathRules {
    public static final String EXTENSION = ".litematic";
    public static final String NEUROLINK_SUBDIR = "neurolink";
    public static final int MAX_NAME_LENGTH = 64;
    public static final String DEFAULT_EXPORT_NAME = "neurolink_build";

    private static final Pattern INVALID_CHARS = Pattern.compile("[<>:\"/\\\\|?*\\x00-\\x1F]");
    private static final Pattern MULTI_UNDERSCORE = Pattern.compile("_+");
    private static final Set<String> WINDOWS_RESERVED = Set.of(
            "CON", "PRN", "AUX", "NUL",
            "COM1", "COM2", "COM3", "COM4", "COM5", "COM6", "COM7", "COM8", "COM9",
            "LPT1", "LPT2", "LPT3", "LPT4", "LPT5", "LPT6", "LPT7", "LPT8", "LPT9"
    );

    private LitematicaPathRules() {
    }

    /**
     * Sanitizes a schematic base name (without extension or directories) into a safe cross-platform filename stem.
     * Any traversal tokens ({@code ..}, {@code /}, {@code \}) or invalid filesystem characters are removed.
     */
    public static String sanitizeExportBaseName(String rawName) {
        if (rawName == null) {
            return DEFAULT_EXPORT_NAME;
        }
        String s = rawName.trim();
        if (s.toLowerCase(Locale.ROOT).endsWith(EXTENSION)) {
            s = s.substring(0, s.length() - EXTENSION.length());
        }
        // Reject/strip path separators and traversal segments
        s = s.replace("..", "_");
        s = INVALID_CHARS.matcher(s).replaceAll("_");
        s = s.replaceAll("\\s+", "_");
        s = MULTI_UNDERSCORE.matcher(s).replaceAll("_");
        while (s.startsWith(".") || s.startsWith("_")) {
            s = s.substring(1);
        }
        while (s.endsWith(".") || s.endsWith("_")) {
            s = s.substring(0, s.length() - 1);
        }
        if (s.length() > MAX_NAME_LENGTH) {
            s = s.substring(0, MAX_NAME_LENGTH);
            while (s.endsWith(".") || s.endsWith("_")) {
                s = s.substring(0, s.length() - 1);
            }
        }
        if (s.isEmpty() || WINDOWS_RESERVED.contains(s.toUpperCase(Locale.ROOT))) {
            return DEFAULT_EXPORT_NAME;
        }
        return s;
    }

    public static String toExportFileName(String rawName) {
        return sanitizeExportBaseName(rawName) + EXTENSION;
    }

    /**
     * Resolves a user-supplied relative schematic path safely inside {@code baseDir}.
     * Rejects empty paths, absolute paths, drive letters, null bytes, and {@code ..} traversal escaping {@code baseDir}.
     */
    public static Path resolveSafeRelativeImportPath(Path baseDir, String rawRelativePath) {
        if (baseDir == null || rawRelativePath == null) {
            return null;
        }
        String trimmed = rawRelativePath.trim().replace('\\', '/');
        if (trimmed.isEmpty() || trimmed.indexOf('\0') >= 0) {
            return null;
        }
        if (trimmed.startsWith("/") || (trimmed.length() >= 2 && trimmed.charAt(1) == ':')) {
            return null;
        }
        while (trimmed.startsWith("./")) {
            trimmed = trimmed.substring(2);
        }
        if (trimmed.isEmpty()) {
            return null;
        }
        if (!isImportFileName(trimmed)) {
            trimmed = trimmed + EXTENSION;
        }
        String[] segments = trimmed.split("/");
        for (String seg : segments) {
            if (seg.isEmpty() || seg.equals(".") || seg.equals("..")) {
                return null;
            }
        }
        try {
            Path normalizedBase = baseDir.toAbsolutePath().normalize();
            Path resolved = normalizedBase.resolve(String.join("/", segments)).normalize();
            if (!resolved.startsWith(normalizedBase) || resolved.equals(normalizedBase)) {
                return null;
            }
            return resolved;
        } catch (InvalidPathException ex) {
            return null;
        }
    }

    /**
     * Formats a candidate suffixed name ({@code base_2}, {@code base_3}, ...) respecting {@link #MAX_NAME_LENGTH}.
     */
    public static String withNumericSuffix(String sanitizedBase, int index) {
        String base = sanitizeExportBaseName(sanitizedBase);
        String suffix = "_" + Math.max(2, index);
        int maxStem = Math.max(1, MAX_NAME_LENGTH - suffix.length());
        if (base.length() > maxStem) {
            base = base.substring(0, maxStem);
            while (base.endsWith(".") || base.endsWith("_")) {
                base = base.substring(0, base.length() - 1);
            }
            if (base.isEmpty()) {
                base = "build";
            }
        }
        return base + suffix;
    }

    /**
     * Checks whether a given filename/relative path carries the {@code .litematic} extension (case-insensitive).
     */
    public static boolean isImportFileName(String name) {
        if (name==null) return false;
        String lower=name.toLowerCase(Locale.ROOT);
        return lower.endsWith(EXTENSION) || lower.endsWith(".nbt") || lower.endsWith(".schem");
    }

    public static boolean isLitematicFileName(String name) {
        return name != null && name.toLowerCase(Locale.ROOT).endsWith(EXTENSION);
    }
}
