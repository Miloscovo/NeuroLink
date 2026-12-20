package com.neurolink.logic.aibuild;

import com.neurolink.logic.aibuild.AiBuildBlockFilter.BlockSpec;
import com.neurolink.logic.aibuild.AiBuildPlan.Clear;
import com.neurolink.logic.aibuild.AiBuildPlan.Cone;
import com.neurolink.logic.aibuild.AiBuildPlan.Cylinder;
import com.neurolink.logic.aibuild.AiBuildPlan.Dome;
import com.neurolink.logic.aibuild.AiBuildPlan.Door;
import com.neurolink.logic.aibuild.AiBuildPlan.Fill;
import com.neurolink.logic.aibuild.AiBuildPlan.GableRoof;
import com.neurolink.logic.aibuild.AiBuildPlan.HollowBox;
import com.neurolink.logic.aibuild.AiBuildPlan.LocalPos;
import com.neurolink.logic.aibuild.AiBuildPlan.LocalXZ;
import com.neurolink.logic.aibuild.AiBuildPlan.Pillars;
import com.neurolink.logic.aibuild.AiBuildPlan.Place;
import com.neurolink.logic.aibuild.AiBuildPlan.Primitive;
import com.neurolink.logic.aibuild.AiBuildPlan.Replace;
import com.neurolink.logic.aibuild.AiBuildPlan.WindowRow;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure rasterizer expanding an {@link AiBuildPlan} into deduplicated, bottom-to-top
 * local voxel operations with strict block validation, count capping, and bounding-box tracking.
 */
public final class AiBuildRasterizer {
    public interface BlockValidator<T> {
        T resolve(String rawSpec);

        T air();

        boolean isAir(T state);

        String idOf(T state);

        boolean matchesBlockId(T existing, String targetSpec);
    }

    @FunctionalInterface
    public interface GridReader<T> {
        T read(int x, int y, int z);
    }

    public record BlockOp<T>(int x, int y, int z, T state) {
    }

    public record LocalBounds(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
        public int width() {
            return maxX - minX + 1;
        }

        public int height() {
            return maxY - minY + 1;
        }

        public int depth() {
            return maxZ - minZ + 1;
        }
    }

    public record RasterResult<T>(
            List<BlockOp<T>> operations,
            int skippedInvalidBlocks,
            int truncatedBlocks,
            LocalBounds nonAirBounds,
            LocalBounds writtenBounds
    ) {
        public boolean isEmpty() {
            return operations.isEmpty();
        }
    }

    private AiBuildRasterizer() {
    }

