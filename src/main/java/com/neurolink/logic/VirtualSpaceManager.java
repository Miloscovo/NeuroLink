package com.neurolink.logic;

import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.config.NeuroLinkConfigManager;
import com.neurolink.entity.NeuralBodyEntity;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.logic.VirtualSpaceRules.DiveEntryCheck;
import com.neurolink.logic.VirtualSpaceRules.SpawnCoord;
import com.neurolink.network.ModNetworking;
import com.neurolink.registry.ModDimensions;
import com.neurolink.registry.ModEntities;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.entity.Entity;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Identifier;
import net.minecraft.util.TypedActionResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages Virtual Space neural diving lifecycle: surrogate NeuralBodyEntity spawning,
 * chunk ticket retention, flight grant/restore, per-second power drain, boundary clamping,
 * read-only dimension protection, and safe exit/death/crash recovery.
 */
public final class VirtualSpaceManager {
    public static final ChunkTicketType<ChunkPos> DIVE_BODY_TICKET = ChunkTicketType.create(
            "neurolink_dive_body",
            Comparator.comparingLong(ChunkPos::toLong)
    );

    private record DiveTicketRecord(RegistryKey<World> worldKey, ChunkPos chunkPos, Vec3d fallbackPos, float yaw, float pitch) {
    }

    private static final Map<UUID, DiveTicketRecord> ACTIVE_TICKETS = new ConcurrentHashMap<>();

    private VirtualSpaceManager() {
    }

    public static boolean isInVirtualSpace(World world) {
        return world != null && world.getRegistryKey().equals(ModDimensions.VIRTUAL_SPACE_WORLD);
    }

    public static boolean isInVirtualSpace(Entity entity) {
        return entity != null && isInVirtualSpace(entity.getWorld());
    }

