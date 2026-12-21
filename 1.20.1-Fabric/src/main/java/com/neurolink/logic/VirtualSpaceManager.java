package com.neurolink.logic;

import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.config.NeuroLinkConfigManager;
import com.neurolink.entity.NeuralBodyEntity;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.item.SpatialScannerItem;
import com.neurolink.logic.SpatialImprintManager.BuildAssemblySummary;
import com.neurolink.logic.VirtualSpaceInteractionRules.BuildBounds;
import com.neurolink.logic.VirtualSpaceInteractionRules.PlacementCheck;
import com.neurolink.logic.VirtualSpaceInteractionRules.RightClickIntent;
import com.neurolink.logic.VirtualSpaceRules.DiveEntryCheck;
import com.neurolink.logic.VirtualSpaceRules.SpawnCoord;
import com.neurolink.logic.VirtualSpaceState.ActiveBuildData;
import com.neurolink.network.ModNetworking;
import com.neurolink.network.ModNetworking.ExitEntityAppearance;
import com.neurolink.network.ModNetworking.ExitLiveEntityEntry;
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
import net.minecraft.block.AbstractCauldronBlock;
import net.minecraft.block.AbstractSignBlock;
import net.minecraft.block.BedBlock;
import net.minecraft.block.BeehiveBlock;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.CakeBlock;
import net.minecraft.block.CampfireBlock;
import net.minecraft.block.CandleCakeBlock;
import net.minecraft.block.ChiseledBookshelfBlock;
import net.minecraft.block.ComposterBlock;
import net.minecraft.block.DecoratedPotBlock;
import net.minecraft.block.DoorBlock;
import net.minecraft.block.DragonEggBlock;
import net.minecraft.block.FlowerPotBlock;
import net.minecraft.block.JukeboxBlock;
import net.minecraft.block.LecternBlock;
import net.minecraft.block.OperatorBlock;
import net.minecraft.block.RespawnAnchorBlock;
import net.minecraft.block.TallPlantBlock;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.AreaEffectCloudEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.MarkerEntity;
import net.minecraft.entity.decoration.ArmorStandEntity;
import net.minecraft.entity.mob.PhantomEntity;
import net.minecraft.entity.mob.SlimeEntity;
import net.minecraft.entity.passive.SheepEntity;
import net.minecraft.entity.passive.WolfEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.BlockItem;
import net.minecraft.item.FluidModificationItem;
import net.minecraft.item.ItemPlacementContext;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemUsageContext;
import net.minecraft.network.packet.s2c.play.BlockUpdateS2CPacket;
import net.minecraft.network.packet.s2c.play.ScreenHandlerSlotUpdateS2CPacket;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.screen.NamedScreenHandlerFactory;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ChunkTicketType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.TypedActionResult;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.village.VillagerData;
import net.minecraft.village.VillagerDataContainer;
import net.minecraft.world.World;
import net.minecraft.world.WorldEvents;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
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

    private record PendingDiveRecord(
            String originDimId,
            double x,
            double y,
            double z,
            float yaw,
            float pitch,
            int slotIndex,
            int ticksRemaining
    ) {
    }

    private record PendingExitRecord(
            double holdX,
            double holdY,
            double holdZ,
            int slotIndex,
            int totalTicks,
            int elapsedTicks,
            RegistryKey<World> returnWorldKey,
            Vec3d returnPos,
            Set<Integer> syncedEntityIds
    ) {
    }

    private static final Map<UUID, DiveTicketRecord> ACTIVE_TICKETS = new ConcurrentHashMap<>();
    private static final Map<UUID, PendingDiveRecord> PENDING_DIVES = new ConcurrentHashMap<>();
    private static final Map<UUID, PendingExitRecord> PENDING_EXITS = new ConcurrentHashMap<>();

    public static boolean isPendingDive(UUID playerUuid) {
        return playerUuid != null && PENDING_DIVES.containsKey(playerUuid);
    }

    public static boolean isPendingExit(UUID playerUuid) {
        return playerUuid != null && PENDING_EXITS.containsKey(playerUuid);
    }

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

        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            PENDING_DIVES.remove(handler.player.getUuid());
            PENDING_EXITS.remove(handler.player.getUuid());
            com.neurolink.logic.litematica.LitematicaTransferManager.clearPlayer(handler.player.getUuid());
            exitVirtualSpace(handler.player, false, true);
        });

        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            PENDING_DIVES.clear();
            PENDING_EXITS.clear();
            com.neurolink.logic.litematica.LitematicaTransferManager.clearAll();
            com.neurolink.logic.aibuild.AiBuilderManager.clearAllSessions();
            SpatialImprintManager.flushAllAssemblies(server);
            SpatialImprintManager.flushAllDisassemblies(server);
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
                if (PENDING_DIVES.remove(player.getUuid()) != null) {
                    ModNetworking.sendVirtualSpaceTransition(
                            player, VirtualSpaceTransitionMath.PACKET_ABORT, -1,
                            false, 0, 0, 0, 0, 0, 0, 0L
                    );
                }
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

        // Sandbox interaction inside neurolink:neural_network_space (no drops/durability/consumption/GUI)
        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, blockEntity) ->
                !isInVirtualSpace(world) || canBreakInVirtualSpace(world, player, pos));
        AttackBlockCallback.EVENT.register((player, world, hand, pos, direction) -> {
            if (!isInVirtualSpace(world)) {
                return ActionResult.PASS;
            }
            if (player.getMainHandStack().getItem() instanceof SpatialScannerItem
                    || world.getBlockState(pos).getBlock() instanceof DragonEggBlock
                    || (!world.isClient && !isWithinPlayerBuildBounds(player, pos))) {
                return ActionResult.FAIL;
            }
            return ActionResult.PASS;
        });
        UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
            if (!isInVirtualSpace(world) || !world.isClient) {
                return ActionResult.PASS;
            }
            BlockPos pos = hitResult.getBlockPos();
            BlockState state = world.getBlockState(pos);
            boolean holdingScanner = player.getMainHandStack().getItem() instanceof SpatialScannerItem;
            boolean hasAnyHeldItem = !player.getMainHandStack().isEmpty() || !player.getOffHandStack().isEmpty();
            boolean blockedTarget = isBlockedVirtualInteraction(world, pos, state);
            RightClickIntent intent = VirtualSpaceInteractionRules.resolveRightClickIntent(
                    holdingScanner, blockedTarget, player.shouldCancelInteraction(), hasAnyHeldItem
            );
            return (intent == RightClickIntent.BLOCK_SCANNER || intent == RightClickIntent.BLOCK_CONTAINER_OR_GUI)
                    ? ActionResult.FAIL
                    : ActionResult.PASS;
        });
        UseItemCallback.EVENT.register((player, world, hand) ->
                isInVirtualSpace(world)
                        ? TypedActionResult.fail(player.getStackInHand(hand))
                        : TypedActionResult.pass(player.getStackInHand(hand)));
        AttackEntityCallback.EVENT.register((player, world, hand, entity, hitResult) ->
                isInVirtualSpace(world) ? ActionResult.FAIL : ActionResult.PASS);
        UseEntityCallback.EVENT.register((player, world, hand, entity, hitResult) ->
                isInVirtualSpace(world) ? ActionResult.FAIL : ActionResult.PASS);
    }

    public static boolean isBlockedVirtualInteraction(World world, BlockPos pos, BlockState state) {
        if (state == null || state.isAir()) {
            return false;
        }
        Block block = state.getBlock();
        Identifier id = Registries.BLOCK.getId(block);
        if (VirtualSpaceInteractionRules.isBlockedInteractionBlockId(id)) {
            return true;
        }
        if (block instanceof AbstractSignBlock
                || block instanceof LecternBlock
                || block instanceof BedBlock
                || block instanceof RespawnAnchorBlock
                || block instanceof OperatorBlock
                || block instanceof ChiseledBookshelfBlock
                || block instanceof JukeboxBlock
                || block instanceof DecoratedPotBlock
                || block instanceof CampfireBlock
                || block instanceof ComposterBlock
                || block instanceof FlowerPotBlock
                || block instanceof AbstractCauldronBlock
                || block instanceof CakeBlock
                || block instanceof CandleCakeBlock
                || block instanceof BeehiveBlock
                || block instanceof DragonEggBlock) {
            return true;
        }
        if (world != null && pos != null) {
            BlockEntity be = world.getBlockEntity(pos);
            if (be instanceof Inventory || be instanceof NamedScreenHandlerFactory) {
                return true;
            }
            if (state.createScreenHandlerFactory(world, pos) != null) {
                return true;
            }
        }
        return false;
    }

    public static BuildBounds getActiveBuildBounds(MinecraftServer server, PlayerEntity player) {
        if (server == null || player == null) {
            return null;
        }
        ActiveBuildData active = VirtualSpaceState.get(server).getActiveBuild(player.getUuid());
        if (active == null || !active.currentlyPresent()) {
            return null;
        }
        return new BuildBounds(
                active.originX(), active.originY(), active.originZ(),
                active.width(), active.height(), active.depth()
        );
    }

    public static boolean isWithinPlayerBuildBounds(PlayerEntity player, BlockPos pos) {
        if (player == null || pos == null) {
            return false;
        }
        int slotIndex = Math.max(0, ModComponents.PLAYER_NEURAL.get(player).getVirtualSpaceSlot());
        MinecraftServer server = player.getServer();
        if (server != null) {
            if (com.neurolink.logic.aibuild.AiBuilderManager.isWriting(player.getUuid())) return false;
            return VirtualSpaceInteractionRules.isWithinActiveBuildBounds(
                    getActiveBuildBounds(server, player), pos, slotIndex
            );
        }
        return VirtualSpaceInteractionRules.isWithinBuildBounds(pos, slotIndex);
    }

    public static boolean canBreakInVirtualSpace(World world, PlayerEntity player, BlockPos pos) {
        if (world == null || player == null || pos == null || player.isSpectator()) {
            return false;
        }
        if (player.getMainHandStack().getItem() instanceof SpatialScannerItem) {
            return false;
        }
        if (!isWithinPlayerBuildBounds(player, pos)) {
            return false;
        }
        BlockState state = world.getBlockState(pos);
        return !state.isAir() && state.getHardness(world, pos) >= 0.0f;
    }

    public static boolean handleVirtualBreakBlock(ServerWorld world, ServerPlayerEntity player, BlockPos pos) {
        if (!canBreakInVirtualSpace(world, player, pos)) {
            if (player != null && !player.isSpectator()
                    && !(player.getMainHandStack().getItem() instanceof SpatialScannerItem)
                    && world != null && pos != null) {
                BlockState state = world.getBlockState(pos);
                if (!state.isAir() && state.getHardness(world, pos) >= 0.0f) {
                    sendOutsideZoneMessage(player);
                }
            }
            if (player != null && player.networkHandler != null && world != null && pos != null) {
                player.networkHandler.sendPacket(new BlockUpdateS2CPacket(pos, world.getBlockState(pos)));
            }
            return false;
        }
        BlockState state = world.getBlockState(pos);
        if (world.getBlockEntity(pos) instanceof Inventory inv) {
            inv.clear();
        }
        world.syncWorldEvent(player, WorldEvents.BLOCK_BROKEN, pos, Block.getRawIdFromState(state));
        return world.setBlockState(pos, state.getFluidState().getBlockState(), Block.NOTIFY_ALL | Block.SKIP_DROPS);
    }

    private static void sendOutsideZoneMessage(ServerPlayerEntity player) {
        BuildBounds active = getActiveBuildBounds(player.getServer(), player);
        String key = active == null
                ? "message.neurolink.virtual_space_no_active_zone"
                : "message.neurolink.virtual_space_outside_zone";
        player.sendMessage(Text.translatable(key), true);
    }

    public static ActionResult handleVirtualInteractBlock(
            ServerWorld world,
            ServerPlayerEntity player,
            ItemStack stack,
            Hand hand,
            BlockHitResult hitResult
    ) {
        if (player == null || world == null || hitResult == null) {
            return ActionResult.FAIL;
        }
        if (player.isSpectator()) {
            return ActionResult.PASS;
        }
        BlockPos pos = hitResult.getBlockPos();
        BlockState state = world.getBlockState(pos);
        boolean holdingScanner = player.getMainHandStack().getItem() instanceof SpatialScannerItem;
        boolean hasAnyHeldItem = !player.getMainHandStack().isEmpty() || !player.getOffHandStack().isEmpty();
        boolean blockedTarget = isBlockedVirtualInteraction(world, pos, state);
        RightClickIntent intent = VirtualSpaceInteractionRules.resolveRightClickIntent(
                holdingScanner, blockedTarget, player.shouldCancelInteraction(), hasAnyHeldItem
        );

        if (intent == RightClickIntent.BLOCK_SCANNER) {
            syncBlockAndHand(world, player, pos, hitResult.getSide(), hand);
            return ActionResult.FAIL;
        }
        if (com.neurolink.logic.aibuild.AiBuilderManager.isWriting(player.getUuid())) {
            syncBlockAndHand(world,player,pos,hitResult.getSide(),hand);
            return ActionResult.FAIL;
        }
        if (intent == RightClickIntent.BLOCK_CONTAINER_OR_GUI) {
            player.sendMessage(Text.translatable("message.neurolink.virtual_space_interact_blocked"), true);
            syncBlockAndHand(world, player, pos, hitResult.getSide(), hand);
            return ActionResult.FAIL;
        }

        int slotIndex = Math.max(0, ModComponents.PLAYER_NEURAL.get(player).getVirtualSpaceSlot());
        BuildBounds activeBounds = getActiveBuildBounds(world.getServer(), player);
        if (intent == RightClickIntent.ALLOW_USE_THEN_SANDBOX_PLACE
                && VirtualSpaceInteractionRules.isWithinActiveBuildBounds(activeBounds, pos, slotIndex)) {
            ItemStack beforeUse = stack.copy();
            ActionResult useResult = state.onUse(world, player, hand, hitResult);
            if (!ItemStack.areEqual(beforeUse, player.getStackInHand(hand))) {
                player.setStackInHand(hand, beforeUse);
                syncHandSlot(player, hand);
            }
            if (useResult.isAccepted()) {
                return useResult;
            }
        }

        boolean isBlockItem = stack.getItem() instanceof BlockItem;
        boolean isFluidMod = stack.getItem() instanceof FluidModificationItem;
        Block block = isBlockItem ? ((BlockItem) stack.getItem()).getBlock() : null;
        boolean disallowed = isBlockItem
                && VirtualSpaceInteractionRules.isDisallowedPlacementBlockId(Registries.BLOCK.getId(block));
        BlockPos placePos = isBlockItem
                ? new ItemPlacementContext(player, hand, stack, hitResult).getBlockPos()
                : pos.offset(hitResult.getSide());
        boolean insideBounds = VirtualSpaceInteractionRules.isWithinActiveBuildBounds(activeBounds, placePos, slotIndex)
                && fitsMultiBlockBounds(activeBounds, block, placePos, player, slotIndex);

        PlacementCheck pCheck = VirtualSpaceInteractionRules.evaluatePlacement(
                stack.isEmpty(), isBlockItem, isFluidMod, disallowed, insideBounds
        );
        return switch (pCheck) {
            case EMPTY_PASS -> ActionResult.PASS;
            case NOT_BLOCK_ITEM -> {
                syncBlockAndHand(world, player, pos, hitResult.getSide(), hand);
                yield ActionResult.FAIL;
            }
            case DISALLOWED_BLOCK -> {
                player.sendMessage(Text.translatable("message.neurolink.virtual_space_place_blocked"), true);
                syncBlockAndHand(world, player, pos, hitResult.getSide(), hand);
                yield ActionResult.FAIL;
            }
            case OUT_OF_BOUNDS -> {
                sendOutsideZoneMessage(player);
                syncBlockAndHand(world, player, pos, hitResult.getSide(), hand);
                yield ActionResult.FAIL;
            }
            case ALLOW -> {
                ItemStack sandboxStack = stack.copy();
                sandboxStack.setCount(Math.max(1, sandboxStack.getCount()));
                if (sandboxStack.hasNbt()) {
                    sandboxStack.setNbt(VirtualSpaceInteractionRules.stripUnsafePlacementNbt(sandboxStack.getNbt()));
                }
                ActionResult placeResult = sandboxStack.useOnBlock(
                        new ItemUsageContext(world, player, hand, sandboxStack, hitResult)
                );
                syncHandSlot(player, hand);
                if (!placeResult.isAccepted() && player.networkHandler != null) {
                    player.networkHandler.sendPacket(new BlockUpdateS2CPacket(placePos, world.getBlockState(placePos)));
                }
                yield placeResult;
            }
        };
    }

    private static boolean fitsMultiBlockBounds(
            BuildBounds activeBounds,
            Block block,
            BlockPos placePos,
            PlayerEntity player,
            int slotIndex
    ) {
        if (block instanceof DoorBlock || block instanceof TallPlantBlock) {
            return VirtualSpaceInteractionRules.isWithinActiveBuildBounds(activeBounds, placePos.up(), slotIndex);
        }
        if (block instanceof BedBlock) {
            return VirtualSpaceInteractionRules.isWithinActiveBuildBounds(
                    activeBounds, placePos.offset(player.getHorizontalFacing()), slotIndex
            );
        }
        return true;
    }

    private static void syncBlockAndHand(
            ServerWorld world,
            ServerPlayerEntity player,
            BlockPos pos,
            Direction side,
            Hand hand
    ) {
        if (player.networkHandler != null) {
            player.networkHandler.sendPacket(new BlockUpdateS2CPacket(pos, world.getBlockState(pos)));
            BlockPos adjacent = pos.offset(side);
            player.networkHandler.sendPacket(new BlockUpdateS2CPacket(adjacent, world.getBlockState(adjacent)));
        }
        syncHandSlot(player, hand);
    }

    private static void syncHandSlot(ServerPlayerEntity player, Hand hand) {
        if (player == null || player.networkHandler == null || hand == null) {
            return;
        }
        int slot = hand == Hand.MAIN_HAND ? 36 + player.getInventory().selectedSlot : 45;
        player.networkHandler.sendPacket(new ScreenHandlerSlotUpdateS2CPacket(
                player.playerScreenHandler.syncId,
                player.playerScreenHandler.nextRevision(),
                slot,
                player.getStackInHand(hand).copy()
        ));
    }

    public static void onEquipmentChanged(ServerPlayerEntity player) {
        if (player == null) {
            return;
        }
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        if (PENDING_DIVES.containsKey(player.getUuid()) && !hasValidDiveEquipment(player, comp)) {
            PENDING_DIVES.remove(player.getUuid());
            ModNetworking.sendVirtualSpaceTransition(
                    player, VirtualSpaceTransitionMath.PACKET_ABORT, -1,
                    false, 0, 0, 0, 0, 0, 0, 0L
            );
        }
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
        if (PENDING_DIVES.containsKey(player.getUuid()) || PENDING_EXITS.containsKey(player.getUuid())) {
            return;
        }
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        if (comp.isDivingVirtualSpace() || isInVirtualSpace(player)) {
            initiateActiveExit(player);
            return;
        }

        ItemStack equipped = comp.getEquippedInterface();
        boolean airborne = VirtualSpaceRules.isAirborne(
                player.isOnGround(),
                player.getAbilities().flying,
                player.isFallFlying()
        );
        DiveEntryCheck check = VirtualSpaceRules.evaluateDiveEntry(
                equipped,
                comp.isProjecting(),
                player.isSpectator(),
                isInVirtualSpace(player),
                player.isCreative(),
                airborne
        );
        switch (check) {
            case ALREADY_DIVING -> {
                initiateActiveExit(player);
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
            case AIRBORNE -> {
                player.sendMessage(Text.translatable("message.neurolink.dive_airborne"), true);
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

        VirtualSpaceState stateStore = VirtualSpaceState.get(server);
        int slotIndex = stateStore.getOrAllocateSlot(player.getUuid());
        // Pre-warm destination chunks & base foundation during the 1.0s reality grid transition
        SpatialImprintManager.prepareFoundationForEntry(virtualWorld, player, stateStore, slotIndex, player.getYaw());

        String originDimId = player.getWorld().getRegistryKey().getValue().toString();
        PENDING_DIVES.put(player.getUuid(), new PendingDiveRecord(
                originDimId,
                player.getX(),
                player.getY(),
                player.getZ(),
                player.getYaw(),
                player.getPitch(),
                slotIndex,
                VirtualSpaceTransitionMath.PRE_DIVE_TICKS
        ));
        player.closeHandledScreen();
        player.setVelocity(Vec3d.ZERO);
        player.fallDistance = 0.0f;
        ModNetworking.sendVirtualSpaceTransition(
                player,
                VirtualSpaceTransitionMath.PACKET_PRE_DIVE,
                slotIndex,
                false, 0, 0, 0, 0, 0, 0, 0L
        );
    }

    private static void completePendingDive(ServerPlayerEntity player, PendingDiveRecord rec) {
        if (player == null || player.isDisconnected() || !player.isAlive()) {
            return;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        ServerWorld virtualWorld = server.getWorld(ModDimensions.VIRTUAL_SPACE_WORLD);
        if (virtualWorld == null) {
            ModNetworking.sendVirtualSpaceTransition(
                    player, VirtualSpaceTransitionMath.PACKET_ABORT, -1,
                    false, 0, 0, 0, 0, 0, 0, 0L
            );
            return;
        }

        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        ServerWorld originWorld = player.getServerWorld();
        Vec3d originPos = new Vec3d(rec.x(), rec.y(), rec.z());
        float originYaw = player.getYaw();
        float originPitch = player.getPitch();

        // Prepare surrogate body metadata, switch player out of originWorld BEFORE spawning body
        // so the owner never receives an entity-spawn packet overlapping themselves in originWorld.
        NeuralBodyEntity body = new NeuralBodyEntity(ModEntities.NEURAL_BODY, originWorld);
        body.refreshPositionAndAngles(originPos.x, originPos.y, originPos.z, originYaw, 32.0f);
        body.setBodyYaw(originYaw);
        body.setHeadYaw(originYaw);
        body.copyPlayerAppearance(player);

        ChunkPos bodyChunk = new ChunkPos(BlockPos.ofFloored(originPos));
        originWorld.getChunkManager().addTicket(DIVE_BODY_TICKET, bodyChunk, 2, bodyChunk);
        ACTIVE_TICKETS.put(player.getUuid(), new DiveTicketRecord(
                originWorld.getRegistryKey(), bodyChunk, originPos, originYaw, originPitch
        ));

        VirtualSpaceState stateStore = VirtualSpaceState.get(server);
        boolean wasAllowFlying = player.getAbilities().allowFlying;
        boolean wasFlying = player.getAbilities().flying;
        comp.beginVirtualDive(
                originWorld.getRegistryKey().getValue().toString(),
                originPos.x, originPos.y, originPos.z,
                originYaw, originPitch,
                body.getUuid(),
                wasAllowFlying,
                wasFlying,
                rec.slotIndex()
        );
        comp.sync();

        BuildAssemblySummary buildInfo = SpatialImprintManager.startEntryBuildAssembly(
                virtualWorld, player, stateStore, rec.slotIndex(), rec.yaw()
        );

        SpawnCoord spawn = VirtualSpaceRules.computeAlignedSpawnCoord(rec.slotIndex(), originPos.x, originPos.z);
        virtualWorld.getChunk(BlockPos.ofFloored(spawn.x(), spawn.y(), spawn.z()));

        player.closeHandledScreen();
        player.extinguish();
        player.fallDistance = 0.0f;
        player.setVelocity(Vec3d.ZERO);
        player.teleport(
                virtualWorld,
                spawn.x(),
                spawn.y(),
                spawn.z(),
                originYaw,
                originPitch
        );

        originWorld.spawnEntity(body);

        // Grant flight capability without snapping player airborne on landing
        player.getAbilities().allowFlying = true;
        player.getAbilities().flying = false;
        player.sendAbilitiesUpdate();

        originWorld.playSound(null, BlockPos.ofFloored(originPos), SoundEvents.BLOCK_SCULK_SHRIEKER_SHRIEK,
                SoundCategory.PLAYERS, 0.45f, 1.35f);
        ModNetworking.sendVirtualSpaceTransition(
                player,
                VirtualSpaceTransitionMath.PACKET_ENTER_VIRTUAL,
                rec.slotIndex(),
                buildInfo.hasBuild(),
                buildInfo.originX(),
                buildInfo.originY(),
                buildInfo.originZ(),
                buildInfo.width(),
                buildInfo.height(),
                buildInfo.depth(),
                buildInfo.assemblyDurationMs()
        );
        ModNetworking.sendVirtualSpaceState(player, true, rec.slotIndex());
        BuildBounds activeBounds = getActiveBuildBounds(server, player);
        if (activeBounds != null) {
            ModNetworking.sendVirtualSpaceBuildBounds(
                    player,
                    true,
                    activeBounds.originX(),
                    activeBounds.originY(),
                    activeBounds.originZ(),
                    activeBounds.width(),
                    activeBounds.height(),
                    activeBounds.depth()
            );
        } else {
            ModNetworking.sendVirtualSpaceBuildBounds(player, false, 0, 0, 0, 0, 0, 0);
        }
        player.sendMessage(Text.translatable("message.neurolink.dive_started"), true);
    }

    private static void initiateActiveExit(ServerPlayerEntity player) {
        if (player == null || player.isDisconnected()) {
            return;
        }
        MinecraftServer server = player.getServer();
        if (server == null) {
            return;
        }
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        if (!comp.isDivingVirtualSpace() || !isInVirtualSpace(player)) {
            exitVirtualSpace(player, false, false);
            return;
        }
        DiveTicketRecord ticket = ACTIVE_TICKETS.get(player.getUuid());
        ServerWorld returnWorld = resolveReturnWorld(server, comp, ticket);
        Vec3d returnPos = resolveReturnPos(returnWorld, comp, ticket);
        UUID bodyUuid = comp.getDiveBodyEntityUuid();
        if (bodyUuid != null && returnWorld != null && returnWorld.getEntity(bodyUuid) instanceof NeuralBodyEntity body && body.isAlive()) {
            returnPos = body.getPos();
        }
        if (returnWorld != null) {
            returnWorld.getChunk(BlockPos.ofFloored(returnPos));
        }

        VirtualSpaceState stateStore = VirtualSpaceState.get(server);
        int slotIndex = comp.getVirtualSpaceSlot() >= 0
                ? comp.getVirtualSpaceSlot()
                : stateStore.getOrAllocateSlot(player.getUuid());
        SpawnCoord localAnchor = VirtualSpaceRules.computeLocalAlignedAnchor(
                player.getX(), player.getZ(), returnPos.x, returnPos.z
        );

        // Preserve the reproduction zone and all manual edits across exits; only finalize pending assembly layers
        SpatialImprintManager.flushActiveAssembly(player.getServerWorld(), player.getUuid());
        BuildAssemblySummary disSummary = BuildAssemblySummary.NONE;
        int totalTicks = VirtualSpaceTransitionMath.computePreExitTickCount(false);
        long durationMs = VirtualSpaceTransitionMath.computePreExitDurationMs(false);

        Set<Integer> syncedEntityIds = new HashSet<>();
        List<ExitLiveEntityEntry> initialEntities = collectLiveExitEntities(
                returnWorld, returnPos, player, syncedEntityIds
        );

        PENDING_EXITS.put(player.getUuid(), new PendingExitRecord(
                player.getX(),
                player.getY(),
                player.getZ(),
                slotIndex,
                totalTicks,
                0,
                returnWorld != null ? returnWorld.getRegistryKey() : World.OVERWORLD,
                returnPos,
                syncedEntityIds
        ));

        player.closeHandledScreen();
        player.setVelocity(Vec3d.ZERO);
        player.fallDistance = 0.0f;
        ModNetworking.sendVirtualSpaceTransition(
                player,
                VirtualSpaceTransitionMath.PACKET_PRE_EXIT,
                slotIndex,
                disSummary.hasBuild(),
                disSummary.originX(),
                disSummary.originY(),
                disSummary.originZ(),
                disSummary.width(),
                disSummary.height(),
                disSummary.depth(),
                durationMs,
                true,
                localAnchor.x(),
                localAnchor.y(),
                localAnchor.z()
        );
        ModNetworking.sendVirtualSpaceExitEntities(player, true, initialEntities);
    }

    public static void exitVirtualSpace(ServerPlayerEntity player, boolean dyingNow, boolean silentDisconnect) {
        if (player == null) {
            return;
        }
        PENDING_EXITS.remove(player.getUuid());
        if (PENDING_DIVES.remove(player.getUuid()) != null && !silentDisconnect && !player.isDisconnected()) {
            ModNetworking.sendVirtualSpaceTransition(
                    player, VirtualSpaceTransitionMath.PACKET_ABORT, -1,
                    false, 0, 0, 0, 0, 0, 0, 0L
            );
        }
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        DiveTicketRecord ticket = ACTIVE_TICKETS.remove(player.getUuid());
        if (!comp.isDivingVirtualSpace() && ticket == null && !isInVirtualSpace(player)) {
            return;
        }

        MinecraftServer server = player.getServer();
        if (server != null) {
            com.neurolink.logic.aibuild.AiBuilderManager.clearPlayerSession(player.getUuid());
            ServerWorld vw = server.getWorld(ModDimensions.VIRTUAL_SPACE_WORLD);
            SpatialImprintManager.flushActiveAssembly(vw, player.getUuid());
            SpatialImprintManager.flushActiveDisassembly(server, vw, player.getUuid());
        }
        ServerWorld returnWorld = resolveReturnWorld(server, comp, ticket);
        Vec3d returnPos = resolveReturnPos(returnWorld, comp, ticket);
        float returnYaw = (!dyingNow && !silentDisconnect) ? player.getYaw() : comp.getDiveReturnYaw();
        float returnPitch = (!dyingNow && !silentDisconnect) ? player.getPitch() : comp.getDiveReturnPitch();
        if ((dyingNow || silentDisconnect) && ticket != null && comp.getDiveReturnDim().isEmpty()) {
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
                    if (dyingNow || silentDisconnect) {
                        returnYaw = body.getYaw();
                    }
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
            if (!dyingNow && !silentDisconnect) {
                ModNetworking.sendVirtualSpaceTransition(
                        player,
                        VirtualSpaceTransitionMath.PACKET_EXIT_VIRTUAL,
                        comp.getVirtualSpaceSlot(),
                        false, 0, 0, 0, 0, 0, 0, 0L,
                        true,
                        returnPos.x,
                        returnPos.y,
                        returnPos.z
                );
                returnWorld.playSound(null, player.getBlockPos(), SoundEvents.BLOCK_AMETHYST_BLOCK_RESONATE,
                        SoundCategory.PLAYERS, 0.65f, 0.95f);
                player.sendMessage(Text.translatable("message.neurolink.dive_exited"), true);
            }
            ModNetworking.sendVirtualSpaceState(player, false, comp.getVirtualSpaceSlot());
            ModNetworking.sendVirtualSpaceBuildBounds(player, false, 0, 0, 0, 0, 0, 0);
        }
    }

    private static void cleanupExternalDimensionEscape(ServerPlayerEntity player, PlayerNeuralComponent comp) {
        com.neurolink.logic.aibuild.AiBuilderManager.clearPlayerSession(player.getUuid());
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
            ModNetworking.sendVirtualSpaceBuildBounds(player, false, 0, 0, 0, 0, 0, 0);
        }
    }

    private static void recoverOrSyncOnJoin(ServerPlayerEntity player) {
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        if (comp.isDivingVirtualSpace() || isInVirtualSpace(player)) {
            exitVirtualSpace(player, false, true);
        } else {
            ModNetworking.sendVirtualSpaceState(player, false, comp.getVirtualSpaceSlot());
            ModNetworking.sendVirtualSpaceBuildBounds(player, false, 0, 0, 0, 0, 0, 0);
        }
    }

    private static void tickServer(MinecraftServer server) {
        tickPendingDives(server);
        tickPendingExits(server);
        SpatialImprintManager.tickAssemblies(server);
        SpatialImprintManager.tickDisassemblies(server);
        com.neurolink.logic.aibuild.AiBuilderManager.tickServer(server);
        for (ServerPlayerEntity player : List.copyOf(server.getPlayerManager().getPlayerList())) {
            tickPlayer(server, player);
        }
    }

    private static void tickPendingExits(MinecraftServer server) {
        if (PENDING_EXITS.isEmpty()) {
            return;
        }
        for (Map.Entry<UUID, PendingExitRecord> entry : List.copyOf(PENDING_EXITS.entrySet())) {
            UUID uuid = entry.getKey();
            PendingExitRecord rec = entry.getValue();
            ServerPlayerEntity player = server.getPlayerManager().getPlayer(uuid);
            if (player == null || player.isDisconnected() || !player.isAlive() || !isInVirtualSpace(player)) {
                PENDING_EXITS.remove(uuid, rec);
                if (player != null) {
                    exitVirtualSpace(player, !player.isAlive(), player.isDisconnected());
                } else {
                    SpatialImprintManager.flushActiveDisassembly(server, server.getWorld(ModDimensions.VIRTUAL_SPACE_WORLD), uuid);
                }
                continue;
            }

            PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
            if (!comp.isDivingVirtualSpace() || !hasValidDiveEquipment(player, comp)) {
                PENDING_EXITS.remove(uuid, rec);
                exitVirtualSpace(player, false, false);
                continue;
            }

            int nextStep = rec.elapsedTicks() + 1;
            if (player.squaredDistanceTo(rec.holdX(), rec.holdY(), rec.holdZ()) > 0.0025) {
                player.setPosition(rec.holdX(), rec.holdY(), rec.holdZ());
            }
            player.setVelocity(Vec3d.ZERO);
            player.fallDistance = 0.0f;

            if (nextStep >= rec.totalTicks()) {
                PENDING_EXITS.remove(uuid, rec);
                exitVirtualSpace(player, false, false);
            } else {
                if (nextStep % VirtualSpaceExitSyncRules.SYNC_INTERVAL_TICKS == 0) {
                    ServerWorld rw = rec.returnWorldKey() != null ? server.getWorld(rec.returnWorldKey()) : null;
                    if (rw != null && rec.returnPos() != null) {
                        List<ExitLiveEntityEntry> updates = collectLiveExitEntities(
                                rw, rec.returnPos(), player, rec.syncedEntityIds()
                        );
                        ModNetworking.sendVirtualSpaceExitEntities(player, false, updates);
                    }
                }
                PENDING_EXITS.put(uuid, new PendingExitRecord(
                        rec.holdX(), rec.holdY(), rec.holdZ(),
                        rec.slotIndex(),
                        rec.totalTicks(),
                        nextStep,
                        rec.returnWorldKey(),
                        rec.returnPos(),
                        rec.syncedEntityIds()
                ));
            }
        }
    }

    private static List<ExitLiveEntityEntry> collectLiveExitEntities(
            ServerWorld world,
            Vec3d returnPos,
            ServerPlayerEntity player,
            Set<Integer> syncedIds
    ) {
        if (world == null || returnPos == null) {
            return List.of();
        }
        double r = VirtualSpaceExitSyncRules.SYNC_RADIUS_BLOCKS;
        Box bounds = new Box(
                returnPos.x - r, returnPos.y - r, returnPos.z - r,
                returnPos.x + r, returnPos.y + r, returnPos.z + r
        );
        List<Entity> candidates = world.getOtherEntities(player, bounds, e -> {
            if (e == null || !e.isAlive() || e.isRemoved()) {
                return false;
            }
            if (e instanceof AreaEffectCloudEntity || e instanceof MarkerEntity) {
                return false;
            }
            if (e instanceof NeuralBodyEntity body && body.getOwnerUuid().isPresent()
                    && body.getOwnerUuid().get().equals(player.getUuid())) {
                return false;
            }
            double dx = e.getX() - returnPos.x;
            double dz = e.getZ() - returnPos.z;
            return VirtualSpaceExitSyncRules.isWithinSyncRadius(dx, dz);
        });
        if (candidates.isEmpty()) {
            return List.of();
        }

        double[] distSq = new double[candidates.size()];
        for (int i = 0; i < candidates.size(); i++) {
            Entity e = candidates.get(i);
            double dx = e.getX() - returnPos.x;
            double dz = e.getZ() - returnPos.z;
            distSq[i] = dx * dx + dz * dz;
        }
        int[] selected = VirtualSpaceExitSyncRules.selectNearestIndices(distSq, VirtualSpaceExitSyncRules.MAX_SYNC_ENTITIES);
        List<ExitLiveEntityEntry> out = new ArrayList<>(selected.length);
        for (int idx : selected) {
            Entity e = candidates.get(idx);
            boolean needApp = syncedIds == null || syncedIds.add(e.getId());
            ExitEntityAppearance app = needApp ? buildExitEntityAppearance(e) : null;
            float bodyYaw = e instanceof LivingEntity living ? living.bodyYaw : e.getYaw();
            float headYaw = e.getHeadYaw();
            out.add(new ExitLiveEntityEntry(
                    e.getId(),
                    e.getX() - returnPos.x,
                    e.getY() - returnPos.y,
                    e.getZ() - returnPos.z,
                    bodyYaw,
                    headYaw,
                    e.getPitch(),
                    needApp,
                    app
            ));
        }
        return out;
    }

    private static ExitEntityAppearance buildExitEntityAppearance(Entity entity) {
        Identifier typeId = Registries.ENTITY_TYPE.getId(entity.getType());
        boolean isBaby = entity instanceof LivingEntity living && living.isBaby();
        byte kind = VirtualSpaceExitSyncRules.APPEARANCE_GENERIC;
        int meta = 0;
        ItemStack droppedItem = ItemStack.EMPTY;

        if (entity instanceof PlayerEntity) {
            kind = VirtualSpaceExitSyncRules.APPEARANCE_PLAYER;
        } else if (entity instanceof SheepEntity sheep) {
            kind = VirtualSpaceExitSyncRules.APPEARANCE_SHEEP;
            meta = VirtualSpaceExitSyncRules.packSheepMeta(sheep.getColor().getId(), sheep.isSheared());
        } else if (entity instanceof SlimeEntity slime) {
            kind = VirtualSpaceExitSyncRules.APPEARANCE_SLIME;
            meta = slime.getSize();
        } else if (entity instanceof PhantomEntity phantom) {
            kind = VirtualSpaceExitSyncRules.APPEARANCE_PHANTOM;
            meta = phantom.getPhantomSize();
        } else if (entity instanceof WolfEntity wolf) {
            kind = VirtualSpaceExitSyncRules.APPEARANCE_WOLF;
            meta = wolf.isTamed() ? wolf.getCollarColor().getId() : -1;
        } else if (entity instanceof VillagerDataContainer vdc) {
            kind = VirtualSpaceExitSyncRules.APPEARANCE_VILLAGER;
            VillagerData vd = vdc.getVillagerData();
            meta = VirtualSpaceExitSyncRules.packVillagerMeta(
                    Registries.VILLAGER_TYPE.getRawId(vd.getType()),
                    Registries.VILLAGER_PROFESSION.getRawId(vd.getProfession()),
                    vd.getLevel()
            );
        } else if (entity instanceof ArmorStandEntity stand) {
            kind = VirtualSpaceExitSyncRules.APPEARANCE_ARMOR_STAND;
            meta = stand.isSmall() ? 1 : 0;
        } else if (entity instanceof ItemEntity item) {
            kind = VirtualSpaceExitSyncRules.APPEARANCE_ITEM;
            droppedItem = ModNetworking.sanitizeVisualItemStack(item.getStack());
        }

        ItemStack[] equipment = new ItemStack[ModNetworking.EXIT_EQUIPMENT_SLOTS.length];
        if (entity instanceof LivingEntity living) {
            for (int i = 0; i < ModNetworking.EXIT_EQUIPMENT_SLOTS.length; i++) {
                EquipmentSlot slot = ModNetworking.EXIT_EQUIPMENT_SLOTS[i];
                equipment[i] = ModNetworking.sanitizeVisualItemStack(living.getEquippedStack(slot));
            }
        } else {
            for (int i = 0; i < equipment.length; i++) {
                equipment[i] = ItemStack.EMPTY;
            }
        }

        return new ExitEntityAppearance(
                typeId,
                entity.getUuid(),
                isBaby,
                kind,
                meta,
                entity.getWidth(),
                entity.getHeight(),
                droppedItem,
                equipment
        );
    }

    private static void tickPendingDives(MinecraftServer server) {
        if (PENDING_DIVES.isEmpty()) {
            return;
        }
        for (Map.Entry<UUID, PendingDiveRecord> entry : List.copyOf(PENDING_DIVES.entrySet())) {
            UUID uuid = entry.getKey();
            PendingDiveRecord rec = entry.getValue();
            ServerPlayerEntity player = server.getPlayerManager().getPlayer(uuid);
            if (player == null || player.isDisconnected() || !player.isAlive()) {
                PENDING_DIVES.remove(uuid, rec);
                continue;
            }
            PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
            String curDim = player.getWorld().getRegistryKey().getValue().toString();
            if (!rec.originDimId().equals(curDim) || comp.isProjecting() || !hasValidDiveEquipment(player, comp)) {
                PENDING_DIVES.remove(uuid, rec);
                ModNetworking.sendVirtualSpaceTransition(
                        player, VirtualSpaceTransitionMath.PACKET_ABORT, -1,
                        false, 0, 0, 0, 0, 0, 0, 0L
                );
                continue;
            }

            // Lock horizontal/vertical drift gently while keeping camera rotation free
            if (player.squaredDistanceTo(rec.x(), rec.y(), rec.z()) > 0.04) {
                player.networkHandler.requestTeleport(rec.x(), rec.y(), rec.z(), player.getYaw(), player.getPitch());
            }
            player.setVelocity(Vec3d.ZERO);
            player.fallDistance = 0.0f;

            int remaining = rec.ticksRemaining() - 1;
            if (remaining <= 0) {
                PENDING_DIVES.remove(uuid, rec);
                completePendingDive(player, rec);
            } else {
                PENDING_DIVES.put(uuid, new PendingDiveRecord(
                        rec.originDimId(),
                        rec.x(), rec.y(), rec.z(),
                        rec.yaw(), rec.pitch(),
                        rec.slotIndex(),
                        remaining
                ));
            }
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
