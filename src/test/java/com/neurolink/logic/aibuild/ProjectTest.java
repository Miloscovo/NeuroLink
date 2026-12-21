package com.neurolink.logic.aibuild;

import com.neurolink.logic.VirtualSpaceState;
import net.minecraft.nbt.NbtCompound;
import org.junit.jupiter.api.Test;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class ProjectTest {
    @Test void independentSlotsSurviveSave() {
        var state=new VirtualSpaceState();
        var id=UUID.randomUUID();
        var active=new VirtualSpaceState.ActiveBuildData(0,4,64,5,9,6,9,true);
        assertEquals(0,state.getOrAllocateSlot(id));
        state.setActiveBuild(id,active);
        assertEquals(1,state.switchProject(id,2));
        assertNull(state.getActiveBuild(id));
        var restored=VirtualSpaceState.readFromNbt(state.writeNbt(new NbtCompound()));
        assertEquals(2,restored.project(id));
        assertEquals(0,restored.switchProject(id,0));
        assertEquals(active,restored.getActiveBuild(id));
        assertEquals(1,restored.switchProject(id,2));
        assertNull(restored.getActiveBuild(id));
        assertEquals(2,restored.getOrAllocateSlot(UUID.randomUUID()));
        assertThrows(IllegalArgumentException.class,()->restored.switchProject(id,6));
    }

    @Test void attachmentHandlesAllDirectionsAndFindsFreeWalls() {
        for (String side:new String[]{"north","east","south","west","auto"}) {
            String raw="""
                    {"buildings":[{"id":"main","x":9,"z":9,"width":9,"depth":9},
                    {"id":"annex","attachTo":"main","anchor":"%s","offset":1,"use":"library"}]}
                    """.formatted(side);
            assertFalse(AiBuildDslParser.parse(raw,32,80).isEmpty(),side);
        }
        String plan="""
                {"buildings":[{"id":"main","x":9,"z":9,"width":9,"depth":9},
                {"id":"a","anchor":"auto","attachTo":"main"},
                {"id":"b","anchor":"east","attachTo":"main","offset":0}]}
                """;
        assertFalse(AiBuildDslParser.parse(plan,32,80).isEmpty());
    }
}
