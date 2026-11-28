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
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

import java.util.UUID;

/**
 * Tracks client-side Telekinetic Operation telemetry, scans aimed mineable blocks
 * for local highlighting, and validates retarget reachability for R key routing.
 */
public final class ClientOperationHandler {
    private static float operationOverload = 0.0f;
    private static BlockPos aimedBlockPos = null;
    private static BlockState aimedBlockState = null;
    private static boolean aimedBlockOptimal = true;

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

    public static void onTelemetryPacket(float overload) {
        operationOverload = overload;
    }

    public static void reset() {
        operationOverload = 0.0f;
        aimedBlockPos = null;
        aimedBlockState = null;
        aimedBlockOptimal = true;
    }

    public static void tick(MinecraftClient client) {
        if (client.player == null || client.world == null || ClientProjectionState.isProjecting()) {
            clearAimedBlock();
            return;
        }
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(client.player);
        ItemStack equipped = comp.getEquippedInterface();
        if (!(equipped.getItem() instanceof NeuralInterfaceItem iface)
                || !NeuralInterfaceItem.hasChip(equipped, NeuralChipType.TELEKINETIC_OPERATION)) {
            clearAimedBlock();
            return;
        }

        if (!comp.hasActiveTool() || comp.getActiveToolStack().isEmpty()) {
            clearAimedBlock();
            return;
        }
        ItemStack activeTool = comp.getActiveToolStack();

        double maxRange = TelekineticOperationConstants.getMaxRange(iface.getTier());
        Vec3d start = client.player.getCameraPosVec(1.0f);
        Vec3d look = client.player.getRotationVec(1.0f).normalize();
        Vec3d end = start.add(look.multiply(maxRange));

        BlockHitResult blockHit = client.world.raycast(new RaycastContext(
                start, end, RaycastContext.ShapeType.OUTLINE, RaycastContext.FluidHandling.NONE, client.player
        ));
        if (blockHit.getType() != HitResult.Type.BLOCK) {
            clearAimedBlock();
            return;
        }

        BlockPos pos = blockHit.getBlockPos();
        BlockState state = client.world.getBlockState(pos);
        if (state.isAir() || state.getHardness(client.world, pos) < 0.0f) {
            clearAimedBlock();
            return;
        }

        Item item = activeTool.getItem();
        if (item instanceof PickaxeItem || item instanceof AxeItem || item instanceof ShovelItem) {
            aimedBlockPos = pos.toImmutable();
            aimedBlockState = state;
            aimedBlockOptimal = !state.isToolRequired() || activeTool.isSuitableFor(state);
        } else if (item instanceof HoeItem) {
            boolean valid = (state.getBlock() instanceof CropBlock crop && crop.isMature(state))
                    || TelekineticOperationConstants.isTillableBlock(client.world, pos, state);
            if (valid) {
                aimedBlockPos = pos.toImmutable();
                aimedBlockState = state;
                aimedBlockOptimal = true;
            } else {
                clearAimedBlock();
            }
        } else if (item instanceof ShearsItem) {
            if (TelekineticOperationConstants.isShearableBlock(state, activeTool)) {
                aimedBlockPos = pos.toImmutable();
                aimedBlockState = state;
                aimedBlockOptimal = true;
            } else {
                clearAimedBlock();
            }
        } else if (item instanceof FlintAndSteelItem) {
            aimedBlockPos = pos.toImmutable();
            aimedBlockState = state;
            aimedBlockOptimal = true;
        } else {
            clearAimedBlock();
        }
    }

    private static void clearAimedBlock() {
        aimedBlockPos = null;
        aimedBlockState = null;
        aimedBlockOptimal = true;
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