    public static <T> RasterResult<T> rasterize(
            AiBuildPlan plan,
            int maxBuildSize,
            int maxBlocksPerBuild,
            BlockValidator<T> validator,
            GridReader<T> existingGrid
    ) {
        if (plan == null || plan.isEmpty() || validator == null) {
            return new RasterResult<>(List.of(), 0, 0, null, null);
        }
        int safeSize = Math.max(1, maxBuildSize);
        int maxCoord = safeSize - 1;
        int safeCap = Math.max(1, maxBlocksPerBuild);

        Map<Long, BlockOp<T>> staged = new HashMap<>();
        int[] skippedInvalid = {0};

        for (Primitive primitive : plan.primitives()) {
            if (primitive instanceof Fill fill) {
                T state = validator.resolve(fill.block());
                if (state == null) {
                    skippedInvalid[0]++;
                    continue;
                }
                fillBox(staged, fill.from(), fill.to(), maxCoord, state);
            } else if (primitive instanceof HollowBox box) {
                T wall = validator.resolve(box.wall());
                T floor = (box.floor() != null && !box.floor().isBlank()) ? validator.resolve(box.floor()) : null;
                T roof = (box.roof() != null && !box.roof().isBlank()) ? validator.resolve(box.roof()) : null;
                if (box.floor() != null && !box.floor().isBlank() && floor == null) {
                    skippedInvalid[0]++;
                }
                if (box.roof() != null && !box.roof().isBlank() && roof == null) {
                    skippedInvalid[0]++;
                }
                if (wall == null) {
                    skippedInvalid[0]++;
                    continue;
                }
                rasterHollowBox(staged, box.from(), box.to(), maxCoord, wall, floor, roof);
            } else if (primitive instanceof Cylinder cyl) {
                T state = validator.resolve(cyl.block());
                if (state == null) {
                    skippedInvalid[0]++;
                    continue;
                }
                rasterCylinder(staged, cyl, maxCoord, state);
            } else if (primitive instanceof GableRoof roof) {
                rasterGableRoof(staged, roof, maxCoord, validator, skippedInvalid);
            } else if (primitive instanceof Replace rep) {
                T next = validator.resolve(rep.newBlock());
                if (next == null) {
                    skippedInvalid[0]++;
                    continue;
                }
                rasterReplace(staged, rep, maxCoord, validator, existingGrid, next);
            } else if (primitive instanceof Clear clr) {
                fillBox(staged, clr.from(), clr.to(), maxCoord, validator.air());
            } else if (primitive instanceof Place plc) {
                T state = validator.resolve(plc.block());
                if (state == null) {
                    skippedInvalid[0]++;
                    continue;
                }
                putIfInBounds(staged, plc.pos().x(), plc.pos().y(), plc.pos().z(), maxCoord, state);
            } else if (primitive instanceof Door door) {
                rasterDoor(staged, door, maxCoord, validator, skippedInvalid);
            } else if (primitive instanceof Pillars pillars) {
                T state = validator.resolve(pillars.block());
                if (state == null) {
                    skippedInvalid[0]++;
                    continue;
                }
                int y0 = clamp(Math.min(pillars.yStart(), pillars.yEnd()), 0, maxCoord);
                int y1 = clamp(Math.max(pillars.yStart(), pillars.yEnd()), 0, maxCoord);
                for (LocalXZ p : pillars.positions()) {
                    for (int y = y0; y <= y1; y++) {
                        putIfInBounds(staged, p.x(), y, p.z(), maxCoord, state);
                    }
                }
            } else if (primitive instanceof WindowRow win) {
                rasterWindowRow(staged, win, maxCoord, validator, skippedInvalid);
            } else if (primitive instanceof Cone cone) {
                T state = validator.resolve(cone.block());
                if (state == null) {
                    skippedInvalid[0]++;
                    continue;
                }
                rasterCone(staged, cone, maxCoord, state);
            } else if (primitive instanceof Dome dome) {
                T state = validator.resolve(dome.block());
                if (state == null) {
                    skippedInvalid[0]++;
                    continue;
                }
                rasterDome(staged, dome, maxCoord, state);
            }
        }

        List<BlockOp<T>> ops = new ArrayList<>(staged.values());
        ops.sort(Comparator.<BlockOp<T>>comparingInt(BlockOp::y)
                .thenComparingInt(BlockOp::z)
                .thenComparingInt(BlockOp::x));

        int truncated = 0;
        if (ops.size() > safeCap) {
            truncated = ops.size() - safeCap;
            ops = new ArrayList<>(ops.subList(0, safeCap));
        }

        LocalBounds nonAirBounds = null;
        LocalBounds writtenBounds = null;
        for (BlockOp<T> op : ops) {
            writtenBounds = expand(writtenBounds, op.x(), op.y(), op.z());
            if (!validator.isAir(op.state())) {
                nonAirBounds = expand(nonAirBounds, op.x(), op.y(), op.z());
            }
        }

        return new RasterResult<>(List.copyOf(ops), skippedInvalid[0], truncated, nonAirBounds, writtenBounds);
    }

