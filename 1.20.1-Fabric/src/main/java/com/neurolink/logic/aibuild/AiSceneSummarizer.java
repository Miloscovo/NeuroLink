package com.neurolink.logic.aibuild;

import com.neurolink.logic.aibuild.AiBuildRasterizer.BlockValidator;
import com.neurolink.logic.aibuild.AiBuildRasterizer.GridReader;
import com.neurolink.logic.aibuild.AiBuildRasterizer.LocalBounds;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Extracts a compact, token-efficient structural summary of an existing reproduction zone
 * (bounding box, top materials, 3-band height profile, ASCII floorplan slice, cardinal facade
 * silhouettes, and recent AI primitive history) for incremental {@code REMODEL} prompting.
 */
public final class AiSceneSummarizer {
    public static final int DEFAULT_TOP_MATERIALS = 10;
    public static final int DEFAULT_MAX_HISTORY = 12;
    public static final int MAX_ASCII_DIM = 16;

    public record MaterialEntry(String blockId, int count) {
    }

    public record BandSummary(String label, int minY, int maxY, int nonAirCount, double occupancyPercent, List<MaterialEntry> topMaterials) {
    }

    public record SceneSummary(
            int scanSizeX,
            int scanSizeY,
            int scanSizeZ,
            boolean clampedToMaxBuildSize,
            int totalNonAir,
            LocalBounds bounds,
            List<MaterialEntry> topMaterials,
            List<BandSummary> heightBands,
            String asciiFloorPlan,
            String asciiFacades,
            List<String> recentHistory
    ) {
        public SceneSummary(
                int scanSizeX,
                int scanSizeY,
                int scanSizeZ,
                boolean clampedToMaxBuildSize,
                int totalNonAir,
                LocalBounds bounds,
                List<MaterialEntry> topMaterials,
                List<BandSummary> heightBands,
                List<String> recentHistory
        ) {
            this(scanSizeX, scanSizeY, scanSizeZ, clampedToMaxBuildSize, totalNonAir, bounds, topMaterials, heightBands, "", "", recentHistory);
        }

        public String toPromptText() {
            StringBuilder sb = new StringBuilder();
            sb.append("Scan volume: ").append(scanSizeX).append('x').append(scanSizeY).append('x').append(scanSizeZ);
            if (clampedToMaxBuildSize) {
                sb.append(" (clamped to maxBuildSize)");
            }
            sb.append('\n');
            if (totalNonAir <= 0 || bounds == null) {
                sb.append("Current structure: EMPTY (0 non-air blocks).\n");
                return sb.toString();
            }
            sb.append("Non-air blocks: ").append(totalNonAir).append('\n');
            sb.append("Occupied bbox (local): from=[").append(bounds.minX()).append(',').append(bounds.minY()).append(',').append(bounds.minZ())
                    .append("] to=[").append(bounds.maxX()).append(',').append(bounds.maxY()).append(',').append(bounds.maxZ()).append("]\n");
            sb.append("Top materials: ");
            appendMaterials(sb, topMaterials);
            sb.append('\n');
            sb.append("Height bands:\n");
            for (BandSummary band : heightBands) {
                sb.append("- ").append(band.label())
                        .append(" (y=").append(band.minY()).append("..").append(band.maxY()).append("): ")
                        .append(band.nonAirCount()).append(" blocks (")
                        .append(String.format(Locale.ROOT, "%.1f%%", band.occupancyPercent())).append(") [");
                appendMaterials(sb, band.topMaterials());
                sb.append("]\n");
            }
            if (asciiFloorPlan != null && !asciiFloorPlan.isEmpty()) {
                sb.append("ASCII legend: .=air #=solid W=glass D=door S=stair/slab L=light\n");
                sb.append(asciiFloorPlan);
            }
            if (asciiFacades != null && !asciiFacades.isEmpty()) {
                sb.append(asciiFacades);
            }
            if (!recentHistory.isEmpty()) {
                sb.append("Previous AI primitives:\n");
                for (String line : recentHistory) {
                    sb.append("- ").append(line).append('\n');
                }
            }
            return sb.toString();
        }

        private static void appendMaterials(StringBuilder sb, List<MaterialEntry> list) {
            if (list.isEmpty()) {
                sb.append("none");
                return;
            }
            for (int i = 0; i < list.size(); i++) {
                if (i > 0) {
                    sb.append(", ");
                }
                MaterialEntry e = list.get(i);
                sb.append(e.blockId()).append(": ").append(e.count());
            }
        }
    }

