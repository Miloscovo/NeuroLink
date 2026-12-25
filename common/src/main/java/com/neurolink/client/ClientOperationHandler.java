package com.neurolink.client;

import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.entity.TelekineticToolEntity;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.logic.NeuralChipType;
import com.neurolink.logic.TelekineticOperationConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PickaxeItem;
import net.minecraft.world.item.ShearsItem;
import net.minecraft.world.item.ShovelItem;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import java.util.UUID;

/**
 * Tracks client-side Telekinetic Operation telemetry, scans aimed mineable/interactable targets
 * for local highlighting and HUD deploy/retarget previews, and validates retarget reachability.
 */
public final class ClientOperationHandler {
    private record ToolTargetPreview(
            BlockPos blockPos,
            BlockState blockState,
            Component label,
            boolean optimal
    ) {
    }

    private static float operationOverload = 0.0f;
    private static BlockPos aimedBlockPos = null;
    private static BlockState aimedBlockState = null;
    private static boolean aimedBlockOptimal = true;
    private static Component retargetLabel = null;
    private static boolean retargetOptimal = true;

    private ClientOperationHandler() {
    }

    public static float getOperationOverload() {
        return operationOverload;
    }

    public static BlockPos getAimedBlockPos() {
        return aimedBlockPos;
    }

    public static BlockState getAimedBlockState() {
        return aimedBlockState;
    }

    public static boolean isAimedBlockOptimal() {
        return aimedBlockOptimal;
    }

    public static Component getRetargetLabel() {
        return retargetLabel;
    }

    public static boolean isRetargetOptimal() {
        return retargetOptimal;
    }

    public static boolean isHighlightedTool(Entity entity) {
        if (!(entity instanceof TelekineticToolEntity tool) || !tool.isAlive()) {
            return false;
        }
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || ClientProjectionState.isProjecting() || ClientStealthState.isStealthingOrPlayingBack()) {
            return false;
        }
        return tool.getOwnerUuid()
                .map(ownerUuid -> ownerUuid.equals(client.player.getUUID()))
                .orElse(false);
    }

    public static int getToolOutlineColor(TelekineticToolEntity tool) {
        return TelekineticOperationConstants.resolveToolOutlineColor(
                tool != null && tool.isWorking(),
                operationOverload
        );
    }

    public static void onTelemetryPacket(float overload) {
        operationOverload = overload;
    }

    public static void reset() {
        operationOverload = 0.0f;
        clearAimedAndPreviews();
    }

    public static void tick(Minecraft client) {
        if (client.player == null || client.level == null || client.player.isSpectator()
                || ClientProjectionState.isProjecting() || ClientStealthState.isStealthingOrPlayingBack()) {
            clearAimedAndPreviews();
            return;
        }
        PlayerNeuralComponent comp = ModComponents.getPlayerNeural(client.player);
        ItemStack equipped = comp.getEquippedInterface();
        if (!(equipped.getItem() instanceof NeuralInterfaceItem iface)
                || !NeuralInterfaceItem.hasChip(equipped, NeuralChipType.REMOTE_WORK)) {
            clearAimedAndPreviews();
            return;
        }

        double maxRange = TelekineticOperationConstants.getMaxRange(iface.getTier());
        if (comp.hasActiveTool() && !comp.getActiveToolStack().isEmpty()) {
            ToolTargetPreview preview = evaluateLookTarget(client, comp.getActiveToolStack(), maxRange);
            if (preview != null) {
                aimedBlockPos = preview.blockPos();
                aimedBlockState = preview.blockState();
                aimedBlockOptimal = preview.optimal();
                retargetLabel = preview.label();
                retargetOptimal = preview.optimal();
            } else {
                clearActiveAimed();
            }
            return;
        }

        clearActiveAimed();
    }

    private static ToolTargetPreview evaluateLookTarget(Minecraft client, ItemStack toolStack, double maxRange) {
        Vec3 start = client.player.getEyePosition(1.0f);
        Vec3 look = client.player.getViewVector(1.0f).normalize();
        Vec3 end = start.add(look.scale(maxRange));

        BlockHitResult blockHit = client.level.clip(new ClipContext(
                start, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, client.player
        ));
        double blockDistSq = blockHit.getType() != HitResult.Type.MISS
                ? start.distanceToSqr(blockHit.getLocation())
                : maxRange * maxRange;

        Item item = toolStack.getItem();
        if (item instanceof ShearsItem) {
            Vec3 clampedEnd = start.add(look.scale(Math.sqrt(blockDistSq)));
            AABB box = client.player.getBoundingBox().expandTowards(look.scale(maxRange)).inflate(1.0);
            EntityHitResult entityHit = ProjectileUtil.getEntityHitResult(
                    client.player,
                    start,
                    clampedEnd,
                    box,
                    e -> e instanceof Sheep sheep && sheep.isAlive() && sheep.readyForShearing(),
                    blockDistSq
            );
            if (entityHit != null) {
                return new ToolTargetPreview(null, null, entityHit.getEntity().getDisplayName(), true);
            }
        }

        if (blockHit.getType() != HitResult.Type.BLOCK) {
            return null;
        }

        BlockPos pos = blockHit.getBlockPos();
        BlockState state = client.level.getBlockState(pos);
        if (!TelekineticOperationConstants.isSupportedTargetBlock(client.level, pos, state, toolStack)) {
            return null;
        }
        GameType gameMode = client.gameMode != null ? client.gameMode.getPlayerMode() : GameType.SURVIVAL;
        if (!TelekineticOperationConstants.canToolModifyBlock(client.level, client.player, gameMode, pos, state, toolStack)) {
            return null;
        }

        boolean optimal = !(item instanceof PickaxeItem || item instanceof AxeItem || item instanceof ShovelItem)
                || !state.requiresCorrectToolForDrops()
                || toolStack.isCorrectToolForDrops(state);
        return new ToolTargetPreview(pos.immutable(), state, state.getBlock().getName(), optimal);
    }

    private static void clearActiveAimed() {
        aimedBlockPos = null;
        aimedBlockState = null;
        aimedBlockOptimal = true;
        retargetLabel = null;
        retargetOptimal = true;
    }

    private static void clearAimedAndPreviews() {
        clearActiveAimed();
    }

    public static boolean hasValidRetargetTarget(Minecraft client) {
        if (client.player == null || client.level == null || client.player.isSpectator() || ClientProjectionState.isProjecting()) {
            return false;
        }
        PlayerNeuralComponent comp = ModComponents.getPlayerNeural(client.player);
        if (!comp.hasActiveTool() || comp.getActiveToolStack().isEmpty()) {
            return false;
        }
        ItemStack equipped = comp.getEquippedInterface();
        if (!(equipped.getItem() instanceof NeuralInterfaceItem iface)
                || !NeuralInterfaceItem.hasChip(equipped, NeuralChipType.REMOTE_WORK)) {
            return false;
        }

        double maxRange = TelekineticOperationConstants.getMaxRange(iface.getTier());
        return evaluateLookTarget(client, comp.getActiveToolStack(), maxRange) != null;
    }

    public static TelekineticToolEntity findClientToolEntity(Minecraft client, PlayerNeuralComponent comp) {
        if (client.level == null || client.player == null || !comp.hasActiveTool()) {
            return null;
        }
        UUID targetUuid = comp.getActiveToolEntityUuid();
        if (targetUuid == null) {
            return null;
        }
        for (Entity entity : client.level.entitiesForRendering()) {
            if (entity instanceof TelekineticToolEntity tool && targetUuid.equals(tool.getUUID())) {
                return tool;
            }
        }
        return null;
    }
}