    private static <T> void fillBox(
            Map<Long, BlockOp<T>> staged,
            LocalPos from,
            LocalPos to,
            int maxCoord,
            T state
    ) {
        int x0 = clamp(Math.min(from.x(), to.x()), 0, maxCoord);
        int x1 = clamp(Math.max(from.x(), to.x()), 0, maxCoord);
        int y0 = clamp(Math.min(from.y(), to.y()), 0, maxCoord);
        int y1 = clamp(Math.max(from.y(), to.y()), 0, maxCoord);
        int z0 = clamp(Math.min(from.z(), to.z()), 0, maxCoord);
        int z1 = clamp(Math.max(from.z(), to.z()), 0, maxCoord);
        for (int y = y0; y <= y1; y++) {
            for (int z = z0; z <= z1; z++) {
                for (int x = x0; x <= x1; x++) {
                    put(staged, x, y, z, state);
                }
            }
        }
    }

    private static <T> void rasterHollowBox(
            Map<Long, BlockOp<T>> staged,
            LocalPos from,
            LocalPos to,
            int maxCoord,
            T wall,
            T floor,
            T roof
    ) {
        int x0 = clamp(Math.min(from.x(), to.x()), 0, maxCoord);
        int x1 = clamp(Math.max(from.x(), to.x()), 0, maxCoord);
        int y0 = clamp(Math.min(from.y(), to.y()), 0, maxCoord);
        int y1 = clamp(Math.max(from.y(), to.y()), 0, maxCoord);
        int z0 = clamp(Math.min(from.z(), to.z()), 0, maxCoord);
        int z1 = clamp(Math.max(from.z(), to.z()), 0, maxCoord);
        for (int y = y0; y <= y1; y++) {
            for (int z = z0; z <= z1; z++) {
                for (int x = x0; x <= x1; x++) {
                    boolean onWall = x == x0 || x == x1 || z == z0 || z == z1;
                    if (y == y0 && floor != null) {
                        put(staged, x, y, z, floor);
                    } else if (y == y1 && roof != null) {
                        put(staged, x, y, z, roof);
                    } else if (onWall) {
                        put(staged, x, y, z, wall);
                    }
                }
            }
        }
    }

    private static <T> void rasterCylinder(
            Map<Long, BlockOp<T>> staged,
            Cylinder cyl,
            int maxCoord,
            T state
    ) {
        int cx = cyl.center().x();
        int cz = cyl.center().z();
        int r = Math.max(0, cyl.radius());
        int rSq = r * r;
        int y0 = clamp(Math.min(cyl.yStart(), cyl.yEnd()), 0, maxCoord);
        int y1 = clamp(Math.max(cyl.yStart(), cyl.yEnd()), 0, maxCoord);
        int minX = clamp(cx - r, 0, maxCoord);
        int maxX = clamp(cx + r, 0, maxCoord);
        int minZ = clamp(cz - r, 0, maxCoord);
        int maxZ = clamp(cz + r, 0, maxCoord);

        for (int z = minZ; z <= maxZ; z++) {
            int dz = z - cz;
            for (int x = minX; x <= maxX; x++) {
                int dx = x - cx;
                if (dx * dx + dz * dz > rSq) {
                    continue;
                }
                if (cyl.hollow() && r > 0) {
                    boolean neighborOutside = ((dx + 1) * (dx + 1) + dz * dz > rSq)
                            || ((dx - 1) * (dx - 1) + dz * dz > rSq)
                            || (dx * dx + (dz + 1) * (dz + 1) > rSq)
                            || (dx * dx + (dz - 1) * (dz - 1) > rSq);
                    if (!neighborOutside) {
                        continue;
                    }
                }
                for (int y = y0; y <= y1; y++) {
                    put(staged, x, y, z, state);
                }
            }
        }
    }

