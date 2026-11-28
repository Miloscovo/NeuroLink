package com.neurolink.client;

import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.entity.TelekineticToolEntity;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.logic.NeuralChipType;
import com.neurolink.logic.TelekineticOperationConstants;
import net.minecraft.block.BlockState;
import net.minecraft.block.CropBlock;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.passive.SheepEntity;
import net.minecraft.entity.projectile.ProjectileUtil;
import net.minecraft.item.*;
import net.minecraft.text.Text;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

import java.util.UUID;

/**
 * Tracks client-side Telekinetic Operation telemetry, scans aimed mineable/interactable targets
 * for local highlighting and HUD deploy/retarget previews, and validates retarget reachability.
 */
public final class ClientOperationHandler {
    private record ToolTargetPreview(
            BlockPos blockPos,
            BlockState blockState,
            Text label,
            boolean optimal
    ) {
    }

    private static float operationOverload = 0.0f;
    private static BlockPos aimedBlockPos = null;
    private static BlockState aimedBlockState = null;
    private static boolean aimedBlockOptimal = true;
    private static Text retargetLabel = null;
    private static boolean retargetOptimal = true;
    private static Text deployPreviewLabel = null;
    private static boolean deployPreviewOptimal = true;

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

    public static Text getRetargetLabel() {
        return retargetLabel;
    }

    public static boolean isRetargetOptimal() {
        return retargetOptimal;
    }

    public static Text getDeployPreviewLabel() {
        return deployPreviewLabel;
    }

    public static boolean isDeployPreviewOptimal() {
        return deployPreviewOptimal;
    }

    public static boolean isHighlightedTool(Entity entity) {
        if (!(entity instanceof TelekineticToolEntity tool) || !tool.isAlive()) {
            return false;
        }
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || ClientProjectionState.isProjecting()) {
            return false;
        }
        return tool.getOwnerUuid()
                .map(ownerUuid -> ownerUuid.equals(client.player.getUuid()))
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

