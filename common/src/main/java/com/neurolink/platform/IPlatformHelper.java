package com.neurolink.platform;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;

import java.nio.file.Path;

/**
 * Minimal platform helper SPI for loader identity, config paths, environment checks,
 * and active block-break permission events.
 */
public interface IPlatformHelper {
    String getPlatformName();

    Path getConfigDirectory();

    boolean isClientSide();

    boolean isDevelopmentEnvironment();

    boolean fireBlockBreakBefore(ServerLevel level, ServerPlayer player, BlockPos pos, BlockState state);
}
