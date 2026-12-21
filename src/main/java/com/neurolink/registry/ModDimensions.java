package com.neurolink.registry;

import com.neurolink.logic.VirtualSpaceRules;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.world.World;

/**
 * Defines custom dimension registry keys for NeuroLink.
 */
public final class ModDimensions {
    public static final RegistryKey<World> VIRTUAL_SPACE_WORLD = RegistryKey.of(
            RegistryKeys.WORLD,
            VirtualSpaceRules.DIMENSION_ID
    );

    private ModDimensions() {
    }

    public static void register() {
    }
}
