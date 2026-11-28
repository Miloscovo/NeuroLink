package com.neurolink;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SanityTest {
    @Test
    void modIdMatchesSpec() {
        assertEquals("neurolink", NeuroLinkMod.MOD_ID);
    }
}
