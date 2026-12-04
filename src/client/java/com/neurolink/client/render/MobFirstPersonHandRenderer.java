package com.neurolink.client.render;

import com.neurolink.client.ClientProjectionState;
import com.neurolink.logic.MobFirstPersonHandMath;
import com.neurolink.logic.MobFirstPersonHandMath.FirstPersonHandMode;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.model.json.ModelTransformationMode;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.mob.AbstractSkeletonEntity;
import net.minecraft.entity.mob.DrownedEntity;
import net.minecraft.entity.mob.EndermanEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.SkeletonEntity;
import net.minecraft.entity.mob.StrayEntity;
import net.minecraft.entity.mob.ZombieEntity;
import net.minecraft.entity.mob.ZombifiedPiglinEntity;
import net.minecraft.item.BowItem;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Arm;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;

/**
 * Renders first-person possessed mob arms, held weapons (bows/tridents/swords), and Enderman carried blocks
 * from {@code HeldItemRenderer.renderItem}, reusing vanilla mob renderers and textures cleanly.
 */
public final class MobFirstPersonHandRenderer {
    private static final Identifier DROWNED_OUTER_TEXTURE = new Identifier("textures/entity/zombie/drowned_outer_layer.png");
    private static final Identifier STRAY_OUTER_TEXTURE = new Identifier("textures/entity/skeleton/stray_overlay.png");

    private static float smoothedBowFovOffset = 0.0f;

    private MobFirstPersonHandRenderer() {
    }

    public static void reset() {
        smoothedBowFovOffset = 0.0f;
    }

    public static FirstPersonHandMode resolveMode(MobEntity mob) {
        if (mob == null) {
            return FirstPersonHandMode.NONE;
        }
        boolean isDrowned = mob instanceof DrownedEntity;
        boolean isZombieVariant = mob instanceof ZombieEntity && !(mob instanceof ZombifiedPiglinEntity);
        boolean isEnderman = mob instanceof EndermanEntity;
        boolean isSkeletonVariant = mob instanceof SkeletonEntity || mob instanceof StrayEntity;
        return MobFirstPersonHandMath.classifyHandMode(isDrowned, isZombieVariant, isEnderman, isSkeletonVariant);
    }

    /**
     * Computes smooth first-person FOV zoom offset while drawing a Skeleton/Stray bow.
     */
    public static float getBowDrawFovOffset(MinecraftClient client, float tickDelta) {
        float targetOffset = 0.0f;
        if (ClientProjectionState.isProjecting() && client != null && client.world != null) {
            Entity possessed = client.world.getEntityById(ClientProjectionState.getPossessedEntityId());
            if (possessed instanceof AbstractSkeletonEntity skeleton
                    && (skeleton instanceof SkeletonEntity || skeleton instanceof StrayEntity)) {
                int drawTicks = resolveDrawTicks(skeleton);
                if (drawTicks > 0) {
                    float partial = skeleton.isUsingItem() ? tickDelta : 0.0f;
                    float pull = MobFirstPersonHandMath.computeBowPullProgress(drawTicks, partial);
                    targetOffset = MobFirstPersonHandMath.computeBowDrawFovOffset(pull);
                }
            }
        }
        smoothedBowFovOffset = MathHelper.lerp(0.28f, smoothedBowFovOffset, targetOffset);
        if (Math.abs(smoothedBowFovOffset) < 1.0E-3f && targetOffset == 0.0f) {
            smoothedBowFovOffset = 0.0f;
        }
        return smoothedBowFovOffset;
    }

