package com.neurolink.logic;

import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class RemoteInteractBindingsTest {
    @Test
    void toggleBindingCapsAtSixMatchesDoubleChestPartnerAndUnbindsCleanly() {
        List<RemoteInteractBindings.BoundTarget> list = List.of();
        String dim = "minecraft:overworld";

        for (int i = 0; i < RemoteInteractBindings.MAX_BINDINGS; i++) {
            RemoteInteractBindings.ToggleResult added = RemoteInteractBindings.toggleBinding(
                    list,
                    dim,
                    new BlockPos(i * 4, 64, 0),
                    null,
                    "minecraft:chest"
            );
            assertEquals(RemoteInteractBindings.ToggleOutcome.BOUND, added.outcome());
            list = added.updated();
        }
        assertEquals(6, list.size());

        // 7th distinct target must fail with FULL without overwriting existing bindings
        RemoteInteractBindings.ToggleResult fullResult = RemoteInteractBindings.toggleBinding(
                list,
                dim,
                new BlockPos(100, 64, 0),
                null,
                "minecraft:barrel"
        );
        assertEquals(RemoteInteractBindings.ToggleOutcome.FULL, fullResult.outcome());
        assertEquals(6, fullResult.updated().size());

        // Toggling via double-chest partner pos removes the bound first entry cleanly
        RemoteInteractBindings.ToggleResult partnerUnbind = RemoteInteractBindings.toggleBinding(
                list,
                dim,
                new BlockPos(1, 64, 0),
                new BlockPos(0, 64, 0),
                "minecraft:chest"
        );
        assertEquals(RemoteInteractBindings.ToggleOutcome.UNBOUND, partnerUnbind.outcome());
        assertEquals(5, partnerUnbind.updated().size());
        assertEquals(new BlockPos(0, 64, 0), partnerUnbind.affected().pos());

        // Direct index removal rejects out-of-bounds cleanly
        List<RemoteInteractBindings.BoundTarget> unchanged = RemoteInteractBindings.removeAt(partnerUnbind.updated(), 9);
        assertEquals(5, unchanged.size());
        List<RemoteInteractBindings.BoundTarget> shrunk = RemoteInteractBindings.removeAt(unchanged, 0);
        assertEquals(4, shrunk.size());
        assertEquals(new BlockPos(8, 64, 0), shrunk.get(0).pos());
    }

    @Test
    void differentDimensionsKeepIndependentPositions() {
        RemoteInteractBindings.ToggleResult overworld = RemoteInteractBindings.toggleBinding(
                List.of(), "minecraft:overworld", new BlockPos(10, 64, 10), null, "minecraft:chest"
        );
        RemoteInteractBindings.ToggleResult nether = RemoteInteractBindings.toggleBinding(
                overworld.updated(), "minecraft:the_nether", new BlockPos(10, 64, 10), null, "minecraft:ender_chest"
        );
        assertEquals(RemoteInteractBindings.ToggleOutcome.BOUND, nether.outcome());
        assertEquals(2, nether.updated().size());
        assertEquals(0, RemoteInteractBindings.findBindingIndex(nether.updated(), "minecraft:overworld", new BlockPos(10, 64, 10), null));
        assertEquals(1, RemoteInteractBindings.findBindingIndex(nether.updated(), "minecraft:the_nether", new BlockPos(10, 64, 10), null));
        assertEquals(-1, RemoteInteractBindings.findBindingIndex(nether.updated(), "minecraft:the_end", new BlockPos(10, 64, 10), null));
    }

    @Test
    void customMaxBindingsSupportsUpToTwelveAndPreservesExcessBindingsReadOnlyWhenLowered() {
        List<RemoteInteractBindings.BoundTarget> list = List.of();
        for (int i = 0; i < 10; i++) {
            RemoteInteractBindings.ToggleResult res = RemoteInteractBindings.toggleBinding(
                    list, "minecraft:overworld", new BlockPos(i * 3, 64, 0), null, "minecraft:chest", 10
            );
            assertEquals(RemoteInteractBindings.ToggleOutcome.BOUND, res.outcome());
            list = res.updated();
        }
        assertEquals(10, list.size());

        // When server lowers limit to 4, adding a new target fails with FULL while existing 10 stay intact
        RemoteInteractBindings.ToggleResult blockedAdd = RemoteInteractBindings.toggleBinding(
                list, "minecraft:overworld", new BlockPos(99, 64, 0), null, "minecraft:barrel", 4
        );
        assertEquals(RemoteInteractBindings.ToggleOutcome.FULL, blockedAdd.outcome());
        assertEquals(10, blockedAdd.updated().size());

        // Existing entries remain cleanly unbindable even while over capacity
        RemoteInteractBindings.ToggleResult unbindOld = RemoteInteractBindings.toggleBinding(
                list, "minecraft:overworld", new BlockPos(0, 64, 0), null, "minecraft:chest", 4
        );
        assertEquals(RemoteInteractBindings.ToggleOutcome.UNBOUND, unbindOld.outcome());
        assertEquals(9, unbindOld.updated().size());
    }
}
