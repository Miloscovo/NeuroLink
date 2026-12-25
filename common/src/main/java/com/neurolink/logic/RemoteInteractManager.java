package com.neurolink.logic;

import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.network.ModNetworking;
import com.neurolink.registry.ModSounds;
import com.neurolink.registry.ModTags;
import com.neurolink.screen.NeuralInterfaceScreenHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.Nameable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoubleBlockCombiner;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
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
            ResourceKey<Level> dimensionKey,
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

    public static void onServerTickEnd(MinecraftServer server) {
        tickServer(server);
    }

    public static void onPlayerDisconnect(ServerPlayer player) {
        clearSession(player, true);
    }

    public static void onServerStopping() {
        ACTIVE_SESSIONS.clear();
    }

    public static void onPlayerChangedDimension(ServerPlayer player) {
        clearSession(player, true);
    }

    public static void onLivingDeath(LivingEntity entity) {
        if (entity instanceof ServerPlayer player) {
            clearSession(player, true);
        }
    }

    public static void onEquipmentChanged(ServerPlayer player) {
        if (player == null) {
            return;
        }
        RemoteSession session = ACTIVE_SESSIONS.get(player.getUUID());
        if (session == null) {
            return;
        }
        ItemStack equipped = ModComponents.getPlayerNeural(player).getEquippedInterface();
        if (!NeuralInterfaceItem.hasChip(equipped, NeuralChipType.REMOTE_INTERACT)) {
            clearSession(player, true);
        }
    }

    public static void tryInteract(ServerPlayer player) {
        if (player == null || player.hasDisconnected()) {
            return;
        }
        PlayerNeuralComponent comp = ModComponents.getPlayerNeural(player);
        if (comp.isConsciousnessDetached() || player.isSpectator()) {
            return;
        }
        ItemStack equipped = comp.getEquippedInterface();
        if (!NeuralInterfaceItem.hasChip(equipped, NeuralChipType.REMOTE_INTERACT)) {
            return;
        }

        BlockHitResult hit = raycastInteractRange(player);
        if (hit.getType() != HitResult.Type.BLOCK) {
            player.displayClientMessage(Component.translatable("message.neurolink.remote_interact_no_target"), true);
            return;
        }

        BlockPos pos = hit.getBlockPos().immutable();
        ServerLevel world = player.serverLevel();
        BlockState state = world.getBlockState(pos);
        if (!RemoteInteractRules.isRemoteInteractableBlock(world, pos, state)) {
            player.displayClientMessage(Component.translatable("message.neurolink.remote_interact_no_target"), true);
            return;
        }
        if (!world.mayInteract(player, pos)) {
            player.displayClientMessage(Component.translatable("message.neurolink.action_protected"), true);
            return;
        }

        executeInteract(player, comp, equipped, world, pos, state, hit, RemoteInteractRules.getMaxInteractRange());
    }

    public static boolean bindBlockTarget(ServerPlayer player, BlockPos rawPos) {
        if (player == null || player.hasDisconnected() || rawPos == null) {
            return false;
        }
        PlayerNeuralComponent comp = ModComponents.getPlayerNeural(player);
        ItemStack equipped = comp.getEquippedInterface();
        BlockPos pos = rawPos.immutable();
        ServerLevel world = player.serverLevel();
        BlockState state = world.getBlockState(pos);

        RemoteInteractRules.ConnectorAction action = RemoteInteractRules.evaluateConnectorUse(
                player.isShiftKeyDown(),
                comp.isConsciousnessDetached(),
                player.isSpectator(),
                NeuralInterfaceItem.hasChip(equipped, NeuralChipType.REMOTE_INTERACT),
                RemoteInteractRules.isBindableGuiBlock(world, pos, state)
        );
        switch (action) {
            case PASS_NOT_SNEAKING, FAIL_UNAVAILABLE -> {
                return false;
            }
            case FAIL_MISSING_CHIP -> {
                player.displayClientMessage(Component.translatable("message.neurolink.connector_need_chip"), true);
                return false;
            }
            case FAIL_INVALID_BLOCK -> {
                player.displayClientMessage(Component.translatable("message.neurolink.remote_interact_bind_invalid"), true);
                return false;
            }
            case BIND_OR_UNBIND -> {
            }
        }
        if (!world.mayInteract(player, pos)) {
            player.displayClientMessage(Component.translatable("message.neurolink.action_protected"), true);
            return false;
        }

        String dimId = world.dimension().location().toString();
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
            Component unboundName = resolveTargetDisplayName(world, removed);
            world.playSound(null, player.blockPosition(), ModSounds.REMOTE_INTERACT_UNBIND.get(),
                    SoundSource.PLAYERS, 0.55f, 0.9f);
            player.displayClientMessage(Component.translatable(
                    "message.neurolink.remote_interact_unbound",
                    unboundName
            ), true);
            return true;
        }

        int maxBindings = RemoteInteractBindings.getMaxBindings();
        if (existing.size() >= maxBindings) {
            player.displayClientMessage(Component.translatable(
                    "message.neurolink.remote_interact_bind_full",
                    maxBindings
            ), true);
            return false;
        }

        Component suggestedName = resolveBlockDefaultDisplayName(world, pos, state);
        ModNetworking.sendOpenBindNaming(player, pos, suggestedName);
        return true;
    }

    public static boolean confirmBindTarget(ServerPlayer player, BlockPos rawPos, String customName) {
        if (player == null || player.hasDisconnected() || rawPos == null) {
            return false;
        }
        PlayerNeuralComponent comp = ModComponents.getPlayerNeural(player);
        if (comp.isProjecting() || player.isSpectator()) {
            return false;
        }
        ItemStack equipped = comp.getEquippedInterface();
        if (!NeuralInterfaceItem.hasChip(equipped, NeuralChipType.REMOTE_INTERACT)) {
            player.displayClientMessage(Component.translatable("message.neurolink.connector_need_chip"), true);
            return false;
        }

        BlockPos pos = rawPos.immutable();
        ServerLevel world = player.serverLevel();
        if (!world.hasChunkAt(pos) || player.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos)) > 100.0) {
            player.displayClientMessage(Component.translatable("message.neurolink.remote_interact_target_missing"), true);
            return false;
        }
        BlockState state = world.getBlockState(pos);
        if (!RemoteInteractRules.isBindableGuiBlock(world, pos, state)) {
            player.displayClientMessage(Component.translatable("message.neurolink.remote_interact_bind_invalid"), true);
            return false;
        }
        if (!world.mayInteract(player, pos)) {
            player.displayClientMessage(Component.translatable("message.neurolink.action_protected"), true);
            return false;
        }

        String dimId = world.dimension().location().toString();
        BlockPos partnerPos = resolveDoubleChestPartner(world, pos, state);
        String blockId = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString();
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
            player.displayClientMessage(Component.translatable(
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
        world.playSound(null, player.blockPosition(), ModSounds.REMOTE_INTERACT_BIND.get(),
                SoundSource.PLAYERS, 0.6f, 1.45f);
        Component shownName = result.affected() != null && result.affected().hasCustomName()
                ? Component.literal(result.affected().customName())
                : resolveBlockDefaultDisplayName(world, pos, state);
        player.displayClientMessage(Component.translatable(
                "message.neurolink.remote_interact_bound",
                shownName,
                pos.getX(), pos.getY(), pos.getZ(),
                result.updated().size(),
                RemoteInteractBindings.getMaxBindings()
        ), true);
        return true;
    }

    public static void renameTarget(ServerPlayer player, int index, String rawCustomName) {
        if (player == null || player.hasDisconnected() || index < 0) {
            return;
        }
        PlayerNeuralComponent comp = ModComponents.getPlayerNeural(player);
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
        player.level().playSound(null, player.blockPosition(), ModSounds.REMOTE_INTERACT_RENAME.get(),
                SoundSource.PLAYERS, 0.5f, 1.3f);
        if (sanitized.isEmpty()) {
            player.displayClientMessage(Component.translatable(
                    "message.neurolink.remote_interact_rename_cleared",
                    resolveTargetDisplayName(player.serverLevel(), renamedRef.get())
            ), true);
        } else {
            player.displayClientMessage(Component.translatable("message.neurolink.remote_interact_renamed", sanitized), true);
        }
    }

    public static void openBoundTarget(ServerPlayer player, int index) {
        if (player == null || player.hasDisconnected()) {
            return;
        }
        PlayerNeuralComponent comp = ModComponents.getPlayerNeural(player);
        if (comp.isConsciousnessDetached() || player.isSpectator()) {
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
        ServerLevel world = player.serverLevel();
        String currentDim = world.dimension().location().toString();
        if (!currentDim.equals(target.dimensionId())) {
            player.displayClientMessage(Component.translatable("message.neurolink.remote_interact_wrong_dim"), true);
            return;
        }

        BlockPos pos = target.pos();
        double maxRange = iface.getBaseRange();
        double distSq = player.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos));
        if (!RemoteInteractRules.isWithinRangeSq(distSq, maxRange)) {
            player.displayClientMessage(Component.translatable("message.neurolink.remote_interact_out_of_range", iface.getBaseRange()), true);
            return;
        }
        if (!world.hasChunkAt(pos)) {
            player.displayClientMessage(Component.translatable("message.neurolink.remote_interact_unloaded"), true);
            return;
        }
        if (!world.mayInteract(player, pos)) {
            player.displayClientMessage(Component.translatable("message.neurolink.action_protected"), true);
            return;
        }

        BlockState state = world.getBlockState(pos);
        if (!RemoteInteractRules.isBindableGuiBlock(world, pos, state)) {
            player.displayClientMessage(Component.translatable("message.neurolink.remote_interact_target_missing"), true);
            return;
        }

        BlockHitResult syntheticHit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false);
        executeInteract(player, comp, equipped, world, pos, state, syntheticHit, maxRange);
    }

    public static void unbindTarget(ServerPlayer player, int index) {
        if (player == null || player.hasDisconnected() || index < 0) {
            return;
        }
        PlayerNeuralComponent comp = ModComponents.getPlayerNeural(player);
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
        Component blockName = resolveTargetDisplayName(player.serverLevel(), removed);
        player.level().playSound(null, player.blockPosition(), ModSounds.REMOTE_INTERACT_UNBIND.get(),
                SoundSource.PLAYERS, 0.5f, 0.9f);
        player.displayClientMessage(Component.translatable("message.neurolink.remote_interact_unbound", blockName), true);
    }

    private static Component resolveBlockDefaultDisplayName(ServerLevel world, BlockPos pos, BlockState state) {
        if (world != null && pos != null && world.hasChunkAt(pos)) {
            BlockEntity be = world.getBlockEntity(pos);
            if (be instanceof Nameable nameable && nameable.hasCustomName() && nameable.getCustomName() != null) {
                return nameable.getCustomName();
            }
        }
        return state != null ? state.getBlock().getName() : Component.empty();
    }

    private static Component resolveTargetDisplayName(ServerLevel world, RemoteInteractBindings.BoundTarget target) {
        if (target == null) {
            return Component.empty();
        }
        if (target.hasCustomName()) {
            return Component.literal(target.customName());
        }
        if (world != null
                && world.dimension().location().toString().equals(target.dimensionId())
                && world.hasChunkAt(target.pos())) {
            BlockEntity be = world.getBlockEntity(target.pos());
            if (be instanceof Nameable nameable && nameable.hasCustomName() && nameable.getCustomName() != null) {
                return nameable.getCustomName();
            }
        }
        ResourceLocation blockId = ResourceLocation.tryParse(target.blockId());
        Block block = blockId != null ? BuiltInRegistries.BLOCK.get(blockId) : null;
        return block != null ? block.getName() : Component.literal(target.blockId());
    }

    public static boolean isAuthorizedRemoteSession(Player player, Level world, BlockPos pos) {
        if (!(player instanceof ServerPlayer serverPlayer) || world == null || pos == null) {
            return false;
        }
        if (serverPlayer.hasDisconnected() || serverPlayer.isSpectator()) {
            return false;
        }
        RemoteSession session = ACTIVE_SESSIONS.get(serverPlayer.getUUID());
        if (session == null || !world.dimension().equals(session.dimensionKey()) || !session.matchesPos(pos)) {
            return false;
        }
        PlayerNeuralComponent comp = ModComponents.getPlayerNeural(serverPlayer);
        if (comp.isConsciousnessDetached()) {
            return false;
        }
        ItemStack equipped = comp.getEquippedInterface();
        if (!NeuralInterfaceItem.hasChip(equipped, NeuralChipType.REMOTE_INTERACT)) {
            return false;
        }
        if (session.syncId() >= 0) {
            if (serverPlayer.containerMenu == serverPlayer.inventoryMenu
                    || serverPlayer.containerMenu.containerId != session.syncId()) {
                return false;
            }
        }
        double distSq = serverPlayer.getEyePosition().distanceToSqr(Vec3.atCenterOf(session.primaryPos()));
        return RemoteInteractRules.isWithinRangeSq(distSq, session.maxRange());
    }

    private static void executeInteract(
            ServerPlayer player,
            PlayerNeuralComponent comp,
            ItemStack equipped,
            ServerLevel world,
            BlockPos pos,
            BlockState state,
            BlockHitResult hit,
            double maxKeepRange
    ) {
        int energyCost = RemoteInteractRules.getInteractEnergyCost();
        if (!player.isCreative() && !NeuralInterfaceItem.hasEnergy(equipped, energyCost)) {
            player.displayClientMessage(Component.translatable("message.neurolink.remote_interact_no_energy",
                    energyCost), true);
            return;
        }

        boolean expectsGui = RemoteInteractRules.isGuiInteractBlock(world, pos, state);
        boolean redstoneSwitch = RemoteInteractRules.isInteractableRedstoneBlock(state);
        BlockPos secondaryPos = resolveDoubleChestPartner(world, pos, state);
        AbstractContainerMenu beforeHandler = player.containerMenu;

        if (expectsGui) {
            ACTIVE_SESSIONS.put(player.getUUID(), new RemoteSession(
                    world.dimension(), pos, secondaryPos, -1, maxKeepRange
            ));
        }

        InteractionResult result = state.use(world, player, InteractionHand.MAIN_HAND, hit);
        boolean screenOpened = player.containerMenu != beforeHandler
                && player.containerMenu != player.inventoryMenu;

        if (screenOpened) {
            ACTIVE_SESSIONS.put(player.getUUID(), new RemoteSession(
                    world.dimension(), pos, secondaryPos, player.containerMenu.containerId, maxKeepRange
            ));
        } else if (expectsGui) {
            ACTIVE_SESSIONS.remove(player.getUUID());
        }

        if (!RemoteInteractRules.shouldConsumeEnergy(expectsGui, screenOpened, result.consumesAction())) {
            return;
        }

        if (!NeuralInterfaceItem.tryConsumeEnergy(player, comp, energyCost)) {
            if (screenOpened) {
                clearSession(player, true);
            }
            player.displayClientMessage(Component.translatable("message.neurolink.remote_interact_no_energy",
                    energyCost), true);
            return;
        }

        if (redstoneSwitch) {
            world.playSound(null, pos, ModSounds.REMOTE_INTERACT_TARGET_PULSE.get(),
                    SoundSource.PLAYERS, 0.8f, 1.4f);
        } else if (screenOpened) {
            world.playSound(null, player.blockPosition(), ModSounds.REMOTE_INTERACT_TRIGGER.get(),
                    SoundSource.PLAYERS, 0.35f, 1.45f);
        }
    }

    private static BlockHitResult raycastInteractRange(ServerPlayer player) {
        Vec3 start = player.getEyePosition();
        Vec3 look = player.getViewVector(1.0f).normalize();
        Vec3 end = start.add(look.scale(RemoteInteractRules.getMaxInteractRange()));
        return player.level().clip(new ClipContext(
                start,
                end,
                ClipContext.Block.OUTLINE,
                ClipContext.Fluid.NONE,
                player
        ));
    }

    private static void syncOpenInterfaceScreen(ServerPlayer player) {
        if (player.containerMenu instanceof NeuralInterfaceScreenHandler handler) {
            handler.reloadChipsFromComponent();
            handler.broadcastChanges();
        }
    }

    private static void tickServer(MinecraftServer server) {
        for (ServerPlayer player : List.copyOf(server.getPlayerList().getPlayers())) {
            RemoteSession session = ACTIVE_SESSIONS.get(player.getUUID());
            if (session == null) {
                continue;
            }
            if (!isSessionStillValid(player, session)) {
                clearSession(player, true);
            }
        }
    }

    private static boolean isSessionStillValid(ServerPlayer player, RemoteSession session) {
        if (!player.isAlive() || player.hasDisconnected() || player.isSpectator()) {
            return false;
        }
        if (!player.level().dimension().equals(session.dimensionKey())) {
            return false;
        }
        if (player.containerMenu == player.inventoryMenu
                || (session.syncId() >= 0 && player.containerMenu.containerId != session.syncId())) {
            return false;
        }
        PlayerNeuralComponent comp = ModComponents.getPlayerNeural(player);
        if (comp.isConsciousnessDetached()) {
            return false;
        }
        ItemStack equipped = comp.getEquippedInterface();
        if (!NeuralInterfaceItem.hasChip(equipped, NeuralChipType.REMOTE_INTERACT)) {
            return false;
        }
        if (player.level().getBlockState(session.primaryPos()).is(ModTags.Blocks.REMOTE_INTERACT_BLACKLIST)) {
            return false;
        }
        double distSq = player.getEyePosition().distanceToSqr(Vec3.atCenterOf(session.primaryPos()));
        return RemoteInteractRules.isWithinRangeSq(distSq, session.maxRange());
    }

    private static void clearSession(ServerPlayer player, boolean closeMatchingScreen) {
        if (player == null) {
            return;
        }
        RemoteSession removed = ACTIVE_SESSIONS.remove(player.getUUID());
        if (closeMatchingScreen
                && removed != null
                && player.containerMenu != player.inventoryMenu
                && (removed.syncId() < 0 || player.containerMenu.containerId == removed.syncId())) {
            player.closeContainer();
        }
    }

    private static BlockPos resolveDoubleChestPartner(Level world, BlockPos pos, BlockState state) {
        if (state.getBlock() instanceof ChestBlock
                && ChestBlock.getBlockType(state) != DoubleBlockCombiner.BlockType.SINGLE) {
            return pos.relative(ChestBlock.getConnectedDirection(state)).immutable();
        }
        return null;
    }
}