    private AiSceneSummarizer() {
    }

    public static <T> SceneSummary summarize(
            int width,
            int height,
            int depth,
            int maxBuildSize,
            GridReader<T> reader,
            BlockValidator<T> validator,
            List<String> recentHistory
    ) {
        int safeCap = Math.max(1, maxBuildSize);
        int rawW = Math.max(0, width);
        int rawH = Math.max(0, height);
        int rawD = Math.max(0, depth);
        boolean clamped = rawW > safeCap || rawH > safeCap || rawD > safeCap;
        int sx = Math.min(rawW, safeCap);
        int sy = Math.min(rawH, safeCap);
        int sz = Math.min(rawD, safeCap);

        List<String> trimmedHistory = trimHistory(recentHistory);
        if (sx <= 0 || sy <= 0 || sz <= 0 || reader == null || validator == null) {
            return new SceneSummary(sx, sy, sz, clamped, 0, null, List.of(), List.of(), "", "", trimmedHistory);
        }

        Map<String, Integer> globalCounts = new HashMap<>();
        int totalNonAir = 0;
        LocalBounds bounds = null;

        for (int y = 0; y < sy; y++) {
            for (int z = 0; z < sz; z++) {
                for (int x = 0; x < sx; x++) {
                    T state = reader.read(x, y, z);
                    if (validator.isAir(state)) {
                        continue;
                    }
                    totalNonAir++;
                    String id = validator.idOf(state);
                    globalCounts.merge(id, 1, Integer::sum);
                    bounds = expand(bounds, x, y, z);
                }
            }
        }

        if (totalNonAir == 0 || bounds == null) {
            return new SceneSummary(sx, sy, sz, clamped, 0, null, List.of(), List.of(), "", "", trimmedHistory);
        }

        List<MaterialEntry> topGlobal = topEntries(globalCounts, DEFAULT_TOP_MATERIALS);
        List<BandSummary> bands = buildHeightBands(bounds, reader, validator);
        String floorPlan = buildAsciiFloorPlan(bounds, reader, validator);
        String facades = buildAsciiFacades(bounds, reader, validator);
        return new SceneSummary(sx, sy, sz, clamped, totalNonAir, bounds, topGlobal, bands, floorPlan, facades, trimmedHistory);
    }

    private static <T> String buildAsciiFloorPlan(
            LocalBounds bounds,
            GridReader<T> reader,
            BlockValidator<T> validator
    ) {
        StringBuilder slices=new StringBuilder();
        int first=bounds.height()>=3 ? bounds.minY()+1 : bounds.minY();
        for (int y=first;y<=bounds.maxY() && y<first+25;y+=5) {
            slices.append(floorSlice(bounds,reader,validator,y));
        }
        return slices.toString();
    }