    public static void render(
            MinecraftClient client,
            MatrixStack matrices,
            VertexConsumerProvider.Immediate consumers,
            float tickDelta,
            int fallbackLight
    ) {
        if (client == null || client.world == null || !ClientProjectionState.isProjecting()) {
            return;
        }
        Entity target = client.world.getEntityById(ClientProjectionState.getPossessedEntityId());
        if (!(target instanceof MobEntity mob)) {
            return;
        }
        FirstPersonHandMode mode = resolveMode(mob);
        if (mode == FirstPersonHandMode.NONE) {
            return;
        }

        EntityRenderer<? super MobEntity> renderer = client.getEntityRenderDispatcher().getRenderer(mob);
        if (!(renderer instanceof LivingEntityRenderer<?, ?> livingRenderer)
                || !(livingRenderer.getModel() instanceof BipedEntityModel<?> biped)) {
            return;
        }

        Identifier baseTexture = renderer.getTexture(mob);
        Identifier overlayTexture = mob instanceof DrownedEntity
                ? DROWNED_OUTER_TEXTURE
                : (mob instanceof StrayEntity ? STRAY_OUTER_TEXTURE : null);
        int light = client.getEntityRenderDispatcher().getLight(mob, tickDelta);
        if (light <= 0) {
            light = fallbackLight;
        }

        float swing = mob.getHandSwingProgress(tickDelta);
        float walkSpeed = mob.limbAnimator.getSpeed(tickDelta);
        float walkPos = mob.limbAnimator.getPos(tickDelta);
        float breathY = MobFirstPersonHandMath.computeBreathingSwayY(System.currentTimeMillis());

        switch (mode) {
            case ZOMBIE_REACH, DROWNED_REACH -> renderZombieOrDrownedHands(
                    client, mob, biped, baseTexture, overlayTexture, matrices, consumers, light, swing, walkSpeed, walkPos, breathY
            );
            case ENDERMAN_REACH -> renderEndermanHands(
                    client, (EndermanEntity) mob, biped, baseTexture, matrices, consumers, light, swing, walkSpeed, walkPos, breathY
            );
            case SKELETON_BOW -> renderSkeletonBowView(
                    client, (AbstractSkeletonEntity) mob, biped, baseTexture, overlayTexture, matrices, consumers, light, tickDelta, swing, walkSpeed, walkPos, breathY
            );
            case NONE -> {
            }
        }
    }

    private static void renderZombieOrDrownedHands(
            MinecraftClient client,
            MobEntity mob,
            BipedEntityModel<?> model,
            Identifier baseTex,
            Identifier overlayTex,
            MatrixStack matrices,
            VertexConsumerProvider consumers,
            int light,
            float swing,
            float walkSpeed,
            float walkPos,
            float breathY
    ) {
        ItemStack mainStack = mob.getMainHandStack();
        float walkBob = MathHelper.sin(walkPos * 0.6f) * walkSpeed * 0.045f;
        float swingSin = MathHelper.sin(MathHelper.sqrt(swing) * (float) Math.PI);

        // Left forward-reaching undead arm
        renderReachArm(model.leftArm, baseTex, overlayTex, matrices, consumers, light,
                -0.52f, -0.45f + breathY - walkBob, -0.34f,
                -78.0f, -12.0f, -6.0f, 1.0f, 1.0f);

        // Right forward-reaching undead arm (punches ahead on swing)
        renderReachArm(model.rightArm, baseTex, overlayTex, matrices, consumers, light,
                0.52f - swingSin * 0.10f, -0.44f + breathY + walkBob + swingSin * 0.06f, -0.34f - swingSin * 0.24f,
                -78.0f - swingSin * 26.0f, 12.0f + swingSin * 16.0f, 6.0f, 1.0f, 1.0f);

        if (!mainStack.isEmpty()) {
            renderHeldItemFirstPerson(client, mob, mainStack, ModelTransformationMode.FIRST_PERSON_RIGHT_HAND,
                    false, matrices, consumers, light, swing, Arm.RIGHT);
        }
    }

