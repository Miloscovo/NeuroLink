package com.neurolink.logic.aibuild;

import com.neurolink.logic.aibuild.AiBuildBlockFilter.BlockSpec;
import com.neurolink.logic.aibuild.AiBuildPlan.Clear;
import com.neurolink.logic.aibuild.AiBuildPlan.Cylinder;
import com.neurolink.logic.aibuild.AiBuildPlan.Fill;
import com.neurolink.logic.aibuild.AiBuildPlan.GableRoof;
import com.neurolink.logic.aibuild.AiBuildPlan.HollowBox;
import com.neurolink.logic.aibuild.AiBuildPlan.LocalPos;
import com.neurolink.logic.aibuild.AiBuildPlan.LocalXZ;
import com.neurolink.logic.aibuild.AiBuildPlan.Place;
import com.neurolink.logic.aibuild.AiBuildPlan.Replace;
import com.neurolink.logic.aibuild.AiBuildRasterizer.BlockOp;
import com.neurolink.logic.aibuild.AiBuildRasterizer.BlockValidator;
import com.neurolink.logic.aibuild.AiBuildRasterizer.RasterResult;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class AiBuildRasterizerTest {
    private static final BlockValidator<String> STRING_VALIDATOR = new BlockValidator<>() {
        @Override
        public String resolve(String rawSpec) {
            BlockSpec spec = AiBuildBlockFilter.parseBlockSpec(rawSpec);
            if (spec == null) {
                return null;
            }
            if (AiBuildBlockFilter.isAirId(spec.blockId())) {
                return "minecraft:air";
            }
            if (AiBuildBlockFilter.isBlacklistedBlockId(spec.blockId()) || spec.blockId().equals("minecraft:fake_block")) {
                return null;
            }
            return spec.toStateString();
        }

        @Override
        public String air() {
            return "minecraft:air";
        }

        @Override
        public boolean isAir(String state) {
            return state == null || state.equals("minecraft:air");
        }

        @Override
        public String idOf(String state) {
            BlockSpec spec = AiBuildBlockFilter.parseBlockSpec(state);
            return spec != null ? spec.blockId() : "minecraft:air";
        }

        @Override
        public boolean matchesBlockId(String existing, String targetSpec) {
            BlockSpec target = AiBuildBlockFilter.parseBlockSpec(targetSpec);
            return target != null && idOf(existing).equals(target.blockId());
        }
    };

    @Test
    void expandsAllPrimitivesSortsBottomUpAndFiltersBlacklistedBlocks() {
        AiBuildPlan plan = new AiBuildPlan("test", List.of(
                new HollowBox(new LocalPos(0, 0, 0), new LocalPos(2, 2, 2),
                        "minecraft:oak_planks", "minecraft:cobblestone", "minecraft:spruce_planks"),
                new Cylinder(new LocalXZ(6, 6), 0, 1, 2, "minecraft:stone_bricks", true),
                new Fill(new LocalPos(1, 0, 1), new LocalPos(1, 0, 1), "minecraft:tnt"),
                new Fill(new LocalPos(1, 0, 1), new LocalPos(1, 0, 1), "minecraft:water"),
                new Fill(new LocalPos(1, 0, 1), new LocalPos(1, 0, 1), "minecraft:fake_block"),
                new Replace(new LocalPos(0, 0, 0), new LocalPos(2, 2, 2), "minecraft:oak_planks", "minecraft:dark_oak_planks"),
                new Clear(new LocalPos(1, 1, 0), new LocalPos(1, 1, 0)),
                new Place(new LocalPos(1, 3, 1), "minecraft:lantern")
        ), 0, 0);

        RasterResult<String> res = AiBuildRasterizer.rasterize(plan, 16, 12000, STRING_VALIDATOR, (x, y, z) -> "minecraft:air");
        assertEquals(3, res.skippedInvalidBlocks());
        assertEquals(0, res.truncatedBlocks());
        assertFalse(res.isEmpty());

        // Strictly sorted ascending by y
        for (int i = 1; i < res.operations().size(); i++) {
            assertTrue(res.operations().get(i).y() >= res.operations().get(i - 1).y());
        }

        Map<String, String> map = toMap(res.operations());
        assertEquals("minecraft:cobblestone", map.get("1,0,1"));
        assertEquals("minecraft:dark_oak_planks", map.get("0,1,0"));
        assertEquals("minecraft:air", map.get("1,1,0"));
        assertEquals("minecraft:spruce_planks", map.get("1,2,1"));
        assertEquals("minecraft:lantern", map.get("1,3,1"));
        // Hollow cylinder leaves center (6,0,6) unset
        assertNull(map.get("6,0,6"));
        assertEquals("minecraft:stone_bricks", map.get("8,0,6"));
        assertEquals("minecraft:stone_bricks", map.get("6,1,8"));
    }

    @Test
    void gableRoofComputesOppositeStairFacingsRidgeCapAndGableWalls() {
        AiBuildPlan planX = new AiBuildPlan("roofX", List.of(
                new GableRoof(new LocalPos(0, 2, 0), new LocalPos(3, 5, 4), "x",
                        "minecraft:oak_stairs", "minecraft:oak_planks")
        ), 0, 0);
        Map<String, String> rx = toMap(AiBuildRasterizer.rasterize(planX, 16, 1000, STRING_VALIDATOR, null).operations());
        assertEquals("minecraft:oak_stairs[facing=south,half=bottom]", rx.get("1,2,0"));
        assertEquals("minecraft:oak_stairs[facing=south,half=bottom]", rx.get("1,3,1"));
        assertEquals("minecraft:oak_planks", rx.get("1,4,2"));
        assertEquals("minecraft:oak_stairs[facing=north,half=bottom]", rx.get("1,3,3"));
        assertEquals("minecraft:oak_stairs[facing=north,half=bottom]", rx.get("1,2,4"));
        // Gable wall infill at end planes x=0 and x=3
        assertEquals("minecraft:oak_planks", rx.get("0,2,2"));
        assertEquals("minecraft:oak_planks", rx.get("3,3,2"));
        assertNull(rx.get("1,2,2"));

        AiBuildPlan planZ = new AiBuildPlan("roofZ", List.of(
                new GableRoof(new LocalPos(0, 1, 0), new LocalPos(4, 4, 2), "z",
                        "minecraft:spruce_stairs", "minecraft:spruce_planks")
        ), 0, 0);
        Map<String, String> rz = toMap(AiBuildRasterizer.rasterize(planZ, 16, 1000, STRING_VALIDATOR, null).operations());
        assertEquals("minecraft:spruce_stairs[facing=east,half=bottom]", rz.get("0,1,1"));
        assertEquals("minecraft:spruce_planks", rz.get("2,3,1"));
        assertEquals("minecraft:spruce_stairs[facing=west,half=bottom]", rz.get("4,1,1"));
    }

    @Test
    void enforcesMaxBlocksPerBuildCapAndBlacklistSafety() {
        assertTrue(AiBuildBlockFilter.isBlacklistedBlockId("minecraft:bedrock"));
        assertTrue(AiBuildBlockFilter.isBlacklistedBlockId("minecraft:tnt"));
        assertTrue(AiBuildBlockFilter.isBlacklistedBlockId("minecraft:water"));
        assertTrue(AiBuildBlockFilter.isBlacklistedBlockId("minecraft:lava"));
        assertTrue(AiBuildBlockFilter.isBlacklistedBlockId("minecraft:fire"));
        assertTrue(AiBuildBlockFilter.isBlacklistedBlockId("minecraft:command_block"));
        assertTrue(AiBuildBlockFilter.isBlacklistedBlockId("neurolink:sculk_grid_block"));
        // Decorative empty shells stay allowed
        assertFalse(AiBuildBlockFilter.isBlacklistedBlockId("minecraft:chest"));
        assertFalse(AiBuildBlockFilter.isBlacklistedBlockId("minecraft:oak_sign"));

        AiBuildPlan huge = new AiBuildPlan("huge", List.of(
                new Fill(new LocalPos(0, 0, 0), new LocalPos(9, 4, 9), "minecraft:stone")
        ), 0, 0);
        RasterResult<String> capped = AiBuildRasterizer.rasterize(huge, 16, 120, STRING_VALIDATOR, null);
        assertEquals(120, capped.operations().size());
        assertEquals(380, capped.truncatedBlocks());
    }

    @Test
    void expandsDoorPillarsWindowRowConeDomeAndGableOverhang() {
        AiBuildPlan plan = new AiBuildPlan("arch", List.of(
                new AiBuildPlan.Door(new LocalPos(4, 1, 6), "south", "minecraft:spruce_door"),
                new AiBuildPlan.Pillars(List.of(new LocalXZ(1, 1), new LocalXZ(7, 1)), 1, 3, "minecraft:oak_log"),
                new AiBuildPlan.WindowRow(new LocalPos(2, 2, 1), new LocalPos(6, 2, 1), "minecraft:glass_pane", "minecraft:oak_slab", 2),
                new GableRoof(new LocalPos(2, 4, 2), new LocalPos(5, 6, 4), "x", "minecraft:oak_stairs", "minecraft:oak_planks", true),
                new AiBuildPlan.Cone(new LocalXZ(11, 11), 1, 2, 3, "minecraft:stone_bricks", true),
                new AiBuildPlan.Dome(new LocalXZ(11, 5), 1, 2, "minecraft:quartz_block", true)
        ), 0, 0);

        Map<String, String> map = toMap(AiBuildRasterizer.rasterize(plan, 16, 2000, STRING_VALIDATOR, null).operations());
        // Door automatically emits matching lower & upper halves
        assertEquals("minecraft:spruce_door[facing=south,half=lower]", map.get("4,1,6"));
        assertEquals("minecraft:spruce_door[facing=south,half=upper]", map.get("4,2,6"));

        // Pillars
        assertEquals("minecraft:oak_log", map.get("1,1,1"));
        assertEquals("minecraft:oak_log", map.get("7,3,1"));

        // Window row at step 2 with sill below
        assertEquals("minecraft:glass_pane", map.get("2,2,1"));
        assertEquals("minecraft:oak_slab", map.get("2,1,1"));
        assertNull(map.get("3,2,1"));
        assertEquals("minecraft:glass_pane", map.get("4,2,1"));
        assertEquals("minecraft:glass_pane", map.get("6,2,1"));

        // Gable roof overhang extends 1 block past gable wall along ridge axis (x=1 and x=6)
        assertEquals("minecraft:oak_stairs[facing=south,half=bottom]", map.get("1,4,2"));
        assertEquals("minecraft:oak_stairs[facing=south,half=bottom]", map.get("6,4,2"));
        assertNull(map.get("1,4,3"));
        assertEquals("minecraft:oak_planks", map.get("2,4,3"));

        // Cone apex at (11,3,11) and hollow dome shell
        assertEquals("minecraft:stone_bricks", map.get("11,3,11"));
        assertNull(map.get("11,1,11"));
        assertEquals("minecraft:quartz_block", map.get("11,3,5"));
        assertNull(map.get("11,1,5"));
    }

    @Test
    void raisesDoorWithExteriorStepWhenRaisedFloorBlocksLowerHalf() {
        AiBuildPlan plan = new AiBuildPlan("double_floor", List.of(
                new Fill(new LocalPos(2, 0, 2), new LocalPos(10, 0, 11), "minecraft:stone_bricks"),
                new HollowBox(new LocalPos(3, 1, 3), new LocalPos(9, 4, 9), "minecraft:spruce_planks", "minecraft:oak_planks", null),
                new AiBuildPlan.Door(new LocalPos(6, 1, 9), "south", "minecraft:spruce_door")
        ), 0, 0);

        Map<String, String> map = toMap(AiBuildRasterizer.rasterize(plan, 16, 4000, STRING_VALIDATOR, null).operations());
        // Door lifted from y=1..2 to y=2..3 with matching threshold base and exterior bottom slab step
        assertEquals("minecraft:oak_planks", map.get("6,1,9"));
        assertEquals("minecraft:spruce_door[facing=south,half=lower]", map.get("6,2,9"));
        assertEquals("minecraft:spruce_door[facing=south,half=upper]", map.get("6,3,9"));
        assertEquals("minecraft:stone_brick_slab[type=bottom]", map.get("6,1,10"));
    }

    @Test
    void clearsVestibuleFallbackWhenCeilingPreventsRaisingDoor() {
        AiBuildPlan plan = new AiBuildPlan("low_ceiling", List.of(
                new Fill(new LocalPos(2, 0, 2), new LocalPos(8, 0, 9), "minecraft:stone_bricks"),
                new HollowBox(new LocalPos(3, 1, 3), new LocalPos(7, 3, 7), "minecraft:spruce_planks", "minecraft:oak_planks", "minecraft:oak_planks"),
                new AiBuildPlan.Door(new LocalPos(5, 1, 7), "south", "minecraft:spruce_door")
        ), 0, 0);

        Map<String, String> map = toMap(AiBuildRasterizer.rasterize(plan, 16, 4000, STRING_VALIDATOR, null).operations());
        // Ceiling at y=3 blocks lifting to y=2..3, so interior threshold (5,1,6) is carved open
        assertEquals("minecraft:spruce_door[facing=south,half=lower]", map.get("5,1,7"));
        assertEquals("minecraft:spruce_door[facing=south,half=upper]", map.get("5,2,7"));
        assertEquals("minecraft:air", map.get("5,1,6"));
    }

    @Test
    void leavesSingleFloorDoorUnchangedAndClearsThinStrayObstruction() {
        AiBuildPlan plan = new AiBuildPlan("single_floor", List.of(
                new Fill(new LocalPos(2, 0, 2), new LocalPos(8, 0, 9), "minecraft:stone_bricks"),
                new HollowBox(new LocalPos(3, 1, 3), new LocalPos(7, 4, 7), "minecraft:spruce_planks", null, null),
                new AiBuildPlan.Door(new LocalPos(5, 1, 7), "south", "minecraft:spruce_door"),
                new Place(new LocalPos(5, 1, 6), "minecraft:cobblestone")
        ), 0, 0);

        Map<String, String> map = toMap(AiBuildRasterizer.rasterize(plan, 16, 4000, STRING_VALIDATOR, null).operations());
        assertEquals("minecraft:spruce_door[facing=south,half=lower]", map.get("5,1,7"));
        assertEquals("minecraft:spruce_door[facing=south,half=upper]", map.get("5,2,7"));
        assertEquals("minecraft:air", map.get("5,1,6"));
        assertNull(map.get("5,1,8"));
    }

    @Test
    void everyRoofProducesBoundedRepeatableFurnishedRooms() {
        for (String roof : "gable hip cross_gable gambrel mansard pyramid cone dome curved flat shed butterfly".split(" ")) {
            String json = """
                    {"version":2,"style":"industrial","seed":72,"buildings":[
                    {"id":"hall","x":1,"z":1,"width":9,"depth":9,"floors":2,"roof":"%s","use":"forge"},
                    {"id":"study","attachTo":"hall","width":7,"depth":7,"use":"library"}]}
                    """.formatted(roof);
            var plan = AiBuildDslParser.parse(json,24,80);
            assertEquals(plan,AiBuildDslParser.parse(json,24,80));
            var result = AiBuildRasterizer.rasterize(plan,24,12000,STRING_VALIDATOR,null);
            var map = toMap(result.operations());
            assertEquals(0,result.skippedInvalidBlocks(),roof);
            assertEquals(0,result.truncatedBlocks());
            assertTrue(map.get("5,1,9").contains("door"));
            assertTrue(map.get("14,1,2").contains("bookshelf"));
            assertTrue(map.get("8,1,2").contains("blast_furnace"));
            assertEquals("minecraft:air",map.get("9,1,4"));
            for (int i=0;i<5;i++) {
                assertTrue(map.get("2,"+(i+1)+","+(7-i)).contains("stairs"));
                for (int j=2;j<=3;j++) assertEquals("minecraft:air",map.get("2,"+(i+j)+","+(7-i)));
            }
            assertTrue(result.nonAirBounds().maxY()>=10);
            assertTrue(result.nonAirBounds().maxX()<24);
        }
    }

    @Test
    void malformedWingsNeverPrintPartialStructures() {
        for (String wing : List.of("{\"id\":\"main\"}", "{\"attachTo\":\"missing\"}",
                "{\"id\":\"tower\",\"width\":65536}", "{\"id\":\"x\",\"x\":3}", "null")) {
            assertTrue(AiBuildDslParser.parse("{\"buildings\":[{},"+wing+"]}",24,80).isEmpty());
        }
    }

    private static Map<String, String> toMap(List<BlockOp<String>> ops) {
        Map<String, String> map = new HashMap<>();
        for (BlockOp<String> op : ops) {
            map.put(op.x() + "," + op.y() + "," + op.z(), op.state());
        }
        return map;
    }
}
