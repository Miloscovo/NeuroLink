package com.neurolink.logic.aibuild;

import com.neurolink.logic.aibuild.AiBuildRasterizer.BlockValidator;
import com.neurolink.logic.aibuild.AiSceneSummarizer.SceneSummary;
import com.neurolink.logic.aibuild.AiUndoStack.Snapshot;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AiSceneSummarizerTest {
    private static final BlockValidator<String> VAL = new BlockValidator<>() {
        @Override
        public String resolve(String rawSpec) {
            return rawSpec;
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
            return state == null ? "minecraft:air" : state;
        }

        @Override
        public boolean matchesBlockId(String existing, String targetSpec) {
            return idOf(existing).equals(targetSpec);
        }
    };

    @Test
    void summarizesBoundsMaterialsHeightBandsAndClamping() {
        String[][][] grid = new String[6][6][6];
        for (int x = 1; x <= 3; x++) {
            for (int z = 1; z <= 3; z++) {
                grid[x][0][z] = "minecraft:cobblestone";
                grid[x][3][z] = "minecraft:spruce_planks";
            }
        }
        grid[1][1][1] = "minecraft:oak_planks";
        grid[3][1][1] = "minecraft:oak_planks";
        grid[1][2][1] = "minecraft:oak_planks";
        grid[3][2][3] = "minecraft:glass_pane";

        SceneSummary summary = AiSceneSummarizer.summarize(
                6, 6, 6, 5,
                (x, y, z) -> grid[x][y][z] != null ? grid[x][y][z] : "minecraft:air",
                VAL,
                List.of("fill [1,0,1]->[3,0,3] minecraft:cobblestone")
        );

        assertTrue(summary.clampedToMaxBuildSize());
        assertEquals(5, summary.scanSizeX());
        assertEquals(22, summary.totalNonAir());
        assertEquals(1, summary.bounds().minX());
        assertEquals(0, summary.bounds().minY());
        assertEquals(1, summary.bounds().minZ());
        assertEquals(3, summary.bounds().maxX());
        assertEquals(3, summary.bounds().maxY());
        assertEquals(3, summary.bounds().maxZ());

        assertEquals("minecraft:cobblestone", summary.topMaterials().get(0).blockId());
        assertEquals(9, summary.topMaterials().get(0).count());
        assertEquals(3, summary.heightBands().size());

        String text = summary.toPromptText();
        assertTrue(text.contains("clamped to maxBuildSize"));
        assertTrue(text.contains("minecraft:cobblestone: 9"));
        assertTrue(text.contains("ASCII legend:"));
        assertTrue(text.contains("Top-down slice"));
        assertTrue(text.contains("Facade South(+Z)"));
        assertTrue(text.contains("Facade North(-Z)"));
        assertTrue(text.contains("Facade East(+X)"));
        assertTrue(text.contains("Facade West(-X)"));
        assertTrue(text.contains("Previous AI primitives:"));
        assertEquals('D', AiSceneSummarizer.classifyCell("minecraft:spruce_door", VAL));
        assertEquals('W', AiSceneSummarizer.classifyCell("minecraft:glass_pane", VAL));
        assertEquals('L', AiSceneSummarizer.classifyCell("minecraft:lantern", VAL));
        assertEquals('S', AiSceneSummarizer.classifyCell("minecraft:oak_stairs", VAL));
        assertEquals('#', AiSceneSummarizer.classifyCell("minecraft:stone_bricks", VAL));
    }

    @Test
    void undoStackCapsAtThreeSnapshotsAndRestoresLifoOrder() {
        AiUndoStack<String> stack = new AiUndoStack<>();
        assertTrue(stack.isEmpty());
        assertNull(stack.pop());

        for (int i = 1; i <= 4; i++) {
            stack.push(new Snapshot<>(
                    true, i, 0, 64, 0, 1, 1, 1,
                    List.of("minecraft:air", "block_" + i),
                    new int[]{1},
                    List.of("step_" + i)
            ));
        }

        assertEquals(3, stack.size());
        Snapshot<String> top = stack.pop();
        assertEquals(4, top.renderedVersion());
        assertEquals("block_4", top.stateAt(0, 0, 0, "minecraft:air"));
        assertEquals(List.of("step_4"), top.previousHistory());

        assertEquals(3, stack.pop().renderedVersion());
        assertEquals(2, stack.pop().renderedVersion());
        assertNull(stack.pop());
    }
}
