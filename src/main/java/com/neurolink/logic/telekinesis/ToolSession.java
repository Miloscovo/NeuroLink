package com.neurolink.logic.telekinesis;

import net.minecraft.registry.RegistryKey;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.UUID;

/**
 * Per-player runtime state for an active remote telekinetic work tool.
 */
public final class ToolSession {
    public final RegistryKey<World> dimensionKey;
    public BlockPos targetBlockPos;
    public Vec3d lockedWorkPos;
    public Direction targetSide = Direction.UP;
    public UUID targetEntityUuid;
    public boolean hoeCropMode;
    public float breakProgress;
    public int hoverTicks;
    public BlockPos activeCrackPos;
    public int standbySlotIndex;
    public int standbyRecoveryTicks;

    public ToolSession(RegistryKey<World> dimensionKey) {
        this.dimensionKey = dimensionKey;
    }
}