    private static <T> String floorSlice(LocalBounds bounds,GridReader<T> reader,BlockValidator<T> validator,int sliceY) {
        int stepX = Math.max(1, (int) Math.ceil(bounds.width() / (double) MAX_ASCII_DIM));
        int stepZ = Math.max(1, (int) Math.ceil(bounds.depth() / (double) MAX_ASCII_DIM));
        StringBuilder sb = new StringBuilder();
        sb.append("Top-down slice y=").append(sliceY)
                .append(" (x=").append(bounds.minX()).append("..").append(bounds.maxX())
                .append(", z=").append(bounds.minZ()).append("..").append(bounds.maxZ());
        if (stepX > 1 || stepZ > 1) {
            sb.append(", step=").append(stepX).append('x').append(stepZ);
        }
        sb.append("):\n");
        for (int z = bounds.minZ(); z <= bounds.maxZ(); z += stepZ) {
            for (int x = bounds.minX(); x <= bounds.maxX(); x += stepX) {
                sb.append(classifyCell(reader.read(x, sliceY, z), validator));
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    private static <T> String buildAsciiFacades(
            LocalBounds bounds,
            GridReader<T> reader,
            BlockValidator<T> validator
    ) {
        int stepY = Math.max(1, (int) Math.ceil(bounds.height() / 10.0));
        int stepX = Math.max(1, (int) Math.ceil(bounds.width() / (double) MAX_ASCII_DIM));
        int stepZ = Math.max(1, (int) Math.ceil(bounds.depth() / (double) MAX_ASCII_DIM));
        StringBuilder sb = new StringBuilder();

        // South (+Z) and North (-Z) facades across X
        sb.append("Facade South(+Z) [x left->right, y top->bottom]:\n");
        appendZFacade(sb, bounds, reader, validator, true, stepX, stepY);
        sb.append("Facade North(-Z):\n");
        appendZFacade(sb, bounds, reader, validator, false, stepX, stepY);

        // East (+X) and West (-X) facades across Z
        sb.append("Facade East(+X) [z left->right, y top->bottom]:\n");
        appendXFacade(sb, bounds, reader, validator, true, stepZ, stepY);
        sb.append("Facade West(-X):\n");
        appendXFacade(sb, bounds, reader, validator, false, stepZ, stepY);
        return sb.toString();
    }

    private static <T> void appendZFacade(
            StringBuilder sb,
            LocalBounds bounds,
            GridReader<T> reader,
            BlockValidator<T> validator,
            boolean fromSouth,
            int stepX,
            int stepY
    ) {
        for (int y = bounds.maxY(); y >= bounds.minY(); y -= stepY) {
            for (int x = bounds.minX(); x <= bounds.maxX(); x += stepX) {
                char symbol = '.';
                if (fromSouth) {
                    for (int z = bounds.maxZ(); z >= bounds.minZ(); z--) {
                        T st = reader.read(x, y, z);
                        if (!validator.isAir(st)) {
                            symbol = classifyCell(st, validator);
                            break;
                        }
                    }
                } else {
                    for (int z = bounds.minZ(); z <= bounds.maxZ(); z++) {
                        T st = reader.read(x, y, z);
                        if (!validator.isAir(st)) {
                            symbol = classifyCell(st, validator);
                            break;
                        }
                    }
                }
                sb.append(symbol);
            }
            sb.append('\n');
        }
    }

    private static <T> void appendXFacade(
            StringBuilder sb,
            LocalBounds bounds,
            GridReader<T> reader,
            BlockValidator<T> validator,
            boolean fromEast,
            int stepZ,
            int stepY
    ) {
        for (int y = bounds.maxY(); y >= bounds.minY(); y -= stepY) {
            for (int z = bounds.minZ(); z <= bounds.maxZ(); z += stepZ) {
                char symbol = '.';
                if (fromEast) {
                    for (int x = bounds.maxX(); x >= bounds.minX(); x--) {
                        T st = reader.read(x, y, z);
                        if (!validator.isAir(st)) {
                            symbol = classifyCell(st, validator);
                            break;
                        }
                    }
                } else {
                    for (int x = bounds.minX(); x <= bounds.maxX(); x++) {
                        T st = reader.read(x, y, z);
                        if (!validator.isAir(st)) {
                            symbol = classifyCell(st, validator);
                            break;
                        }
                    }
                }
                sb.append(symbol);
            }
            sb.append('\n');
        }
    }

    static <T> char classifyCell(T state, BlockValidator<T> validator) {
        if (validator.isAir(state)) {
            return '.';
        }
        String id = validator.idOf(state).toLowerCase(Locale.ROOT);
        if (id.contains("door")) {
            return 'D';
        }
        if (id.contains("glass")) {
            return 'W';
        }
        if (id.contains("lantern") || id.contains("glowstone") || id.contains("torch") || id.contains("lamp")) {
            return 'L';
        }
        if (id.contains("stairs") || id.contains("slab")) {
            return 'S';
        }
        return '#';
    }

    private static <T> List<BandSummary> buildHeightBands(
            LocalBounds bounds,
            GridReader<T> reader,
            BlockValidator<T> validator
    ) {
        int bMinY = bounds.minY();
        int bMaxY = bounds.maxY();
        int spanY = bMaxY - bMinY + 1;
        int footArea = bounds.width() * bounds.depth();

        if (spanY == 1) {
            return List.of(summarizeBand("Base", bMinY, bMaxY, bounds, footArea, reader, validator));
        }
        if (spanY == 2) {
            return List.of(
                    summarizeBand("Base", bMinY, bMinY, bounds, footArea, reader, validator),
                    summarizeBand("Upper", bMaxY, bMaxY, bounds, footArea, reader, validator)
            );
        }
        int baseEnd = bMinY;
        int roofStart = bMaxY - Math.max(0, (spanY - 2) / 3);
        int wallStart = baseEnd + 1;
        int wallEnd = Math.max(wallStart, roofStart - 1);
        List<BandSummary> out = new ArrayList<>(3);
        out.add(summarizeBand("Base/Floor", bMinY, baseEnd, bounds, footArea, reader, validator));
        if (wallStart <= wallEnd) {
            out.add(summarizeBand("Walls/Mid", wallStart, wallEnd, bounds, footArea, reader, validator));
        }
        out.add(summarizeBand("Roof/Upper", roofStart, bMaxY, bounds, footArea, reader, validator));
        return out;
    }

    private static <T> BandSummary summarizeBand(
            String label,
            int minY,
            int maxY,
            LocalBounds bounds,
            int footArea,
            GridReader<T> reader,
            BlockValidator<T> validator
    ) {
        Map<String, Integer> counts = new HashMap<>();
        int nonAir = 0;
        for (int y = minY; y <= maxY; y++) {
            for (int z = bounds.minZ(); z <= bounds.maxZ(); z++) {
                for (int x = bounds.minX(); x <= bounds.maxX(); x++) {
                    T state = reader.read(x, y, z);
                    if (validator.isAir(state)) {
                        continue;
                    }
                    nonAir++;
                    counts.merge(validator.idOf(state), 1, Integer::sum);
                }
            }
        }
        int volume = Math.max(1, footArea * (maxY - minY + 1));
        double occ = (nonAir * 100.0) / volume;
        return new BandSummary(label, minY, maxY, nonAir, occ, topEntries(counts, 4));
    }

    private static List<MaterialEntry> topEntries(Map<String, Integer> counts, int limit) {
        return counts.entrySet().stream()
                .map(e -> new MaterialEntry(e.getKey(), e.getValue()))
                .sorted(Comparator.comparingInt(MaterialEntry::count).reversed()
                        .thenComparing(MaterialEntry::blockId))
                .limit(limit)
                .toList();
    }

    private static List<String> trimHistory(List<String> recentHistory) {
        if (recentHistory == null || recentHistory.isEmpty()) {
            return List.of();
        }
        int from = Math.max(0, recentHistory.size() - DEFAULT_MAX_HISTORY);
        return List.copyOf(recentHistory.subList(from, recentHistory.size()));
    }

    private static LocalBounds expand(LocalBounds current, int x, int y, int z) {
        if (current == null) {
            return new LocalBounds(x, y, z, x, y, z);
        }
        return new LocalBounds(
                Math.min(current.minX(), x),
                Math.min(current.minY(), y),
                Math.min(current.minZ(), z),
                Math.max(current.maxX(), x),
                Math.max(current.maxY(), y),
                Math.max(current.maxZ(), z)
        );
    }
}
