package com.neurolink.logic.aibuild;

import java.util.List;

/**
 * Pure, immutable representation of an LLM-generated high-level construction plan
 * expressed in local coordinates relative to the player's reproduction zone origin.
 */
public record AiBuildPlan(
        String summary,
        List<Primitive> primitives,
        int skippedPrimitives,
        int truncatedPrimitives
) {
    public AiBuildPlan {
        summary = summary == null ? "" : summary.trim();
        primitives = primitives == null ? List.of() : List.copyOf(primitives);
        skippedPrimitives = Math.max(0, skippedPrimitives);
        truncatedPrimitives = Math.max(0, truncatedPrimitives);
    }

    public boolean isEmpty() {
        return primitives.isEmpty();
    }

    public record LocalPos(int x, int y, int z) {
    }

    public record LocalXZ(int x, int z) {
    }

    public sealed interface Primitive
            permits Fill, HollowBox, Cylinder, GableRoof, Replace, Clear, Place, Door, Pillars, WindowRow, Cone, Dome {
        String typeName();

        String toCompactSummary();
    }

    public record Fill(LocalPos from, LocalPos to, String block) implements Primitive {
        @Override
        public String typeName() {
            return "fill";
        }

        @Override
        public String toCompactSummary() {
            return "fill " + fmtPos(from) + "->" + fmtPos(to) + " " + block;
        }
    }

    public record HollowBox(LocalPos from, LocalPos to, String wall, String floor, String roof) implements Primitive {
        @Override
        public String typeName() {
            return "hollow_box";
        }

        @Override
        public String toCompactSummary() {
            return "hollow_box " + fmtPos(from) + "->" + fmtPos(to)
                    + " wall=" + wall
                    + (floor != null && !floor.isBlank() ? " floor=" + floor : "")
                    + (roof != null && !roof.isBlank() ? " roof=" + roof : "");
        }
    }

    public record Cylinder(LocalXZ center, int yStart, int yEnd, int radius, String block, boolean hollow) implements Primitive {
        @Override
        public String typeName() {
            return "cylinder";
        }

        @Override
        public String toCompactSummary() {
            return "cylinder (" + center.x() + "," + center.z() + ") y=" + yStart + ".." + yEnd
                    + " r=" + radius + (hollow ? " hollow" : " solid") + " " + block;
        }
    }

    public record GableRoof(LocalPos from, LocalPos to, String axis, String stairBlock, String fillBlock, boolean overhang) implements Primitive {
        public GableRoof(LocalPos from, LocalPos to, String axis, String stairBlock, String fillBlock) {
            this(from, to, axis, stairBlock, fillBlock, false);
        }

        @Override
        public String typeName() {
            return "gable_roof";
        }

        @Override
        public String toCompactSummary() {
            return "gable_roof " + fmtPos(from) + "->" + fmtPos(to)
                    + " axis=" + axis + (overhang ? " overhang" : "")
                    + " stair=" + stairBlock + " fill=" + fillBlock;
        }
    }

    public record Replace(LocalPos from, LocalPos to, String targetBlock, String newBlock) implements Primitive {
        @Override
        public String typeName() {
            return "replace";
        }

        @Override
        public String toCompactSummary() {
            return "replace " + fmtPos(from) + "->" + fmtPos(to) + " " + targetBlock + "->" + newBlock;
        }
    }

    public record Clear(LocalPos from, LocalPos to) implements Primitive {
        @Override
        public String typeName() {
            return "clear";
        }

        @Override
        public String toCompactSummary() {
            return "clear " + fmtPos(from) + "->" + fmtPos(to);
        }
    }

    public record Place(LocalPos pos, String block) implements Primitive {
        @Override
        public String typeName() {
            return "place";
        }

        @Override
        public String toCompactSummary() {
            return "place " + fmtPos(pos) + " " + block;
        }
    }

    public record Door(LocalPos pos, String facing, String block) implements Primitive {
        @Override
        public String typeName() {
            return "door";
        }

        @Override
        public String toCompactSummary() {
            return "door " + fmtPos(pos) + " facing=" + facing + " " + block;
        }
    }

    public record Pillars(List<LocalXZ> positions, int yStart, int yEnd, String block) implements Primitive {
        public Pillars {
            positions = positions == null ? List.of() : List.copyOf(positions);
        }

        @Override
        public String typeName() {
            return "pillars";
        }

        @Override
        public String toCompactSummary() {
            return "pillars count=" + positions.size() + " y=" + yStart + ".." + yEnd + " " + block;
        }
    }

    public record WindowRow(LocalPos from, LocalPos to, String block, String sillBlock, int step) implements Primitive {
        @Override
        public String typeName() {
            return "window_row";
        }

        @Override
        public String toCompactSummary() {
            return "window_row " + fmtPos(from) + "->" + fmtPos(to) + " step=" + step + " " + block;
        }
    }

    public record Cone(LocalXZ center, int yStart, int radius, int height, String block, boolean hollow) implements Primitive {
        @Override
        public String typeName() {
            return "cone";
        }

        @Override
        public String toCompactSummary() {
            return "cone (" + center.x() + "," + center.z() + ") y=" + yStart + " r=" + radius + " h=" + height
                    + (hollow ? " hollow" : " solid") + " " + block;
        }
    }

    public record Dome(LocalXZ center, int yStart, int radius, String block, boolean hollow) implements Primitive {
        @Override
        public String typeName() {
            return "dome";
        }

        @Override
        public String toCompactSummary() {
            return "dome (" + center.x() + "," + center.z() + ") y=" + yStart + " r=" + radius
                    + (hollow ? " hollow" : " solid") + " " + block;
        }
    }

    private static String fmtPos(LocalPos p) {
        return "[" + p.x() + "," + p.y() + "," + p.z() + "]";
    }
}
