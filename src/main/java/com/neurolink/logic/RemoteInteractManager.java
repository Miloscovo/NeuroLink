package com.neurolink.logic;

import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.item.NeuralInterfaceItem;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityWorldChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.block.BlockState;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.DoubleBlockProperties;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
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
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Handles Remote Interact Chip execution within 24 blocks and maintains active remote screen
 * sessions until the player closes the screen, moves out of range, or loses chip access.
 */
public final class RemoteInteractManager {
    private record RemoteSession(
            RegistryKey<World> dimensionKey,
            BlockPos primaryPos,
            BlockPos secondaryPos,
            int syncId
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
        if (comp.isProjecting() || player.isSpectator()) {
            return;
        }
        ItemStack equipped = comp.getEquippedInterface();
        if (!NeuralInterfaceItem.hasChip(equipped, NeuralChipType.REMOTE_INTERACT)) {
            return;
        }

        Vec3d start = player.getEyePos();
        Vec3d look = player.getRotationVec(1.0f).normalize();
        Vec3d end = start.add(look.multiply(RemoteInteractRules.MAX_INTERACT_RANGE));

        BlockHitResult hit = player.getWorld().raycast(new RaycastContext(
                start,
                end,
                RaycastContext.ShapeType.OUTLINE,
                RaycastContext.FluidHandling.NONE,
                player
        ));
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

        if (!player.isCreative() && !NeuralInterfaceItem.hasEnergy(equipped, RemoteInteractRules.INTERACT_ENERGY_COST)) {
            player.sendMessage(Text.translatable("message.neurolink.remote_interact_no_energy",
                    RemoteInteractRules.INTERACT_ENERGY_COST), true);
            return;
        }

        boolean expectsGui = RemoteInteractRules.isGuiInteractBlock(world, pos, state);
        boolean redstoneSwitch = RemoteInteractRules.isInteractableRedstoneBlock(state);
        BlockPos secondaryPos = resolveDoubleChestPartner(world, pos, state);
        ScreenHandler beforeHandler = player.currentScreenHandler;

        if (expectsGui) {
            ACTIVE_SESSIONS.put(player.getUuid(), new RemoteSession(world.getRegistryKey(), pos, secondaryPos, -1));
        }

        ActionResult result = state.onUse(world, player, Hand.MAIN_HAND, hit);
        boolean screenOpened = player.currentScreenHandler != beforeHandler
                && player.currentScreenHandler != player.playerScreenHandler;

        if (screenOpened) {
            ACTIVE_SESSIONS.put(
                    player.getUuid(),
                    new RemoteSession(world.getRegistryKey(), pos, secondaryPos, player.currentScreenHandler.syncId)
            );
        } else if (expectsGui) {
            ACTIVE_SESSIONS.remove(player.getUuid());
        }

        if (!RemoteInteractRules.shouldConsumeEnergy(expectsGui, screenOpened, result.isAccepted())) {
            return;
        }

        if (!NeuralInterfaceItem.tryConsumeEnergy(player, comp, RemoteInteractRules.INTERACT_ENERGY_COST)) {
            if (screenOpened) {
                clearSession(player, true);
            }
            player.sendMessage(Text.translatable("message.neurolink.remote_interact_no_energy",
                    RemoteInteractRules.INTERACT_ENERGY_COST), true);
            return;
        }

        if (redstoneSwitch) {
            // Audio feedback only (no bubble pop particles on redstone blocks)
            world.playSound(null, pos, SoundEvents.BLOCK_SCULK_SENSOR_CLICKING,
                    SoundCategory.PLAYERS, 0.8f, 1.4f);
        } else if (screenOpened) {
            world.playSound(null, player.getBlockPos(), SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME,
                    SoundCategory.PLAYERS, 0.35f, 1.45f);
        }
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
        return RemoteInteractRules.isWithinInteractRangeSq(distSq);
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
        double distSq = player.getEyePos().squaredDistanceTo(Vec3d.ofCenter(session.primaryPos()));
        return RemoteInteractRules.isWithinInteractRangeSq(distSq);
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
