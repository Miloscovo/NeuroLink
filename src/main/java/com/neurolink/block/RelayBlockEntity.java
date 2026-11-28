package com.neurolink.block;

import com.neurolink.logic.RelayNetworkService;
import com.neurolink.registry.ModBlocks;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.BlockState;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/**
 * Block entity backing each Copper-Amethyst Relay, registering its coordinates in
 * {@link RelayNetworkService} while loaded in a server world.
 */
public class RelayBlockEntity extends BlockEntity {
    public RelayBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlocks.RELAY_BLOCK_ENTITY, pos, state);
    }

    @Override
    public void setWorld(World world) {
        super.setWorld(world);
        if (world instanceof ServerWorld serverWorld) {
            RelayNetworkService.registerRelay(serverWorld.getRegistryKey(), pos);
        }
    }

    @Override
    public void cancelRemoval() {
        super.cancelRemoval();
        if (world instanceof ServerWorld serverWorld) {
            RelayNetworkService.registerRelay(serverWorld.getRegistryKey(), pos);
        }
    }

    @Override
    public void markRemoved() {
        if (world instanceof ServerWorld serverWorld) {
            RelayNetworkService.unregisterRelay(serverWorld.getRegistryKey(), pos);
        }
        super.markRemoved();
    }
}
