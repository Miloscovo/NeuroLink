package com.neurolink.logic;

import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.network.ModNetworking;
import com.neurolink.registry.ModTags;
import com.neurolink.screen.NeuralInterfaceScreenHandler;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.DoubleBlockProperties;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryKey;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.Nameable;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Handles Remote Interact Chip line-of-sight execution (24 blocks), bound GUI target management,
 * bound GUI access within the interface's signal radius (48/80 blocks), and session keep-open guards.
 */
public final class RemoteInteractManager {
    private record RemoteSession(
            RegistryKey<World> dimensionKey,
            BlockPos primaryPos,
            BlockPos secondaryPos,
            int syncId,
            double maxRange
    ) {
        boolean matchesPos(BlockPos pos) {
            return pos != null && (pos.equals(primaryPos) || pos.equals(secondaryPos));
        }
    }

    private static final Map<UUID, RemoteSession> ACTIVE_SESSIONS = new ConcurrentHashMap<>();

    private RemoteInteractManager() {
    }

    public static void registerEvents() {
        ServerTickEvents.END_SERVER_TICK.register(RemoteInteractManager::tickServer);
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> clearSession(handler.player, true));
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> ACTIVE_SESSIONS.clear());
        ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD.register((player, origin, destination) ->
                clearSession(player, true)
        );
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (entity instanceof ServerPlayerEntity player) {
                clearSession(player, true);
            }
        });
    }

    public static void onEquipmentChanged(ServerPlayerEntity player) {
        if (player == null) {
            return;
        }
        RemoteSession session = ACTIVE_SESSIONS.get(player.getUuid());
        if (session == null) {
            return;
        }
        ItemStack equipped = ModComponents.PLAYER_NEURAL.get(player).getEquippedInterface();
        if (!NeuralInterfaceItem.hasChip(equipped, NeuralChipType.REMOTE_INTERACT)) {
            clearSession(player, true);
        }
    }

    public static void tryInteract(ServerPlayerEntity player) {
        if (player == null || player.isDisconnected()) {
            return;
        }
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        if (comp.isProjecting() || player.isSpectator() || VirtualSpaceManager.isInVirtualSpace(player)) {
            return;
        }
        ItemStack equipped = comp.getEquippedInterface();
        if (!NeuralInterfaceItem.hasChip(equipped, NeuralChipType.REMOTE_INTERACT)) {
            return;
        }

        BlockHitResult hit = raycastInteractRange(player);
        if (hit.getType() != HitResult.Type.BLOCK) {
            player.sendMessage(Text.translatable("message.neurolink.remote_interact_no_target"), true);
            return;
        }

        BlockPos pos = hit.getBlockPos().toImmutable();
        ServerWorld world = player.getServerWorld();
        BlockState state = world.getBlockState(pos);
        if (!RemoteInteractRules.isRemoteInteractableBlock(world, pos, state)) {
            player.sendMessage(Text.translatable("message.neurolink.remote_interact_no_target"), true);
            return;
        }
        if (!world.canPlayerModifyAt(player, pos)) {
            player.sendMessage(Text.translatable("message.neurolink.action_protected"), true);
            return;
        }

        executeInteract(player, comp, equipped, world, pos, state, hit, RemoteInteractRules.getMaxInteractRange());
    }

    public static boolean bindBlockTarget(ServerPlayerEntity player, BlockPos rawPos) {
        if (player == null || player.isDisconnected() || rawPos == null) {
            return false;
        }
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        ItemStack equipped = comp.getEquippedInterface();
        BlockPos pos = rawPos.toImmutable();
        ServerWorld world = player.getServerWorld();
        BlockState state = world.getBlockState(pos);

        RemoteInteractRules.ConnectorAction action = RemoteInteractRules.evaluateConnectorUse(
                player.isSneaking(),
                comp.isProjecting(),
                player.isSpectator(),
                NeuralInterfaceItem.hasChip(equipped, NeuralChipType.REMOTE_INTERACT),
                RemoteInteractRules.isBindableGuiBlock(world, pos, state)
        );
        switch (action) {
            case PASS_NOT_SNEAKING, FAIL_UNAVAILABLE -> {
                return false;
            }
            case FAIL_MISSING_CHIP -> {
                player.sendMessage(Text.translatable("message.neurolink.connector_need_chip"), true);
                return false;
            }
            case FAIL_INVALID_BLOCK -> {
                player.sendMessage(Text.translatable("message.neurolink.remote_interact_bind_invalid"), true);
                return false;
            }
            case BIND_OR_UNBIND -> {
            }
        }
        if (!world.canPlayerModifyAt(player, pos)) {
            player.sendMessage(Text.translatable("message.neurolink.action_protected"), true);
            return false;
        }

        String dimId = world.getRegistryKey().getValue().toString();
        BlockPos partnerPos = resolveDoubleChestPartner(world, pos, state);
        List<RemoteInteractBindings.BoundTarget> existing = RemoteInteractBindings.readFromEquippedInterface(equipped);
        int matchIdx = RemoteInteractBindings.findBindingIndex(existing, dimId, pos, partnerPos);

        if (matchIdx >= 0) {
            AtomicReference<RemoteInteractBindings.BoundTarget> removedRef = new AtomicReference<>();
            boolean mutated = RemoteInteractBindings.mutateInstalledBindings(equipped, cur -> {
                int curIdx = RemoteInteractBindings.findBindingIndex(cur, dimId, pos, partnerPos);
                if (curIdx < 0) {
                    return null;
                }
                removedRef.set(cur.get(curIdx));
                return RemoteInteractBindings.removeAt(cur, curIdx);
            });
            if (!mutated || removedRef.get() == null) {
                return false;
            }
            comp.sync();
            syncOpenInterfaceScreen(player);
            RemoteInteractBindings.BoundTarget removed = removedRef.get();
            Text unboundName = resolveTargetDisplayName(world, removed);
            world.playSound(null, player.getBlockPos(), SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME,
                    SoundCategory.PLAYERS, 0.55f, 0.9f);
            player.sendMessage(Text.translatable(
                    "message.neurolink.remote_interact_unbound",
                    unboundName
            ), true);
            return true;
        }

        int maxBindings = RemoteInteractBindings.getMaxBindings();
        if (existing.size() >= maxBindings) {
            player.sendMessage(Text.translatable(
                    "message.neurolink.remote_interact_bind_full",
                    maxBindings
            ), true);
            return false;
        }

        Text suggestedName = resolveBlockDefaultDisplayName(world, pos, state);
        ModNetworking.sendOpenBindNaming(player, pos, suggestedName);
        return true;
    }

    public static boolean confirmBindTarget(ServerPlayerEntity player, BlockPos rawPos, String customName) {
        if (player == null || player.isDisconnected() || rawPos == null) {
            return false;
        }
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        if (comp.isProjecting() || player.isSpectator()) {
            return false;
        }
        ItemStack equipped = comp.getEquippedInterface();
        if (!NeuralInterfaceItem.hasChip(equipped, NeuralChipType.REMOTE_INTERACT)) {
            player.sendMessage(Text.translatable("message.neurolink.connector_need_chip"), true);
            return false;
        }

        BlockPos pos = rawPos.toImmutable();
        ServerWorld world = player.getServerWorld();
        if (!world.isChunkLoaded(pos) || player.getEyePos().squaredDistanceTo(Vec3d.ofCenter(pos)) > 100.0) {
            player.sendMessage(Text.translatable("message.neurolink.remote_interact_target_missing"), true);
            return false;
        }
        BlockState state = world.getBlockState(pos);
        if (!RemoteInteractRules.isBindableGuiBlock(world, pos, state)) {
            player.sendMessage(Text.translatable("message.neurolink.remote_interact_bind_invalid"), true);
            return false;
        }
        if (!world.canPlayerModifyAt(player, pos)) {
            player.sendMessage(Text.translatable("message.neurolink.action_protected"), true);
            return false;
        }

        String dimId = world.getRegistryKey().getValue().toString();
        BlockPos partnerPos = resolveDoubleChestPartner(world, pos, state);
        String blockId = Registries.BLOCK.getId(state.getBlock()).toString();
        String sanitizedName = RemoteInteractBindings.sanitizeCustomName(customName);
        AtomicReference<RemoteInteractBindings.ToggleResult> outcomeRef = new AtomicReference<>();

        boolean mutated = RemoteInteractBindings.mutateInstalledBindings(equipped, existing -> {
            RemoteInteractBindings.ToggleResult result = RemoteInteractBindings.bindNewTarget(
                    existing, dimId, pos, partnerPos, blockId, sanitizedName
            );
            outcomeRef.set(result);
            return result.outcome() == RemoteInteractBindings.ToggleOutcome.BOUND ? result.updated() : null;
        });

        RemoteInteractBindings.ToggleResult result = outcomeRef.get();
        if (result == null) {
            return false;
        }
        if (result.outcome() == RemoteInteractBindings.ToggleOutcome.FULL) {
            player.sendMessage(Text.translatable(
                    "message.neurolink.remote_interact_bind_full",
                    RemoteInteractBindings.getMaxBindings()
            ), true);
            return false;
        }
        if (!mutated || result.outcome() != RemoteInteractBindings.ToggleOutcome.BOUND) {
            return false;
        }

        comp.sync();
        syncOpenInterfaceScreen(player);
        world.playSound(null, player.getBlockPos(), SoundEvents.BLOCK_AMETHYST_BLOCK_RESONATE,
                SoundCategory.PLAYERS, 0.6f, 1.45f);
        Text shownName = result.affected() != null && result.affected().hasCustomName()
                ? Text.literal(result.affected().customName())
                : resolveBlockDefaultDisplayName(world, pos, state);
        player.sendMessage(Text.translatable(
                "message.neurolink.remote_interact_bound",
                shownName,
                pos.getX(), pos.getY(), pos.getZ(),
                result.updated().size(),
                RemoteInteractBindings.getMaxBindings()
        ), true);
        return true;
    }

    public static void renameTarget(ServerPlayerEntity player, int index, String rawCustomName) {
        if (player == null || player.isDisconnected() || index < 0) {
            return;
        }
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        ItemStack equipped = comp.getEquippedInterface();
        if (!NeuralInterfaceItem.hasChip(equipped, NeuralChipType.REMOTE_INTERACT)) {
            return;
        }
        String sanitized = RemoteInteractBindings.sanitizeCustomName(rawCustomName);
        AtomicReference<RemoteInteractBindings.BoundTarget> renamedRef = new AtomicReference<>();
        boolean mutated = RemoteInteractBindings.mutateInstalledBindings(equipped, existing -> {
            if (index >= existing.size()) {
                return null;
            }
            List<RemoteInteractBindings.BoundTarget> updated = RemoteInteractBindings.renameAt(existing, index, sanitized);
            renamedRef.set(updated.get(index));
            return updated;
        });
        if (!mutated || renamedRef.get() == null) {
            return;
        }

        comp.sync();
        syncOpenInterfaceScreen(player);
        player.getWorld().playSound(null, player.getBlockPos(), SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME,
                SoundCategory.PLAYERS, 0.5f, 1.3f);
        if (sanitized.isEmpty()) {
            player.sendMessage(Text.translatable(
                    "message.neurolink.remote_interact_rename_cleared",
                    resolveTargetDisplayName(player.getServerWorld(), renamedRef.get())
            ), true);
        } else {
            player.sendMessage(Text.translatable("message.neurolink.remote_interact_renamed", sanitized), true);
        }
    }

    public static void openBoundTarget(ServerPlayerEntity player, int index) {
        if (player == null || player.isDisconnected()) {
            return;
        }
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        if (comp.isProjecting() || player.isSpectator() || VirtualSpaceManager.isInVirtualSpace(player)) {
            return;
        }
        ItemStack equipped = comp.getEquippedInterface();
        if (!(equipped.getItem() instanceof NeuralInterfaceItem iface)
                || !NeuralInterfaceItem.hasChip(equipped, NeuralChipType.REMOTE_INTERACT)) {
            return;
        }

        List<RemoteInteractBindings.BoundTarget> bindings = RemoteInteractBindings.readFromEquippedInterface(equipped);
        if (index < 0 || index >= bindings.size()) {
            return;
        }
        RemoteInteractBindings.BoundTarget target = bindings.get(index);
        ServerWorld world = player.getServerWorld();
        String currentDim = world.getRegistryKey().getValue().toString();
        if (!currentDim.equals(target.dimensionId())) {
            player.sendMessage(Text.translatable("message.neurolink.remote_interact_wrong_dim"), true);
            return;
        }

        BlockPos pos = target.pos();
        double maxRange = iface.getBaseRange();
        double distSq = player.getEyePos().squaredDistanceTo(Vec3d.ofCenter(pos));
        if (!RemoteInteractRules.isWithinRangeSq(distSq, maxRange)) {
            player.sendMessage(Text.translatable("message.neurolink.remote_interact_out_of_range", iface.getBaseRange()), true);
            return;
        }
        if (!world.isChunkLoaded(pos)) {
            player.sendMessage(Text.translatable("message.neurolink.remote_interact_unloaded"), true);
            return;
        }
        if (!world.canPlayerModifyAt(player, pos)) {
            player.sendMessage(Text.translatable("message.neurolink.action_protected"), true);
            return;
        }

        BlockState state = world.getBlockState(pos);
        if (!RemoteInteractRules.isBindableGuiBlock(world, pos, state)) {
            player.sendMessage(Text.translatable("message.neurolink.remote_interact_target_missing"), true);
            return;
        }

        BlockHitResult syntheticHit = new BlockHitResult(Vec3d.ofCenter(pos), Direction.UP, pos, false);
        executeInteract(player, comp, equipped, world, pos, state, syntheticHit, maxRange);
    }

    public static void unbindTarget(ServerPlayerEntity player, int index) {
        if (player == null || player.isDisconnected() || index < 0) {
            return;
        }
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        ItemStack equipped = comp.getEquippedInterface();
        if (!NeuralInterfaceItem.hasChip(equipped, NeuralChipType.REMOTE_INTERACT)) {
            return;
        }

        AtomicReference<RemoteInteractBindings.BoundTarget> removedRef = new AtomicReference<>();
        boolean mutated = RemoteInteractBindings.mutateInstalledBindings(equipped, existing -> {
            if (index >= existing.size()) {
                return null;
            }
            removedRef.set(existing.get(index));
            return RemoteInteractBindings.removeAt(existing, index);
        });
        if (!mutated || removedRef.get() == null) {
            return;
        }

        comp.sync();
        syncOpenInterfaceScreen(player);
        RemoteInteractBindings.BoundTarget removed = removedRef.get();
        Text blockName = resolveTargetDisplayName(player.getServerWorld(), removed);
        player.getWorld().playSound(null, player.getBlockPos(), SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME,
                SoundCategory.PLAYERS, 0.5f, 0.9f);
        player.sendMessage(Text.translatable("message.neurolink.remote_interact_unbound", blockName), true);
    }

    private static Text resolveBlockDefaultDisplayName(ServerWorld world, BlockPos pos, BlockState state) {
        if (world != null && pos != null && world.isChunkLoaded(pos)) {
            BlockEntity be = world.getBlockEntity(pos);
            if (be instanceof Nameable nameable && nameable.hasCustomName() && nameable.getCustomName() != null) {
                return nameable.getCustomName();
            }
        }
        return state != null ? state.getBlock().getName() : Text.empty();
    }

    private static Text resolveTargetDisplayName(ServerWorld world, RemoteInteractBindings.BoundTarget target) {
        if (target == null) {
            return Text.empty();
        }
        if (target.hasCustomName()) {
            return Text.literal(target.customName());
        }
        if (world != null
                && world.getRegistryKey().getValue().toString().equals(target.dimensionId())
                && world.isChunkLoaded(target.pos())) {
            BlockEntity be = world.getBlockEntity(target.pos());
            if (be instanceof Nameable nameable && nameable.hasCustomName() && nameable.getCustomName() != null) {
                return nameable.getCustomName();
            }
        }
        Identifier blockId = Identifier.tryParse(target.blockId());
        Block block = blockId != null ? Registries.BLOCK.get(blockId) : null;
        return block != null ? block.getName() : Text.literal(target.blockId());
    }

    public static boolean isAuthorizedRemoteSession(PlayerEntity player, World world, BlockPos pos) {
        if (!(player instanceof ServerPlayerEntity serverPlayer) || world == null || pos == null) {
            return false;
        }
        if (serverPlayer.isDisconnected() || serverPlayer.isSpectator()) {
            return false;
        }
        RemoteSession session = ACTIVE_SESSIONS.get(serverPlayer.getUuid());
        if (session == null || !world.getRegistryKey().equals(session.dimensionKey()) || !session.matchesPos(pos)) {
            return false;
        }
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(serverPlayer);
        if (comp.isProjecting()) {
            return false;
        }
        ItemStack equipped = comp.getEquippedInterface();
        if (!NeuralInterfaceItem.hasChip(equipped, NeuralChipType.REMOTE_INTERACT)) {
            return false;
        }
        if (session.syncId() >= 0) {
            if (serverPlayer.currentScreenHandler == serverPlayer.playerScreenHandler
                    || serverPlayer.currentScreenHandler.syncId != session.syncId()) {
                return false;
            }
        }
        double distSq = serverPlayer.getEyePos().squaredDistanceTo(Vec3d.ofCenter(session.primaryPos()));
        return RemoteInteractRules.isWithinRangeSq(distSq, session.maxRange());
    }

    private static void executeInteract(
            ServerPlayerEntity player,
            PlayerNeuralComponent comp,
            ItemStack equipped,
            ServerWorld world,
            BlockPos pos,
            BlockState state,
            BlockHitResult hit,
            double maxKeepRange
    ) {
        int energyCost = RemoteInteractRules.getInteractEnergyCost();
        if (!player.isCreative() && !NeuralInterfaceItem.hasEnergy(equipped, energyCost)) {
            player.sendMessage(Text.translatable("message.neurolink.remote_interact_no_energy",
                    energyCost), true);
            return;
        }

        boolean expectsGui = RemoteInteractRules.isGuiInteractBlock(world, pos, state);
        boolean redstoneSwitch = RemoteInteractRules.isInteractableRedstoneBlock(state);
        BlockPos secondaryPos = resolveDoubleChestPartner(world, pos, state);
        ScreenHandler beforeHandler = player.currentScreenHandler;

        if (expectsGui) {
            ACTIVE_SESSIONS.put(player.getUuid(), new RemoteSession(
                    world.getRegistryKey(), pos, secondaryPos, -1, maxKeepRange
            ));
        }

        ActionResult result = state.onUse(world, player, Hand.MAIN_HAND, hit);
        boolean screenOpened = player.currentScreenHandler != beforeHandler
                && player.currentScreenHandler != player.playerScreenHandler;

        if (screenOpened) {
            ACTIVE_SESSIONS.put(player.getUuid(), new RemoteSession(
                    world.getRegistryKey(), pos, secondaryPos, player.currentScreenHandler.syncId, maxKeepRange
            ));
        } else if (expectsGui) {
            ACTIVE_SESSIONS.remove(player.getUuid());
        }

        if (!RemoteInteractRules.shouldConsumeEnergy(expectsGui, screenOpened, result.isAccepted())) {
            return;
        }

        if (!NeuralInterfaceItem.tryConsumeEnergy(player, comp, energyCost)) {
            if (screenOpened) {
                clearSession(player, true);
            }
            player.sendMessage(Text.translatable("message.neurolink.remote_interact_no_energy",
                    energyCost), true);
            return;
        }

        if (redstoneSwitch) {
            world.playSound(null, pos, SoundEvents.BLOCK_SCULK_SENSOR_CLICKING,
                    SoundCategory.PLAYERS, 0.8f, 1.4f);
        } else if (screenOpened) {
            world.playSound(null, player.getBlockPos(), SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME,
                    SoundCategory.PLAYERS, 0.35f, 1.45f);
        }
    }

    private static BlockHitResult raycastInteractRange(ServerPlayerEntity player) {
        Vec3d start = player.getEyePos();
        Vec3d look = player.getRotationVec(1.0f).normalize();
        Vec3d end = start.add(look.multiply(RemoteInteractRules.getMaxInteractRange()));
        return player.getWorld().raycast(new RaycastContext(
                start,
                end,
                RaycastContext.ShapeType.OUTLINE,
                RaycastContext.FluidHandling.NONE,
                player
        ));
    }

    private static void syncOpenInterfaceScreen(ServerPlayerEntity player) {
        if (player.currentScreenHandler instanceof NeuralInterfaceScreenHandler handler) {
            handler.reloadChipsFromComponent();
            handler.sendContentUpdates();
        }
    }

    private static void tickServer(MinecraftServer server) {
        for (ServerPlayerEntity player : List.copyOf(server.getPlayerManager().getPlayerList())) {
            RemoteSession session = ACTIVE_SESSIONS.get(player.getUuid());
            if (session == null) {
                continue;
            }
            if (!isSessionStillValid(player, session)) {
                clearSession(player, true);
            }
        }
    }

    private static boolean isSessionStillValid(ServerPlayerEntity player, RemoteSession session) {
        if (!player.isAlive() || player.isDisconnected() || player.isSpectator()) {
            return false;
        }
        if (!player.getWorld().getRegistryKey().equals(session.dimensionKey())) {
            return false;
        }
        if (player.currentScreenHandler == player.playerScreenHandler
                || (session.syncId() >= 0 && player.currentScreenHandler.syncId != session.syncId())) {
            return false;
        }
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        if (comp.isProjecting()) {
            return false;
        }
        ItemStack equipped = comp.getEquippedInterface();
        if (!NeuralInterfaceItem.hasChip(equipped, NeuralChipType.REMOTE_INTERACT)) {
            return false;
        }
        if (player.getWorld().getBlockState(session.primaryPos()).isIn(ModTags.Blocks.REMOTE_INTERACT_BLACKLIST)) {
            return false;
        }
        double distSq = player.getEyePos().squaredDistanceTo(Vec3d.ofCenter(session.primaryPos()));
        return RemoteInteractRules.isWithinRangeSq(distSq, session.maxRange());
    }

    private static void clearSession(ServerPlayerEntity player, boolean closeMatchingScreen) {
        if (player == null) {
            return;
        }
        RemoteSession removed = ACTIVE_SESSIONS.remove(player.getUuid());
        if (closeMatchingScreen
                && removed != null
                && player.currentScreenHandler != player.playerScreenHandler
                && (removed.syncId() < 0 || player.currentScreenHandler.syncId == removed.syncId())) {
            player.closeHandledScreen();
        }
    }

    private static BlockPos resolveDoubleChestPartner(World world, BlockPos pos, BlockState state) {
        if (state.getBlock() instanceof ChestBlock
                && ChestBlock.getDoubleBlockType(state) != DoubleBlockProperties.Type.SINGLE) {
            return pos.offset(ChestBlock.getFacing(state)).toImmutable();
        }
        return null;
    }
}