    public static void tick(MinecraftClient client) {
        if (client.player == null || client.world == null || ClientProjectionState.isProjecting()) {
            clearAimedAndPreviews();
            return;
        }
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(client.player);
        ItemStack equipped = comp.getEquippedInterface();
        if (!(equipped.getItem() instanceof NeuralInterfaceItem iface)
                || !NeuralInterfaceItem.hasChip(equipped, NeuralChipType.TELEKINETIC_OPERATION)) {
            clearAimedAndPreviews();
            return;
        }

        double maxRange = TelekineticOperationConstants.getMaxRange(iface.getTier());
        if (comp.hasActiveTool() && !comp.getActiveToolStack().isEmpty()) {
            deployPreviewLabel = null;
            deployPreviewOptimal = true;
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
        ItemStack mainHand = client.player.getMainHandStack();
        if (TelekineticOperationConstants.isSupportedTool(mainHand)
                && !TelekineticOperationConstants.isDurabilityCritical(mainHand)) {
            ToolTargetPreview preview = evaluateLookTarget(client, mainHand, maxRange);
            if (preview != null) {
                deployPreviewLabel = preview.label();
                deployPreviewOptimal = preview.optimal();
                return;
            }
        }
        deployPreviewLabel = null;
        deployPreviewOptimal = true;
    }

    private static ToolTargetPreview evaluateLookTarget(MinecraftClient client, ItemStack toolStack, double maxRange) {
        Vec3d start = client.player.getCameraPosVec(1.0f);
        Vec3d look = client.player.getRotationVec(1.0f).normalize();
        Vec3d end = start.add(look.multiply(maxRange));

        BlockHitResult blockHit = client.world.raycast(new RaycastContext(
                start, end, RaycastContext.ShapeType.OUTLINE, RaycastContext.FluidHandling.NONE, client.player
        ));
        double blockDistSq = blockHit.getType() != HitResult.Type.MISS
                ? start.squaredDistanceTo(blockHit.getPos())
                : maxRange * maxRange;

        Item item = toolStack.getItem();
        if (item instanceof ShearsItem) {
            Vec3d clampedEnd = start.add(look.multiply(Math.sqrt(blockDistSq)));
            Box box = client.player.getBoundingBox().stretch(look.multiply(maxRange)).expand(1.0);
            EntityHitResult entityHit = ProjectileUtil.raycast(
                    client.player,
                    start,
                    clampedEnd,
                    box,
                    e -> e instanceof SheepEntity sheep && sheep.isAlive() && sheep.isShearable(),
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
        BlockState state = client.world.getBlockState(pos);
        if (state.isAir() || state.getHardness(client.world, pos) < 0.0f) {
            return null;
        }

        if (item instanceof PickaxeItem || item instanceof AxeItem || item instanceof ShovelItem) {
            boolean optimal = !state.isToolRequired() || toolStack.isSuitableFor(state);
            return new ToolTargetPreview(pos.toImmutable(), state, state.getBlock().getName(), optimal);
        }
        if (item instanceof HoeItem) {
            boolean valid = (state.getBlock() instanceof CropBlock crop && crop.isMature(state))
                    || TelekineticOperationConstants.isTillableBlock(client.world, pos, state);
            return valid ? new ToolTargetPreview(pos.toImmutable(), state, state.getBlock().getName(), true) : null;
        }
        if (item instanceof ShearsItem) {
            return TelekineticOperationConstants.isShearableBlock(state, toolStack)
                    ? new ToolTargetPreview(pos.toImmutable(), state, state.getBlock().getName(), true)
                    : null;
        }
        if (item instanceof FlintAndSteelItem) {
            return new ToolTargetPreview(pos.toImmutable(), state, state.getBlock().getName(), true);
        }
        return null;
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
        deployPreviewLabel = null;
        deployPreviewOptimal = true;
    }

    public static boolean hasValidRetargetTarget(MinecraftClient client) {
        if (client.player == null || client.world == null || ClientProjectionState.isProjecting()) {
            return false;
        }
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(client.player);
        if (!comp.hasActiveTool()) {
            return false;
        }
        ItemStack equipped = comp.getEquippedInterface();
        if (!(equipped.getItem() instanceof NeuralInterfaceItem iface)
                || !NeuralInterfaceItem.hasChip(equipped, NeuralChipType.TELEKINETIC_OPERATION)) {
            return false;
        }

        double maxRange = TelekineticOperationConstants.getMaxRange(iface.getTier());
        Vec3d start = client.player.getCameraPosVec(1.0f);
        Vec3d look = client.player.getRotationVec(1.0f).normalize();
        Vec3d end = start.add(look.multiply(maxRange));

        BlockHitResult blockHit = client.world.raycast(new RaycastContext(
                start, end, RaycastContext.ShapeType.OUTLINE, RaycastContext.FluidHandling.NONE, client.player
        ));
        double blockDistSq = blockHit.getType() != HitResult.Type.MISS
                ? start.squaredDistanceTo(blockHit.getPos())
                : maxRange * maxRange;

        if (comp.getActiveToolStack().getItem() instanceof ShearsItem) {
            Vec3d clampedEnd = start.add(look.multiply(Math.sqrt(blockDistSq)));
            Box box = client.player.getBoundingBox().stretch(look.multiply(maxRange)).expand(1.0);
            EntityHitResult entityHit = ProjectileUtil.raycast(
                    client.player,
                    start,
                    clampedEnd,
                    box,
                    e -> e instanceof SheepEntity sheep && sheep.isAlive() && sheep.isShearable(),
                    blockDistSq
            );
            if (entityHit != null) {
                return true;
            }
        }

        return blockHit.getType() == HitResult.Type.BLOCK
                && !client.world.getBlockState(blockHit.getBlockPos()).isAir();
    }

    public static TelekineticToolEntity findClientToolEntity(MinecraftClient client, PlayerNeuralComponent comp) {
        if (client.world == null || client.player == null || !comp.hasActiveTool()) {
            return null;
        }
        UUID targetUuid = comp.getActiveToolEntityUuid();
        if (targetUuid == null) {
            return null;
        }
        for (Entity entity : client.world.getEntities()) {
            if (entity instanceof TelekineticToolEntity tool && targetUuid.equals(tool.getUuid())) {
                return tool;
            }
        }
        return null;
    }
}