    private static <T> void rasterGableRoof(
            Map<Long, BlockOp<T>> staged,
            GableRoof roof,
            int maxCoord,
            BlockValidator<T> validator,
            int[] skippedInvalid
    ) {
        int x0 = clamp(Math.min(roof.from().x(), roof.to().x()), 0, maxCoord);
        int x1 = clamp(Math.max(roof.from().x(), roof.to().x()), 0, maxCoord);
        int y0 = clamp(Math.min(roof.from().y(), roof.to().y()), 0, maxCoord);
        int y1 = clamp(Math.max(roof.from().y(), roof.to().y()), 0, maxCoord);
        int z0 = clamp(Math.min(roof.from().z(), roof.to().z()), 0, maxCoord);
        int z1 = clamp(Math.max(roof.from().z(), roof.to().z()), 0, maxCoord);

        BlockSpec stairSpec = AiBuildBlockFilter.parseBlockSpec(roof.stairBlock());
        T fillState = validator.resolve(roof.fillBlock());
        if (fillState == null) {
            fillState = stairSpec != null ? validator.resolve(stairSpec.blockId()) : null;
        }
        if (stairSpec == null) {
            skippedInvalid[0]++;
            return;
        }

        boolean alongX = !"z".equalsIgnoreCase(roof.axis());
        if (alongX) {
            // Ridge runs along X; slopes climb across Z (low Z faces south/+Z, high Z faces north/-Z)
            int span = z1 - z0 + 1;
            int gableX0 = x0;
            int gableX1 = x1;
            int drawX0 = roof.overhang() ? clamp(x0 - 1, 0, maxCoord) : x0;
            int drawX1 = roof.overhang() ? clamp(x1 + 1, 0, maxCoord) : x1;
            T lowSlope = validator.resolve(stairSpec.withMergedProperties(Map.of("facing", "south", "half", "bottom")));
            T highSlope = validator.resolve(stairSpec.withMergedProperties(Map.of("facing", "north", "half", "bottom")));
            if (lowSlope == null) {
                lowSlope = fillState;
            }
            if (highSlope == null) {
                highSlope = fillState;
            }
            if (lowSlope == null || highSlope == null) {
                skippedInvalid[0]++;
                return;
            }
            for (int dz = 0; dz < span; dz++) {
                int z = z0 + dz;
                int distFromEdge = Math.min(dz, (span - 1) - dz);
                int ry = Math.min(y1, y0 + distFromEdge);
                boolean centerRidge = (span == 1) || ((span % 2 == 1) && dz == span / 2);
                T slopeState = centerRidge
                        ? (fillState != null ? fillState : lowSlope)
                        : (dz < span / 2 ? lowSlope : highSlope);
                for (int x = drawX0; x <= drawX1; x++) {
                    put(staged, x, ry, z, slopeState);
                }
                if (fillState != null && ry > y0) {
                    for (int y = y0; y < ry; y++) {
                        put(staged, gableX0, y, z, fillState);
                        if (gableX1 != gableX0) {
                            put(staged, gableX1, y, z, fillState);
                        }
                    }
                }
            }
        } else {
            // Ridge runs along Z; slopes climb across X (low X faces east/+X, high X faces west/-X)
            int span = x1 - x0 + 1;
            int gableZ0 = z0;
            int gableZ1 = z1;
            int drawZ0 = roof.overhang() ? clamp(z0 - 1, 0, maxCoord) : z0;
            int drawZ1 = roof.overhang() ? clamp(z1 + 1, 0, maxCoord) : z1;
            T lowSlope = validator.resolve(stairSpec.withMergedProperties(Map.of("facing", "east", "half", "bottom")));
            T highSlope = validator.resolve(stairSpec.withMergedProperties(Map.of("facing", "west", "half", "bottom")));
            if (lowSlope == null) {
                lowSlope = fillState;
            }
            if (highSlope == null) {
                highSlope = fillState;
            }
            if (lowSlope == null || highSlope == null) {
                skippedInvalid[0]++;
                return;
            }
            for (int dx = 0; dx < span; dx++) {
                int x = x0 + dx;
                int distFromEdge = Math.min(dx, (span - 1) - dx);
                int ry = Math.min(y1, y0 + distFromEdge);
                boolean centerRidge = (span == 1) || ((span % 2 == 1) && dx == span / 2);
                T slopeState = centerRidge
                        ? (fillState != null ? fillState : lowSlope)
                        : (dx < span / 2 ? lowSlope : highSlope);
                for (int z = drawZ0; z <= drawZ1; z++) {
                    put(staged, x, ry, z, slopeState);
                }
                if (fillState != null && ry > y0) {
                    for (int y = y0; y < ry; y++) {
                        put(staged, x, y, gableZ0, fillState);
                        if (gableZ1 != gableZ0) {
                            put(staged, x, y, gableZ1, fillState);
                        }
                    }
                }
            }
        }
    }