    public static void registerEvents() {
        ServerTickEvents.END_SERVER_TICK.register(VirtualSpaceManager::tickServer);

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
                server.execute(() -> recoverOrSyncOnJoin(handler.player))
        );

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
                exitVirtualSpace(handler.player, false, true)
        );

        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            for (ServerPlayerEntity player : List.copyOf(server.getPlayerManager().getPlayerList())) {
                exitVirtualSpace(player, false, true);
            }
            ACTIVE_TICKETS.clear();
        });

        ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register((player, origin, destination) -> {
            PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
            if (origin.getRegistryKey().equals(ModDimensions.VIRTUAL_SPACE_WORLD)
                    && !destination.getRegistryKey().equals(ModDimensions.VIRTUAL_SPACE_WORLD)
                    && comp.isDivingVirtualSpace()) {
                cleanupExternalDimensionEscape(player, comp);
            }
        });

        // Fatal damage while diving returns the player to their reality body before death drops resolve
        ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
            if (entity instanceof ServerPlayerEntity player) {
                PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
                if (comp.isDivingVirtualSpace() || isInVirtualSpace(player)) {
                    exitVirtualSpace(player, true, false);
                }
            }
            return true;
        });

        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (entity instanceof ServerPlayerEntity player) {
                PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
                if (comp.isDivingVirtualSpace()) {
                    cleanupExternalDimensionEscape(player, comp);
                }
            } else if (entity instanceof NeuralBodyEntity body && body.getWorld() instanceof ServerWorld sw) {
                body.getOwnerUuid().ifPresent(uuid -> {
                    ServerPlayerEntity owner = sw.getServer().getPlayerManager().getPlayer(uuid);
                    if (owner != null && ModComponents.PLAYER_NEURAL.get(owner).isDivingVirtualSpace()) {
                        exitVirtualSpace(owner, false, false);
                    }
                });
            }
        });

        // Strict anti-grief / read-only isolation inside neurolink:virtual_space
        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, blockEntity) -> !isInVirtualSpace(world));
        AttackBlockCallback.EVENT.register((player, world, hand, pos, direction) ->
                isInVirtualSpace(world) ? ActionResult.FAIL : ActionResult.PASS);
        UseBlockCallback.EVENT.register((player, world, hand, hitResult) ->
                isInVirtualSpace(world) ? ActionResult.FAIL : ActionResult.PASS);
        UseItemCallback.EVENT.register((player, world, hand) ->
                isInVirtualSpace(world)
                        ? TypedActionResult.fail(player.getStackInHand(hand))
                        : TypedActionResult.pass(player.getStackInHand(hand)));
        AttackEntityCallback.EVENT.register((player, world, hand, entity, hitResult) ->
                isInVirtualSpace(world) ? ActionResult.FAIL : ActionResult.PASS);
        UseEntityCallback.EVENT.register((player, world, hand, entity, hitResult) ->
                isInVirtualSpace(world) ? ActionResult.FAIL : ActionResult.PASS);
    }

    public static void onEquipmentChanged(ServerPlayerEntity player) {
        if (player == null) {
            return;
        }
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        if (!comp.isDivingVirtualSpace() && !isInVirtualSpace(player)) {
            return;
        }
        if (!hasValidDiveEquipment(player, comp)) {
            exitVirtualSpace(player, false, false);
        }
    }

    public static void toggleDive(ServerPlayerEntity player) {
        if (player == null || player.isDisconnected()) {
            return;
        }
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        if (comp.isDivingVirtualSpace() || isInVirtualSpace(player)) {
            exitVirtualSpace(player, false, false);
            return;
        }

        ItemStack equipped = comp.getEquippedInterface();
        DiveEntryCheck check = VirtualSpaceRules.evaluateDiveEntry(
                equipped,
                comp.isProjecting(),
                player.isSpectator(),
                isInVirtualSpace(player),
                player.isCreative()
        );
        switch (check) {
            case ALREADY_DIVING -> {
                exitVirtualSpace(player, false, false);
                return;
            }
            case PROJECTING_MOB -> {
                player.sendMessage(Text.translatable("message.neurolink.dive_while_projecting"), true);
                return;
            }
            case SPECTATOR -> {
                return;
            }
            case MISSING_INTERFACE_OR_TIER -> {
                player.sendMessage(Text.translatable("message.neurolink.dive_need_t2"), true);
                return;
            }
            case NO_ENERGY -> {
                player.sendMessage(Text.translatable("message.neurolink.dive_no_energy"), true);
                return;
            }
            case MISSING_CHIP -> {
                player.sendMessage(Text.translatable("message.neurolink.dive_missing_chip"), true);
                return;
            }
            case VALID -> {
            }
        }

        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        ServerWorld virtualWorld = server.getWorld(ModDimensions.VIRTUAL_SPACE_WORLD);
        if (virtualWorld == null) {
            player.sendMessage(Text.translatable("message.neurolink.virtual_space_unavailable"), true);
            return;
        }

        if (comp.hasActiveTool()) {
            TelekineticOperationManager.recallTool(player, true, null);
        }

        ServerWorld originWorld = player.getServerWorld();
        Vec3d originPos = player.getPos();
        float originYaw = player.getYaw();
        float originPitch = player.getPitch();

        // Spawn reality surrogate body + force-tick its 1x1 chunk
        NeuralBodyEntity body = new NeuralBodyEntity(ModEntities.NEURAL_BODY, originWorld);
        body.refreshPositionAndAngles(originPos.x, originPos.y, originPos.z, originYaw, 32.0f);
        body.setBodyYaw(originYaw);
        body.setHeadYaw(originYaw);
        body.copyPlayerAppearance(player);
        originWorld.spawnEntity(body);

        ChunkPos bodyChunk = new ChunkPos(BlockPos.ofFloored(originPos));
        originWorld.getChunkManager().addTicket(DIVE_BODY_TICKET, bodyChunk, 2, bodyChunk);
        ACTIVE_TICKETS.put(player.getUuid(), new DiveTicketRecord(
                originWorld.getRegistryKey(), bodyChunk, originPos, originYaw, originPitch
        ));

        VirtualSpaceState stateStore = VirtualSpaceState.get(server);
        int slotIndex = stateStore.getOrAllocateSlot(player.getUuid());

        boolean wasAllowFlying = player.getAbilities().allowFlying;
        boolean wasFlying = player.getAbilities().flying;
        comp.beginVirtualDive(
                originWorld.getRegistryKey().getValue().toString(),
                originPos.x, originPos.y, originPos.z,
                originYaw, originPitch,
                body.getUuid(),
                wasAllowFlying,
                wasFlying,
                slotIndex
        );
        comp.sync();

        // Sync player's virtual imprint build before landing
        SpatialImprintManager.syncBuildOnEntry(virtualWorld, player, stateStore, slotIndex);

        SpawnCoord spawn = VirtualSpaceRules.computeSpawnCoord(slotIndex);
        virtualWorld.getChunk(BlockPos.ofFloored(spawn.x(), spawn.y(), spawn.z()));

        player.closeHandledScreen();
        player.extinguish();
        player.fallDistance = 0.0f;
        player.setVelocity(Vec3d.ZERO);
        player.teleport(virtualWorld, spawn.x(), spawn.y(), spawn.z(), originYaw, 0.0f);

        player.getAbilities().allowFlying = true;
        player.getAbilities().flying = true;
        player.sendAbilitiesUpdate();

        originWorld.playSound(null, BlockPos.ofFloored(originPos), SoundEvents.BLOCK_SCULK_SHRIEKER_SHRIEK,
                SoundCategory.PLAYERS, 0.45f, 1.35f);
        ModNetworking.sendVirtualSpaceState(player, true, slotIndex);
        player.sendMessage(Text.translatable("message.neurolink.dive_started"), true);
    }

    public static void exitVirtualSpace(ServerPlayerEntity player, boolean dyingNow, boolean silentDisconnect) {
        if (player == null) {
            return;
        }
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        DiveTicketRecord ticket = ACTIVE_TICKETS.remove(player.getUuid());
        if (!comp.isDivingVirtualSpace() && ticket == null && !isInVirtualSpace(player)) {
            return;
        }

        MinecraftServer server = player.getServer();
        ServerWorld returnWorld = resolveReturnWorld(server, comp, ticket);
        Vec3d returnPos = resolveReturnPos(returnWorld, comp, ticket);
        float returnYaw = comp.getDiveReturnYaw();
        float returnPitch = comp.getDiveReturnPitch();
        if (ticket != null && comp.getDiveReturnDim().isEmpty()) {
            returnYaw = ticket.yaw();
            returnPitch = ticket.pitch();
        }

        UUID bodyUuid = comp.getDiveBodyEntityUuid();
        if (bodyUuid != null && server != null) {
            for (ServerWorld sw : server.getWorlds()) {
                Entity entity = sw.getEntity(bodyUuid);
                if (entity instanceof NeuralBodyEntity body) {
                    returnWorld = sw;
                    returnPos = body.getPos();
                    returnYaw = body.getYaw();
                    body.discard();
                    break;
                }
            }
        }
        if (ticket != null && server != null) {
            ServerWorld tw = server.getWorld(ticket.worldKey());
            if (tw != null) {
                tw.getChunkManager().removeTicket(DIVE_BODY_TICKET, ticket.chunkPos(), 2, ticket.chunkPos());
            }
        }

        boolean restoreAllowFlying = player.isCreative() || player.isSpectator() || comp.wasDiveAllowFlying();
        boolean restoreFlying = (player.isCreative() || player.isSpectator())
                ? comp.wasDiveFlying()
                : (restoreAllowFlying && comp.wasDiveFlying());

        comp.clearVirtualDiveState();
        comp.setBodyAttackAlertTicks(0);

        player.getAbilities().allowFlying = restoreAllowFlying;
        player.getAbilities().flying = restoreFlying;
        player.extinguish();
        player.fallDistance = 0.0f;
        player.setVelocity(Vec3d.ZERO);
        if (player.networkHandler != null && !dyingNow || player.networkHandler != null && returnWorld != player.getWorld()) {
            player.teleport(returnWorld, returnPos.x, returnPos.y, returnPos.z, returnYaw, returnPitch);
        } else {
            player.refreshPositionAndAngles(returnPos.x, returnPos.y, returnPos.z, returnYaw, returnPitch);
        }
        player.sendAbilitiesUpdate();
        comp.sync();

        if (!player.isDisconnected()) {
            ModNetworking.sendVirtualSpaceState(player, false, comp.getVirtualSpaceSlot());
            if (!dyingNow && !silentDisconnect) {
                returnWorld.playSound(null, player.getBlockPos(), SoundEvents.BLOCK_AMETHYST_BLOCK_RESONATE,
                        SoundCategory.PLAYERS, 0.65f, 0.95f);
                player.sendMessage(Text.translatable("message.neurolink.dive_exited"), true);
            }
        }
    }

    private static void cleanupExternalDimensionEscape(ServerPlayerEntity player, PlayerNeuralComponent comp) {
        DiveTicketRecord ticket = ACTIVE_TICKETS.remove(player.getUuid());
        MinecraftServer server = player.getServer();
        if (ticket != null && server != null) {
            ServerWorld tw = server.getWorld(ticket.worldKey());
            if (tw != null) {
                tw.getChunkManager().removeTicket(DIVE_BODY_TICKET, ticket.chunkPos(), 2, ticket.chunkPos());
            }
        }
        UUID bodyUuid = comp.getDiveBodyEntityUuid();
        if (bodyUuid != null && server != null) {
            for (ServerWorld sw : server.getWorlds()) {
                Entity e = sw.getEntity(bodyUuid);
                if (e instanceof NeuralBodyEntity body) {
                    body.discard();
                    break;
                }
            }
        }
        boolean allowFly = player.isCreative() || player.isSpectator() || comp.wasDiveAllowFlying();
        player.getAbilities().allowFlying = allowFly;
        player.getAbilities().flying = allowFly && comp.wasDiveFlying();
        comp.clearVirtualDiveState();
        player.sendAbilitiesUpdate();
        comp.sync();
        if (!player.isDisconnected()) {
            ModNetworking.sendVirtualSpaceState(player, false, comp.getVirtualSpaceSlot());
        }
    }

    private static void recoverOrSyncOnJoin(ServerPlayerEntity player) {
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        if (comp.isDivingVirtualSpace() || isInVirtualSpace(player)) {
            exitVirtualSpace(player, false, true);
        } else {
            ModNetworking.sendVirtualSpaceState(player, false, comp.getVirtualSpaceSlot());
        }
    }

    private static void tickServer(MinecraftServer server) {
        for (ServerPlayerEntity player : List.copyOf(server.getPlayerManager().getPlayerList())) {
            tickPlayer(server, player);
        }
    }

    private static void tickPlayer(MinecraftServer server, ServerPlayerEntity player) {
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        if (!comp.isDivingVirtualSpace()) {
            if (isInVirtualSpace(player)) {
                exitVirtualSpace(player, false, true);
            }
            return;
        }

        if (!player.isAlive() || !isInVirtualSpace(player) || !hasValidDiveEquipment(player, comp)) {
            exitVirtualSpace(player, !player.isAlive(), false);
            return;
        }

        // Verify reality body proxy is still intact
        UUID bodyUuid = comp.getDiveBodyEntityUuid();
        ServerWorld returnWorld = resolveReturnWorld(server, comp, ACTIVE_TICKETS.get(player.getUuid()));
        if (bodyUuid == null || !(returnWorld.getEntity(bodyUuid) instanceof NeuralBodyEntity body) || !body.isAlive()) {
            exitVirtualSpace(player, false, false);
            return;
        }

        // Periodic energy drain (default 4 NL/s)
        if (!player.isCreative() && player.age % VirtualSpaceRules.DIVE_ENERGY_INTERVAL_TICKS == 0) {
            int scaledCost = NeuralEnergyRules.scaleEnergyCost(
                    VirtualSpaceRules.DIVE_ENERGY_COST_PER_SECOND,
                    NeuroLinkConfigManager.getActive().energy().energyCostMultiplier()
            );
            if (scaledCost > 0 && !NeuralInterfaceItem.tryConsumeEnergy(player, comp, scaledCost)) {
                player.sendMessage(Text.translatable("message.neurolink.dive_energy_depleted"), true);
                exitVirtualSpace(player, false, false);
                return;
            }
        }

        // Maintain creative-like flight while inside virtual space
        if (!player.getAbilities().allowFlying) {
            player.getAbilities().allowFlying = true;
            player.sendAbilitiesUpdate();
        }

        // Soft personal radius boundary clamping
        int slotIndex = Math.max(0, comp.getVirtualSpaceSlot());
        if (!VirtualSpaceRules.isWithinPersonalBounds(player.getX(), player.getZ(), slotIndex)
                || !VirtualSpaceRules.isWithinVerticalBounds(player.getY())) {
            Vec3d clamped = VirtualSpaceRules.clampToPersonalBounds(
                    player.getX(), player.getY(), player.getZ(), slotIndex
            );
            player.setVelocity(Vec3d.ZERO);
            player.teleport(player.getServerWorld(), clamped.x, clamped.y, clamped.z, player.getYaw(), player.getPitch());
            player.sendMessage(Text.translatable("message.neurolink.virtual_space_boundary"), true);
        }
    }

    private static boolean hasValidDiveEquipment(ServerPlayerEntity player, PlayerNeuralComponent comp) {
        if (player.isSpectator()) {
            return false;
        }
        ItemStack equipped = comp.getEquippedInterface();
        return !equipped.isEmpty()
                && equipped.getItem() instanceof NeuralInterfaceItem iface
                && iface.supportsProjection()
                && NeuralInterfaceItem.hasChip(equipped, NeuralChipType.NEURAL_DIVE)
                && (player.isCreative() || NeuralInterfaceItem.getEnergy(equipped) > 0);
    }

    private static ServerWorld resolveReturnWorld(MinecraftServer server, PlayerNeuralComponent comp, DiveTicketRecord ticket) {
        if (server == null) {
            return null;
        }
        if (!comp.getDiveReturnDim().isEmpty()) {
            Identifier id = Identifier.tryParse(comp.getDiveReturnDim());
            if (id != null) {
                ServerWorld sw = server.getWorld(RegistryKey.of(RegistryKeys.WORLD, id));
                if (sw != null) {
                    return sw;
                }
            }
        }
        if (ticket != null) {
            ServerWorld sw = server.getWorld(ticket.worldKey());
            if (sw != null) {
                return sw;
            }
        }
        return server.getOverworld();
    }

    private static Vec3d resolveReturnPos(ServerWorld returnWorld, PlayerNeuralComponent comp, DiveTicketRecord ticket) {
        if (!comp.getDiveReturnDim().isEmpty()) {
            return new Vec3d(comp.getDiveReturnX(), comp.getDiveReturnY(), comp.getDiveReturnZ());
        }
        if (ticket != null) {
            return ticket.fallbackPos();
        }
        BlockPos spawn = returnWorld.getSpawnPos();
        return new Vec3d(spawn.getX() + 0.5, spawn.getY() + 1.0, spawn.getZ() + 0.5);
    }
}
