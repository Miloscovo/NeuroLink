package com.neurolink.logic.telekinesis;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Per-player runtime state for an active remote telekinetic work tool.
 */
public final class ToolSession {
    public final ResourceKey<Level> dimensionKey;
    public BlockPos targetBlockPos;
    public Vec3 lockedWorkPos;
    public Direction targetSide = Direction.UP;
    public UUID targetEntityUuid;
    public boolean hoeCropMode;
    public float breakProgress;
    public int hoverTicks;
    public BlockPos activeCrackPos;
    public int standbySlotIndex;
    public int standbyRecoveryTicks;

    public ToolSession(ResourceKey<Level> dimensionKey) {
        this.dimensionKey = dimensionKey;
    }
}
