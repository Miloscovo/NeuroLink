package com.neurolink.logic.aibuild;

import com.neurolink.logic.aibuild.AiBuildPlan.Clear;
import com.neurolink.logic.aibuild.AiBuildPlan.Cylinder;
import com.neurolink.logic.aibuild.AiBuildPlan.Fill;
import com.neurolink.logic.aibuild.AiBuildPlan.GableRoof;
import com.neurolink.logic.aibuild.AiBuildPlan.HollowBox;
import com.neurolink.logic.aibuild.AiBuildPlan.LocalPos;
import com.neurolink.logic.aibuild.AiBuildPlan.Place;
import com.neurolink.logic.aibuild.AiBuildPlan.Replace;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AiBuildDslParserTest {
    @Test
    void parsesPureJsonAndClampsCoordinatesToBuildSize() {
        String raw = """
                {
                  "summary": "Small cabin",
                  "primitives": [
                    {"type": "fill", "from": [-5, -2, 0], "to": [99, 0, 5], "block": "minecraft:stone_bricks"},
                    {"type": "hollow_box", "from": [1, 1, 1], "to": [6, 4, 6], "wall": "minecraft:oak_planks", "floor": "minecraft:spruce_planks"},
                    {"type": "cylinder", "center": [30, -4], "yStart": -3, "yEnd": 40, "radius": 99, "block": "cobblestone", "hollow": true},
                    {"type": "gable_roof", "from": [0, 5, 0], "to": [7, 8, 7], "axis": "z", "stairBlock": "minecraft:oak_stairs", "fillBlock": "minecraft:oak_planks"},
                    {"type": "replace", "from": [1, 1, 1], "to": [6, 4, 6], "targetBlock": "minecraft:oak_planks", "newBlock": "minecraft:spruce_planks"},
                    {"type": "clear", "from": [3, 1, 1], "to": [3, 2, 1]},
                    {"type": "place", "pos": [100, 2, -1], "block": "minecraft:lantern"}
                  ]
                }
                """;
        AiBuildPlan plan = AiBuildDslParser.parse(raw, 24, 80);
        assertEquals("Small cabin", plan.summary());
        assertEquals(7, plan.primitives().size());
        assertEquals(0, plan.skippedPrimitives());
        assertEquals(0, plan.truncatedPrimitives());

        Fill fill = (Fill) plan.primitives().get(0);
        assertEquals(new LocalPos(0, 0, 0), fill.from());
        assertEquals(new LocalPos(23, 0, 5), fill.to());

        HollowBox box = (HollowBox) plan.primitives().get(1);
        assertEquals("minecraft:spruce_planks", box.floor());
        assertNull(box.roof());

        Cylinder cyl = (Cylinder) plan.primitives().get(2);
        assertEquals(23, cyl.center().x());
        assertEquals(0, cyl.center().z());
        assertEquals(0, cyl.yStart());
        assertEquals(23, cyl.yEnd());
        assertEquals(23, cyl.radius());
        assertTrue(cyl.hollow());

        GableRoof roof = (GableRoof) plan.primitives().get(3);
        assertEquals("z", roof.axis());

        assertInstanceOf(Replace.class, plan.primitives().get(4));
        assertInstanceOf(Clear.class, plan.primitives().get(5));

        Place place = (Place) plan.primitives().get(6);
        assertEquals(new LocalPos(23, 2, 0), place.pos());
    }

    @Test
    void extractsMarkdownFencedJsonWrappedInProseAndHandlesBadEntriesAndTruncation() {
        String raw = """
                Sure! Here is your build plan:
                ```json
                {
                  "summary": "Mixed test",
                  "primitives": [
                    {"type": "unknown_op", "pos": [0,0,0]},
                    "not-an-object",
                    {"type": "place", "pos": [1, 0, 1], "block": "minecraft:stone"},
                    {"type": "place", "pos": [2, 0, 1]},
                    {"type": "fill", "from": [0, 0, 0], "to": [1, 0, 1], "block": "minecraft:glass"},
                    {"type": "clear", "from": [0, 1, 0], "to": [1, 1, 1]}
                  ]
                }
                ```
                Enjoy!
                """;
        AiBuildPlan plan = AiBuildDslParser.parse(raw, 16, 2);
        assertEquals(2, plan.primitives().size());
        assertEquals(3, plan.skippedPrimitives());
        assertEquals(1, plan.truncatedPrimitives());
        assertInstanceOf(Place.class, plan.primitives().get(0));
        assertInstanceOf(Fill.class, plan.primitives().get(1));
    }

    @Test
    void handlesUnparseableAndEmptyResponsesSafely() {
        assertTrue(AiBuildDslParser.parse("", 24, 80).isEmpty());
        assertTrue(AiBuildDslParser.parse(null, 24, 80).isEmpty());
        assertTrue(AiBuildDslParser.parse("no json here at all", 24, 80).isEmpty());
        assertTrue(AiBuildDslParser.parse("{bad json", 24, 80).isEmpty());
    }

    @Test
    void parsesExtendedArchitecturalPrimitivesAndLayoutFallbackSummary() {
        String raw = """
                {
                  "layout": {"style": "medieval watchtower", "footprint": "9x9"},
                  "primitives": [
                    {"type": "pillars", "from": [1, 1, 1], "to": [9, 5, 9], "spacing": 4, "block": "minecraft:stripped_spruce_log"},
                    {"type": "window_row", "from": [2, 2, 1], "to": [8, 3, 1], "step": 2, "block": "minecraft:glass_pane", "sill": "minecraft:spruce_slab"},
                    {"type": "door", "pos": [5, 1, 9], "facing": "south", "block": "minecraft:spruce_door"},
                    {"type": "gable_roof", "from": [1, 6, 1], "to": [9, 10, 9], "axis": "x", "overhang": true, "stairBlock": "minecraft:deepslate_tile_stairs", "fillBlock": "minecraft:spruce_planks"},
                    {"type": "cone", "center": [5, 5], "yStart": 6, "radius": 3, "height": 5, "block": "minecraft:deepslate_tiles", "hollow": true},
                    {"type": "dome", "center": [5, 5], "yStart": 6, "radius": 3, "block": "minecraft:quartz_block", "hollow": true}
                  ]
                }
                """;
        AiBuildPlan plan = AiBuildDslParser.parse(raw, 24, 80);
        assertEquals("medieval watchtower", plan.summary());
        assertEquals(6, plan.primitives().size());
        assertEquals(0, plan.skippedPrimitives());

        AiBuildPlan.Pillars pillars = (AiBuildPlan.Pillars) plan.primitives().get(0);
        assertEquals(8, pillars.positions().size());

        AiBuildPlan.WindowRow win = (AiBuildPlan.WindowRow) plan.primitives().get(1);
        assertEquals("minecraft:spruce_slab", win.sillBlock());
        assertEquals(2, win.step());

        AiBuildPlan.Door door = (AiBuildPlan.Door) plan.primitives().get(2);
        assertEquals("south", door.facing());

        GableRoof roof = (GableRoof) plan.primitives().get(3);
        assertTrue(roof.overhang());

        assertInstanceOf(AiBuildPlan.Cone.class, plan.primitives().get(4));
        assertInstanceOf(AiBuildPlan.Dome.class, plan.primitives().get(5));
    }
}