    private static <T> void rasterDoor(
            Map<Long, BlockOp<T>> staged,
            Door door,
            int maxCoord,
            BlockValidator<T> validator,
            int[] skippedInvalid
    ) {
        BlockSpec spec = AiBuildBlockFilter.parseBlockSpec(door.block());
        if (spec == null) {
            skippedInvalid[0]++;
            return;
        }
        T lower = validator.resolve(spec.withMergedProperties(Map.of("facing", door.facing(), "half", "lower")));
        T upper = validator.resolve(spec.withMergedProperties(Map.of("facing", door.facing(), "half", "upper")));
        if (lower == null || upper == null) {
            skippedInvalid[0]++;
            return;
        }
        int x = door.pos().x();
        int y = door.pos().y();
        int z = door.pos().z();
        putIfInBounds(staged, x, y, z, maxCoord, lower);
        putIfInBounds(staged, x, y + 1, z, maxCoord, upper);
    }

    private static <T> void rasterWindowRow(
            Map<Long, BlockOp<T>> staged,
            WindowRow win,
            int maxCoord,
            BlockValidator<T> validator,
            int[] skippedInvalid
    ) {
        T pane = validator.resolve(win.block());
        if (pane == null) {
            skippedInvalid[0]++;
            return;
        }
        T sill = (win.sillBlock() != null && !win.sillBlock().isBlank()) ? validator.resolve(win.sillBlock()) : null;
        if (win.sillBlock() != null && !win.sillBlock().isBlank() && sill == null) {
            skippedInvalid[0]++;
        }
        int x0 = clamp(Math.min(win.from().x(), win.to().x()), 0, maxCoord);
        int x1 = clamp(Math.max(win.from().x(), win.to().x()), 0, maxCoord);
        int y0 = clamp(Math.min(win.from().y(), win.to().y()), 0, maxCoord);
        int y1 = clamp(Math.max(win.from().y(), win.to().y()), 0, maxCoord);
        int z0 = clamp(Math.min(win.from().z(), win.to().z()), 0, maxCoord);
        int z1 = clamp(Math.max(win.from().z(), win.to().z()), 0, maxCoord);
        int step = Math.max(1, win.step());
        int spanX = x1 - x0;
        int spanZ = z1 - z0;

        if (spanX >= spanZ) {
            for (int dx = 0; dx <= spanX; dx++) {
                if (dx % step != 0) {
                    continue;
                }
                int x = x0 + dx;
                for (int y = y0; y <= y1; y++) {
                    put(staged, x, y, z0, pane);
                }
                if (sill != null && y0 > 0) {
                    put(staged, x, y0 - 1, z0, sill);
                }
            }
        } else {
            for (int dz = 0; dz <= spanZ; dz++) {
                if (dz % step != 0) {
                    continue;
                }
                int z = z0 + dz;
                for (int y = y0; y <= y1; y++) {
                    put(staged, x0, y, z, pane);
                }
                if (sill != null && y0 > 0) {
                    put(staged, x0, y0 - 1, z, sill);
                }
            }
        }
    }

