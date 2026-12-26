package com.neurolink.fabric;

import com.neurolink.NeuroLinkMod;
import com.neurolink.block.NeuralChargerBlock;
import com.neurolink.command.NeuroLinkCommands;
import com.neurolink.logic.ConsciousnessStealthManager;
import com.neurolink.logic.DangerScanManager;
import com.neurolink.logic.NeuralProjectionManager;
import com.neurolink.logic.ProjectileTrackingManager;
import com.neurolink.logic.ProjectionProfileReloader;
import com.neurolink.logic.RemoteInteractManager;
import com.neurolink.logic.TelekinesisPullManager;
import com.neurolink.logic.TelekineticOperationManager;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;

/**
 * Connects Fabric API lifecycle, world, entity, command, and datapack events to common callbacks.
 */
public final class FabricEventBridge {
    private FabricEventBridge() {
    }

    public static void registerServerEvents() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                NeuroLinkCommands.register(dispatcher)
        );

        UseBlockCallback.EVENT.register(NeuralChargerBlock::onUseBlock);

        ProjectionProfileReloader reloader = new ProjectionProfileReloader();
        ResourceManagerHelper.get(PackType.SERVER_DATA).registerReloadListener(
                new SimpleSynchronousResourceReloadListener() {
                    @Override
                    public ResourceLocation getFabricId() {
                        return ProjectionProfileReloader.RELOADER_ID;
                    }

                    @Override
                    public void onResourceManagerReload(ResourceManager manager) {
                        reloader.onResourceManagerReload(manager);
                    }
                }
        );

        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resourceManager, success) ->
                NeuroLinkMod.onDatapackReloadEnd(server)
        );

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            NeuralProjectionManager.onServerTickEnd(server);
            ConsciousnessStealthManager.onServerTickEnd(server);
            TelekinesisPullManager.onServerTickEnd(server);
            TelekineticOperationManager.onServerTickEnd(server);
            RemoteInteractManager.onServerTickEnd(server);
            ProjectileTrackingManager.onServerTickEnd(server);
        });

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
                server.execute(() -> {
                    NeuroLinkMod.onPlayerJoinSync(handler.player);
                    NeuralProjectionManager.onPlayerJoin(handler.player);
                    TelekineticOperationManager.onPlayerJoin(handler.player);
                    ProjectileTrackingManager.onPlayerJoin(handler.player, server);
                })
        );

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            ConsciousnessStealthManager.onPlayerDisconnect(handler.player);
            DangerScanManager.onPlayerDisconnect(handler.player);
            NeuralProjectionManager.onPlayerDisconnect(handler.player);
            TelekinesisPullManager.onPlayerDisconnect(handler.player, server);
            TelekineticOperationManager.onPlayerDisconnect(handler.player);
            RemoteInteractManager.onPlayerDisconnect(handler.player);
            ProjectileTrackingManager.onPlayerDisconnect(handler.player);
        });

        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            ConsciousnessStealthManager.onServerStopping(server);
            DangerScanManager.onServerStopping(server);
            NeuralProjectionManager.onServerStopping(server);
            TelekinesisPullManager.onServerStopping(server);
            TelekineticOperationManager.onServerStopping(server);
            RemoteInteractManager.onServerStopping();
            ProjectileTrackingManager.onServerStopping();
        });

        ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register((player, origin, destination) -> {
            ConsciousnessStealthManager.onPlayerChangedDimension(player);
            NeuralProjectionManager.onPlayerChangedDimension(player);
            RemoteInteractManager.onPlayerChangedDimension(player);
            TelekineticOperationManager.onPlayerChangedDimension(player);
        });

        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            ConsciousnessStealthManager.onLivingDeath(entity);
            NeuralProjectionManager.onLivingDeath(entity);
            RemoteInteractManager.onLivingDeath(entity);
            TelekineticOperationManager.onLivingDeath(entity);
        });

        ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) ->
                TelekineticOperationManager.onPlayerRespawn(newPlayer)
        );

        ServerEntityEvents.ENTITY_LOAD.register(ProjectileTrackingManager::onEntityLoad);

        ServerEntityEvents.ENTITY_UNLOAD.register((entity, world) -> {
            NeuralProjectionManager.onEntityUnload(entity, world);
            ProjectileTrackingManager.onEntityUnload(entity);
            TelekinesisPullManager.onEntityUnload(entity);
            TelekineticOperationManager.onEntityUnload(entity, world);
        });

        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, blockEntity) ->
                ConsciousnessStealthManager.onBeforeBlockBreak(player)
        );
    }
}
