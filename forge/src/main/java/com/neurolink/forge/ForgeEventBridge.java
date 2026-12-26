package com.neurolink.forge;

import com.neurolink.NeuroLinkMod;
import com.neurolink.block.NeuralChargerBlock;
import com.neurolink.command.NeuroLinkCommands;
import com.neurolink.forge.capability.ForgeNeuralCapabilities;
import com.neurolink.forge.network.ForgeNetwork;
import com.neurolink.logic.ConsciousnessStealthManager;
import com.neurolink.logic.DangerScanManager;
import com.neurolink.logic.NeuralProjectionManager;
import com.neurolink.logic.ProjectileTrackingManager;
import com.neurolink.logic.ProjectionProfileReloader;
import com.neurolink.logic.RemoteInteractManager;
import com.neurolink.logic.TelekinesisPullManager;
import com.neurolink.logic.TelekineticOperationManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.event.AttachCapabilitiesEvent;
import net.minecraftforge.event.OnDatapackSyncEvent;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;

/**
 * Connects Forge event bus callbacks to common NeuroLink lifecycle handlers.
 */
public final class ForgeEventBridge {
    private ForgeEventBridge() {
    }

    public static void register(IEventBus forgeBus) {
        forgeBus.addGenericListener(Entity.class, ForgeNeuralCapabilities::attachCapabilities);
        forgeBus.addListener(ForgeNeuralCapabilities::onPlayerClone);
        forgeBus.addListener(ForgeNeuralCapabilities::onStartTracking);

        forgeBus.addListener((RegisterCommandsEvent event) ->
                NeuroLinkCommands.register(event.getDispatcher())
        );

        forgeBus.addListener((PlayerInteractEvent.RightClickBlock event) -> {
            InteractionResult result = NeuralChargerBlock.onUseBlock(
                    event.getEntity(), event.getLevel(), event.getHand(), event.getHitVec()
            );
            if (result != InteractionResult.PASS) {
                event.setCancellationResult(result);
                event.setCanceled(true);
            }
        });

        forgeBus.addListener((AddReloadListenerEvent event) ->
                event.addListener(new ProjectionProfileReloader())
        );

        forgeBus.addListener((OnDatapackSyncEvent event) -> {
            ServerPlayer player = event.getPlayer();
            if (player == null) {
                NeuroLinkMod.onDatapackReloadEnd(event.getPlayerList().getServer());
            } else {
                NeuroLinkMod.onPlayerJoinSync(player);
            }
        });

        forgeBus.addListener((TickEvent.ServerTickEvent event) -> {
            if (event.phase != TickEvent.Phase.END) {
                return;
            }
            var server = event.getServer();
            NeuralProjectionManager.onServerTickEnd(server);
            ConsciousnessStealthManager.onServerTickEnd(server);
            TelekinesisPullManager.onServerTickEnd(server);
            TelekineticOperationManager.onServerTickEnd(server);
            RemoteInteractManager.onServerTickEnd(server);
            ProjectileTrackingManager.onServerTickEnd(server);
        });

        forgeBus.addListener((PlayerEvent.PlayerLoggedInEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player && player.getServer() != null) {
                ForgeNetwork.syncPlayerNeural(player);
                NeuralProjectionManager.onPlayerJoin(player);
                TelekineticOperationManager.onPlayerJoin(player);
                ProjectileTrackingManager.onPlayerJoin(player, player.getServer());
            }
        });

        forgeBus.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player && player.getServer() != null) {
                ConsciousnessStealthManager.onPlayerDisconnect(player);
                DangerScanManager.onPlayerDisconnect(player);
                NeuralProjectionManager.onPlayerDisconnect(player);
                TelekinesisPullManager.onPlayerDisconnect(player, player.getServer());
                TelekineticOperationManager.onPlayerDisconnect(player);
                RemoteInteractManager.onPlayerDisconnect(player);
                ProjectileTrackingManager.onPlayerDisconnect(player);
            }
        });

        forgeBus.addListener((ServerStoppingEvent event) -> {
            var server = event.getServer();
            ConsciousnessStealthManager.onServerStopping(server);
            DangerScanManager.onServerStopping(server);
            NeuralProjectionManager.onServerStopping(server);
            TelekinesisPullManager.onServerStopping(server);
            TelekineticOperationManager.onServerStopping(server);
            RemoteInteractManager.onServerStopping();
            ProjectileTrackingManager.onServerStopping();
        });

        forgeBus.addListener((PlayerEvent.PlayerChangedDimensionEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                ConsciousnessStealthManager.onPlayerChangedDimension(player);
                NeuralProjectionManager.onPlayerChangedDimension(player);
                RemoteInteractManager.onPlayerChangedDimension(player);
                TelekineticOperationManager.onPlayerChangedDimension(player);
                ForgeNetwork.syncPlayerNeural(player);
            }
        });

        forgeBus.addListener((PlayerEvent.PlayerRespawnEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                TelekineticOperationManager.onPlayerRespawn(player);
                ForgeNetwork.syncPlayerNeural(player);
            }
        });

        forgeBus.addListener(EventPriority.LOWEST, (LivingDeathEvent event) -> {
            if (event.getEntity().level().isClientSide) {
                return;
            }
            var entity = event.getEntity();
            ConsciousnessStealthManager.onLivingDeath(entity);
            NeuralProjectionManager.onLivingDeath(entity);
            RemoteInteractManager.onLivingDeath(entity);
            TelekineticOperationManager.onLivingDeath(entity);
        });

        forgeBus.addListener((EntityJoinLevelEvent event) -> {
            if (event.getLevel() instanceof ServerLevel sw) {
                ProjectileTrackingManager.onEntityLoad(event.getEntity(), sw);
            }
        });

        forgeBus.addListener((EntityLeaveLevelEvent event) -> {
            if (event.getLevel() instanceof ServerLevel sw) {
                var entity = event.getEntity();
                NeuralProjectionManager.onEntityUnload(entity, sw);
                ProjectileTrackingManager.onEntityUnload(entity);
                TelekinesisPullManager.onEntityUnload(entity);
                TelekineticOperationManager.onEntityUnload(entity, sw);
            }
        });

        forgeBus.addListener((BlockEvent.BreakEvent event) -> {
            if (!ConsciousnessStealthManager.onBeforeBlockBreak(event.getPlayer())) {
                event.setCanceled(true);
            }
        });
    }
}