    private static void renderEndermanHands(
            MinecraftClient client,
            EndermanEntity enderman,
            BipedEntityModel<?> model,
            Identifier baseTex,
            MatrixStack matrices,
            VertexConsumerProvider consumers,
            int light,
            float swing,
            float walkSpeed,
            float walkPos,
            float breathY
    ) {
        BlockState carried = enderman.getCarriedBlock();
        boolean carrying = carried != null && !carried.isAir();
        float walkBob = MathHelper.sin(walkPos * 0.55f) * walkSpeed * 0.04f;
        float swingSin = MathHelper.sin(MathHelper.sqrt(swing) * (float) Math.PI);

        // Enderman arms are 30px long natively; scale length cleanly so slender black limbs frame lower corners.
        float lenScale = carrying ? 0.42f : 0.48f;
        float armPitch = carrying ? -70.0f : -75.0f;
        float armYaw = carrying ? 20.0f : 15.0f;

        renderReachArm(model.leftArm, baseTex, null, matrices, consumers, light,
                -0.54f, -0.48f + breathY - walkBob, -0.24f,
                armPitch, -armYaw, -4.0f, 1.0f, lenScale);

        renderReachArm(model.rightArm, baseTex, null, matrices, consumers, light,
                0.54f - swingSin * 0.14f, -0.47f + breathY + walkBob + swingSin * 0.06f, -0.24f - swingSin * 0.28f,
                armPitch - swingSin * 28.0f, armYaw + swingSin * 18.0f, 4.0f, 1.0f, lenScale);

        if (carrying) {
            matrices.push();
            matrices.translate(0.0f, -0.48f + breathY, -0.84f);
            matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(22.0f));
            matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-12.0f));
            matrices.scale(0.36f, 0.36f, 0.36f);
            matrices.translate(-0.5f, -0.5f, -0.5f);
            client.getBlockRenderManager().renderBlockAsEntity(carried, matrices, consumers, light, OverlayTexture.DEFAULT_UV);
            matrices.pop();
        }
    }

    private static void renderSkeletonBowView(
            MinecraftClient client,
            AbstractSkeletonEntity skeleton,
            BipedEntityModel<?> model,
            Identifier baseTex,
            Identifier overlayTex,
            MatrixStack matrices,
            VertexConsumerProvider consumers,
            int light,
            float tickDelta,
            float swing,
            float walkSpeed,
            float walkPos,
            float breathY
    ) {
        ItemStack mainStack = skeleton.getMainHandStack();
        ItemStack offStack = skeleton.getOffHandStack();
        boolean bowInMain = mainStack.getItem() instanceof BowItem;
        boolean bowInOff = !bowInMain && offStack.getItem() instanceof BowItem;
        ItemStack bowStack = bowInMain ? mainStack : (bowInOff ? offStack : ItemStack.EMPTY);

        if (bowStack.isEmpty()) {
            // Unarmed or melee-weapon skeleton renders bony right arm cleanly.
            float walkBob = MathHelper.sin(walkPos * 0.6f) * walkSpeed * 0.04f;
            float swingSin = MathHelper.sin(MathHelper.sqrt(swing) * (float) Math.PI);
            renderReachArm(model.rightArm, baseTex, overlayTex, matrices, consumers, light,
                    0.52f - swingSin * 0.12f, -0.45f + breathY + walkBob, -0.34f - swingSin * 0.24f,
                    -78.0f - swingSin * 26.0f, 12.0f + swingSin * 16.0f, 6.0f, 1.0f, 1.0f);
            if (!mainStack.isEmpty()) {
                renderHeldItemFirstPerson(client, skeleton, mainStack, ModelTransformationMode.FIRST_PERSON_RIGHT_HAND,
                        false, matrices, consumers, light, swing, Arm.RIGHT);
            }
            return;
        }

        // Player-equivalent bow rendering: hide skeletal arms in both idle hold and draw states,
        // and apply vanilla HeldItemRenderer equip, swing, and UseAction.BOW transforms directly.
        Arm bowArm = bowInMain ? Arm.RIGHT : Arm.LEFT;
        int side = bowArm == Arm.RIGHT ? 1 : -1;
        ModelTransformationMode mode = bowInMain
                ? ModelTransformationMode.FIRST_PERSON_RIGHT_HAND
                : ModelTransformationMode.FIRST_PERSON_LEFT_HAND;
        boolean leftHanded = !bowInMain;

        int drawTicks = resolveDrawTicks(skeleton);
        float partial = skeleton.isUsingItem() ? tickDelta : 0.0f;

        matrices.push();
        if (drawTicks > 0) {
            applyEquipOffset(matrices, bowArm);
            matrices.translate(side * -0.2785682f, 0.18344387f, 0.15731531f);
            matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-13.935f));
            matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(side * 35.3f));
            matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(side * -9.785f));

            float rawTicks = Math.max(0.0f, drawTicks + partial - 1.0f);
            float pull = MobFirstPersonHandMath.computeBowPullProgress(drawTicks, partial);
            if (pull > 0.1f) {
                float wobble = MathHelper.sin((rawTicks - 0.1f) * 1.3f) * (pull - 0.1f);
                matrices.translate(0.0f, wobble * 0.004f, 0.0f);
            }
            matrices.translate(0.0f, 0.0f, pull * 0.04f);
            matrices.scale(1.0f, 1.0f, 1.0f + pull * 0.2f);
            matrices.multiply(RotationAxis.NEGATIVE_Y.rotationDegrees(side * 45.0f));
        } else {
            applySwingTranslate(matrices, bowArm, swing);
            applyEquipOffset(matrices, bowArm);
            applySwingOffset(matrices, bowArm, swing);
        }

        client.getItemRenderer().renderItem(
                skeleton,
                bowStack,
                mode,
                leftHanded,
                matrices,
                consumers,
                skeleton.getWorld(),
                light,
                OverlayTexture.DEFAULT_UV,
                skeleton.getId()
        );
        matrices.pop();
    }

    private static int resolveDrawTicks(AbstractSkeletonEntity skeleton) {
        int synced = ClientProjectionState.getAbilityStateTicks();
        int vanillaUse = skeleton.isUsingItem() ? skeleton.getItemUseTime() : 0;
        return Math.max(synced, vanillaUse);
    }

    private static void renderHeldItemFirstPerson(
            MinecraftClient client,
            MobEntity mob,
            ItemStack stack,
            ModelTransformationMode mode,
            boolean leftHanded,
            MatrixStack matrices,
            VertexConsumerProvider consumers,
            int light,
            float swing,
            Arm arm
    ) {
        matrices.push();
        applySwingTranslate(matrices, arm, swing);
        applyEquipOffset(matrices, arm);
        applySwingOffset(matrices, arm, swing);
        client.getItemRenderer().renderItem(
                mob,
                stack,
                mode,
                leftHanded,
                matrices,
                consumers,
                mob.getWorld(),
                light,
                OverlayTexture.DEFAULT_UV,
                mob.getId() + mode.ordinal()
        );
        matrices.pop();
    }

    private static void applyEquipOffset(MatrixStack matrices, Arm arm) {
        int side = arm == Arm.RIGHT ? 1 : -1;
        matrices.translate(side * 0.56f, -0.52f, -0.72f);
    }

    private static void applySwingTranslate(MatrixStack matrices, Arm arm, float swingProgress) {
        if (swingProgress <= 0.0f) {
            return;
        }
        int side = arm == Arm.RIGHT ? 1 : -1;
        float swingSqrtSin = MathHelper.sin(MathHelper.sqrt(swingProgress) * (float) Math.PI);
        matrices.translate(side * -0.4f * swingSqrtSin,
                0.2f * MathHelper.sin(MathHelper.sqrt(swingProgress) * (float) (Math.PI * 2.0)),
                -0.2f * MathHelper.sin(swingProgress * (float) Math.PI));
    }

    private static void applySwingOffset(MatrixStack matrices, Arm arm, float swingProgress) {
        if (swingProgress <= 0.0f) {
            return;
        }
        int side = arm == Arm.RIGHT ? 1 : -1;
        float swingSqSin = MathHelper.sin(swingProgress * swingProgress * (float) Math.PI);
        float swingSqrtSin = MathHelper.sin(MathHelper.sqrt(swingProgress) * (float) Math.PI);
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(side * (45.0f + swingSqSin * -20.0f)));
        matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(side * swingSqrtSin * -20.0f));
        matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(swingSqrtSin * -80.0f));
        matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(side * -45.0f));
    }

    private static void renderReachArm(
            ModelPart arm,
            Identifier baseTex,
            Identifier overlayTex,
            MatrixStack matrices,
            VertexConsumerProvider consumers,
            int light,
            float tx,
            float ty,
            float tz,
            float pitchDeg,
            float yawDeg,
            float rollDeg,
            float thicknessScale,
            float lengthScale
    ) {
        if (arm == null) {
            return;
        }
        float oldPivotX = arm.pivotX;
        float oldPivotY = arm.pivotY;
        float oldPivotZ = arm.pivotZ;
        float oldPitch = arm.pitch;
        float oldYaw = arm.yaw;
        float oldRoll = arm.roll;

        try {
            arm.pivotX = 0.0f;
            arm.pivotY = 0.0f;
            arm.pivotZ = 0.0f;
            arm.pitch = 0.0f;
            arm.yaw = 0.0f;
            arm.roll = 0.0f;

            matrices.push();
            matrices.translate(tx, ty, tz);
            matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(yawDeg));
            matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(pitchDeg));
            matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(rollDeg));
            matrices.scale(thicknessScale, lengthScale, thicknessScale);

            arm.render(matrices, consumers.getBuffer(RenderLayer.getEntityCutoutNoCull(baseTex)),
                    light, OverlayTexture.DEFAULT_UV);
            if (overlayTex != null) {
                matrices.push();
                matrices.scale(1.06f, 1.02f, 1.06f);
                arm.render(matrices, consumers.getBuffer(RenderLayer.getEntityCutoutNoCull(overlayTex)),
                        light, OverlayTexture.DEFAULT_UV);
                matrices.pop();
            }
            matrices.pop();
        } finally {
            arm.pivotX = oldPivotX;
            arm.pivotY = oldPivotY;
            arm.pivotZ = oldPivotZ;
            arm.pitch = oldPitch;
            arm.yaw = oldYaw;
            arm.roll = oldRoll;
        }
    }
}