    private static <T> void rasterCone(Map<Long, BlockOp<T>> staged, Cone cone, int maxCoord, T state) {
        int cx = cone.center().x();
        int cz = cone.center().z();
        int h = Math.max(1, cone.height());
        int baseR = Math.max(1, cone.radius());
        for (int dy = 0; dy < h; dy++) {
            int y = cone.yStart() + dy;
            if (y < 0 || y > maxCoord) {
                continue;
            }
            double t = h == 1 ? 0.0 : (double) dy / (h - 1);
            int r = (int) Math.round(baseR * (1.0 - t));
            int rSq = r * r;
            int minX = clamp(cx - r, 0, maxCoord);
            int maxX = clamp(cx + r, 0, maxCoord);
            int minZ = clamp(cz - r, 0, maxCoord);
            int maxZ = clamp(cz + r, 0, maxCoord);
            for (int z = minZ; z <= maxZ; z++) {
                int dz = z - cz;
                for (int x = minX; x <= maxX; x++) {
                    int dx = x - cx;
                    if (dx * dx + dz * dz > rSq) {
                        continue;
                    }
                    if (cone.hollow() && r > 0) {
                        boolean edge = ((dx + 1) * (dx + 1) + dz * dz > rSq)
                                || ((dx - 1) * (dx - 1) + dz * dz > rSq)
                                || (dx * dx + (dz + 1) * (dz + 1) > rSq)
                                || (dx * dx + (dz - 1) * (dz - 1) > rSq);
                        if (!edge) {
                            continue;
                        }
                    }
                    put(staged, x, y, z, state);
                }
            }
        }
    }

    private static <T> void rasterDome(Map<Long, BlockOp<T>> staged, Dome dome, int maxCoord, T state) {
        int cx = dome.center().x();
        int cz = dome.center().z();
        int r = Math.max(1, dome.radius());
        int rSq = r * r;
        int innerSq = Math.max(0, (r - 1) * (r - 1));
        for (int dy = 0; dy <= r; dy++) {
            int y = dome.yStart() + dy;
            if (y < 0 || y > maxCoord) {
                continue;
            }
            for (int dz = -r; dz <= r; dz++) {
                int z = cz + dz;
                if (z < 0 || z > maxCoord) {
                    continue;
                }
                for (int dx = -r; dx <= r; dx++) {
                    int x = cx + dx;
                    if (x < 0 || x > maxCoord) {
                        continue;
                    }
                    int dSq = dx * dx + dy * dy + dz * dz;
                    if (dSq > rSq) {
                        continue;
                    }
                    if (dome.hollow() && dSq < innerSq) {
                        continue;
                    }
                    put(staged, x, y, z, state);
                }
            }
        }
    }

    private static <T> void rasterReplace(
            Map<Long, BlockOp<T>> staged,
            Replace rep,
            int maxCoord,
            BlockValidator<T> validator,
            GridReader<T> existingGrid,
            T nextState
    ) {
        int x0 = clamp(Math.min(rep.from().x(), rep.to().x()), 0, maxCoord);
        int x1 = clamp(Math.max(rep.from().x(), rep.to().x()), 0, maxCoord);
        int y0 = clamp(Math.min(rep.from().y(), rep.to().y()), 0, maxCoord);
        int y1 = clamp(Math.max(rep.from().y(), rep.to().y()), 0, maxCoord);
        int z0 = clamp(Math.min(rep.from().z(), rep.to().z()), 0, maxCoord);
        int z1 = clamp(Math.max(rep.from().z(), rep.to().z()), 0, maxCoord);
        for (int y = y0; y <= y1; y++) {
            for (int z = z0; z <= z1; z++) {
                for (int x = x0; x <= x1; x++) {
                    long key = pack(x, y, z);
                    BlockOp<T> pending = staged.get(key);
                    T current = pending != null ? pending.state() : (existingGrid != null ? existingGrid.read(x, y, z) : null);
                    if (current != null && validator.matchesBlockId(current, rep.targetBlock())) {
                        staged.put(key, new BlockOp<>(x, y, z, nextState));
                    }
                }
            }
        }
    }

    private static <T> void putIfInBounds(Map<Long, BlockOp<T>> staged, int x, int y, int z, int maxCoord, T state) {
        if (x < 0 || x > maxCoord || y < 0 || y > maxCoord || z < 0 || z > maxCoord) {
            return;
        }
        put(staged, x, y, z, state);
    }

    private static <T> void put(Map<Long, BlockOp<T>> staged, int x, int y, int z, T state) {
        staged.put(pack(x, y, z), new BlockOp<>(x, y, z, state));
    }

    private static long pack(int x, int y, int z) {
        return ((long) (x & 0x3FF) << 20) | ((long) (y & 0x3FF) << 10) | (long) (z & 0x3FF);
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

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
