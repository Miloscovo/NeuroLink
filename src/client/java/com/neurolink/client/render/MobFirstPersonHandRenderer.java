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
import net.minecraft.client.render.entity.model.SinglePartEntityModel;
import net.minecraft.client.render.model.json.ModelTransformationMode;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.CrossbowUser;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.AbstractSkeletonEntity;
import net.minecraft.entity.mob.DrownedEntity;
import net.minecraft.entity.mob.EndermanEntity;
import net.minecraft.entity.mob.EvokerEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.PiglinBruteEntity;
import net.minecraft.entity.mob.PiglinEntity;
import net.minecraft.entity.mob.PillagerEntity;
import net.minecraft.entity.mob.SkeletonEntity;
import net.minecraft.entity.mob.StrayEntity;
import net.minecraft.entity.mob.VexEntity;
import net.minecraft.entity.mob.VindicatorEntity;
import net.minecraft.entity.mob.WardenEntity;
import net.minecraft.entity.mob.WitherSkeletonEntity;
import net.minecraft.entity.mob.ZombieEntity;
import net.minecraft.entity.mob.ZombifiedPiglinEntity;
import net.minecraft.entity.passive.IronGolemEntity;
import net.minecraft.entity.passive.SnowGolemEntity;
import net.minecraft.item.BowItem;
import net.minecraft.item.CrossbowItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.Arm;
import net.minecraft.util.Hand;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;

/**
 * Renders first-person possessed mob arms when empty-handed, attack/cast-only arms for heavy golems,
 * Wardens, Evokers, unarmed Illagers/Vexes, and Snow Golems, and player-equivalent arm-free weapon views
 * whenever the possessed mob holds any weapon or item.
 */
public final class MobFirstPersonHandRenderer {
    private static final Identifier DROWNED_OUTER_TEXTURE = new Identifier("textures/entity/zombie/drowned_outer_layer.png");
    private static final Identifier STRAY_OUTER_TEXTURE = new Identifier("textures/entity/skeleton/stray_overlay.png");

    private static float smoothedBowFovOffset = 0.0f;
    private static float evokerCastBlend = 0.0f;
    private static int lastRenderedEntityId = -1;
    private static long lastRenderFrameMs = 0L;

    private MobFirstPersonHandRenderer() {
    }

    public static void reset() {
        smoothedBowFovOffset = 0.0f;
        evokerCastBlend = 0.0f;
        lastRenderedEntityId = -1;
        lastRenderFrameMs = 0L;
    }

    public static FirstPersonHandMode resolveMode(MobEntity mob) {
        return resolveMode(mob, 1.0f);
    }

    public static FirstPersonHandMode resolveMode(MobEntity mob, float tickDelta) {
        if (mob == null) {
            return FirstPersonHandMode.NONE;
        }
        boolean isDrowned = mob instanceof DrownedEntity;
        boolean isZombieVariant = mob instanceof ZombieEntity && !(mob instanceof ZombifiedPiglinEntity);
        boolean isEnderman = mob instanceof EndermanEntity;
        boolean isSkeletonVariant = mob instanceof SkeletonEntity || mob instanceof StrayEntity;
        boolean isPiglinCrossbow = mob instanceof PiglinEntity piglin
                && (piglin.getMainHandStack().getItem() instanceof CrossbowItem
                || piglin.getOffHandStack().getItem() instanceof CrossbowItem);
        boolean isNetherMelee = mob instanceof ZombifiedPiglinEntity
                || mob instanceof WitherSkeletonEntity
                || mob instanceof PiglinBruteEntity
                || (mob instanceof PiglinEntity && !isPiglinCrossbow);

        boolean isIronGolem = mob instanceof IronGolemEntity;
        boolean isWarden = mob instanceof WardenEntity;
        boolean isEvoker = mob instanceof EvokerEntity;
        boolean isIllagerMelee = mob instanceof VindicatorEntity || mob instanceof PillagerEntity || mob instanceof VexEntity;
        boolean isSnowGolem = mob instanceof SnowGolemEntity;

        boolean supportsAnyFirstPerson = isDrowned || isZombieVariant || isEnderman
                || isSkeletonVariant || isPiglinCrossbow || isNetherMelee
                || isIronGolem || isWarden || isEvoker || isIllagerMelee || isSnowGolem;
        if (!supportsAnyFirstPerson) {
            return FirstPersonHandMode.NONE;
        }

        boolean hasHeldItem = !mob.getMainHandStack().isEmpty() || !mob.getOffHandStack().isEmpty();
        float swing = mob.getHandSwingProgress(tickDelta);
        boolean hasAttackOrCastMotion = (isIronGolem && ((IronGolemEntity) mob).getAttackTicksLeft() > 0)
                || (isWarden && (swing > 0.0f || ClientProjectionState.getAbilityStateTicks() > 0))
                || (isEvoker && (((EvokerEntity) mob).isSpellcasting() || evokerCastBlend > 0.002f))
                || (isIllagerMelee && swing > 0.0f)
                || (isSnowGolem && swing > 0.0f);

        return MobFirstPersonHandMath.classifyHandMode(
                isDrowned, isZombieVariant, isEnderman, isSkeletonVariant,
                isPiglinCrossbow, isNetherMelee,
                isIronGolem, isWarden, isEvoker, isIllagerMelee, isSnowGolem,
                hasHeldItem, hasAttackOrCastMotion
        );
    }

    /**
     * Computes smooth first-person FOV zoom offset while drawing a bow, crossbow, or trident.
     */
    public static float getBowDrawFovOffset(MinecraftClient client, float tickDelta) {
        float targetOffset = 0.0f;
        if (ClientProjectionState.isProjecting() && client != null && client.world != null) {
            Entity possessed = client.world.getEntityById(ClientProjectionState.getPossessedEntityId());
            if (possessed instanceof MobEntity mob) {
                targetOffset = computeAimDrawFovTarget(mob, tickDelta);
            }
        }
        smoothedBowFovOffset = MathHelper.lerp(0.28f, smoothedBowFovOffset, targetOffset);
        if (Math.abs(smoothedBowFovOffset) < 1.0E-3f && targetOffset == 0.0f) {
            smoothedBowFovOffset = 0.0f;
        }
        return smoothedBowFovOffset;
    }

    private static float computeAimDrawFovTarget(MobEntity mob, float tickDelta) {
        int drawTicks = resolveDrawTicks(mob);
        if (drawTicks <= 0) {
            return 0.0f;
        }
        float partial = mob.isUsingItem() ? tickDelta : 0.0f;
        if (mob instanceof AbstractSkeletonEntity skeleton
                && (skeleton instanceof SkeletonEntity || skeleton instanceof StrayEntity)) {
            float pull = MobFirstPersonHandMath.computeBowPullProgress(drawTicks, partial);
            return MobFirstPersonHandMath.computeBowDrawFovOffset(pull);
        }
        if (mob instanceof CrossbowUser) {
            ItemStack cb = findHandStack(mob, stack -> stack.getItem() instanceof CrossbowItem);
            if (!cb.isEmpty()) {
                int pullTime = Math.max(10, CrossbowItem.getPullTime(cb));
                float pull = MobFirstPersonHandMath.computeCrossbowPullProgress(drawTicks, partial, pullTime);
                return MobFirstPersonHandMath.computeCrossbowDrawFovOffset(pull);
            }
        }
        if (mob instanceof DrownedEntity drowned && !findHandStack(drowned, s -> s.isOf(Items.TRIDENT)).isEmpty()) {
            float pull = MobFirstPersonHandMath.computeTridentPullProgress(drawTicks, partial);
            return MobFirstPersonHandMath.computeTridentDrawFovOffset(pull);
        }
        return 0.0f;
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
        updateMotionBlends(mob);
        FirstPersonHandMode mode = resolveMode(mob, tickDelta);
        if (mode == FirstPersonHandMode.NONE) {
            return;
        }

        int light = client.getEntityRenderDispatcher().getLight(mob, tickDelta);
        if (light <= 0) {
            light = fallbackLight;
        }
        float swing = mob.getHandSwingProgress(tickDelta);

        if (mode == FirstPersonHandMode.PLAYER_HELD_ITEMS
                || mode == FirstPersonHandMode.SKELETON_BOW
                || mode == FirstPersonHandMode.PIGLIN_CROSSBOW) {
            renderPlayerHeldItems(client, mob, matrices, consumers, light, tickDelta, swing);
            return;
        }

        EntityRenderer<? super MobEntity> renderer = client.getEntityRenderDispatcher().getRenderer(mob);
        if (!(renderer instanceof LivingEntityRenderer<?, ?> livingRenderer)) {
            return;
        }

        Identifier baseTexture = renderer.getTexture(mob);
        Identifier overlayTexture = mob instanceof DrownedEntity
                ? DROWNED_OUTER_TEXTURE
                : (mob instanceof StrayEntity ? STRAY_OUTER_TEXTURE : null);
        float walkSpeed = mob.limbAnimator.getSpeed(tickDelta);
        float walkPos = mob.limbAnimator.getPos(tickDelta);
        float breathY = MobFirstPersonHandMath.computeBreathingSwayY(System.currentTimeMillis());

        if (livingRenderer.getModel() instanceof BipedEntityModel<?> biped) {
            switch (mode) {
                case ZOMBIE_REACH, DROWNED_REACH -> renderBareUndeadHands(
                        biped, baseTexture, overlayTexture, matrices, consumers, light, swing, walkSpeed, walkPos, breathY
                );
                case ENDERMAN_REACH -> renderEndermanHands(
                        client, (EndermanEntity) mob, biped, baseTexture, matrices, consumers, light, swing, walkSpeed, walkPos, breathY
                );
                case NETHER_MELEE -> renderBareSingleArm(
                        biped, baseTexture, overlayTexture, matrices, consumers, light, swing, walkSpeed, walkPos, breathY
                );
                default -> {
                }
            }
            return;
        }

        if (livingRenderer.getModel() instanceof SinglePartEntityModel<?> singleModel) {
            ModelPart root = singleModel.getPart();
            switch (mode) {
                case IRON_GOLEM_ATTACK -> renderIronGolemAttackArms(
                        (IronGolemEntity) mob, root, baseTexture, matrices, consumers, light, tickDelta
                );
                case WARDEN_ATTACK -> renderWardenAttackArms(
                        mob, root, baseTexture, matrices, consumers, light, tickDelta, swing
                );
                case EVOKER_CAST -> renderEvokerCastArms(
                        mob, root, baseTexture, matrices, consumers, light, tickDelta
                );
                case ILLAGER_MELEE -> renderIllagerMeleeArm(
                        mob, root, baseTexture, matrices, consumers, light, swing
                );
                case SNOW_GOLEM_THROW -> renderSnowGolemThrowArm(
                        root, baseTexture, matrices, consumers, light, swing
                );
                default -> {
                }
            }
        }
    }

    private static void updateMotionBlends(MobEntity mob) {
        long now = System.currentTimeMillis();
        if (mob.getId() != lastRenderedEntityId) {
            lastRenderedEntityId = mob.getId();
            evokerCastBlend = 0.0f;
            lastRenderFrameMs = now;
        }
        float dtSec = lastRenderFrameMs == 0L ? 0.016f : MathHelper.clamp((now - lastRenderFrameMs) / 1000.0f, 0.0f, 0.1f);
        lastRenderFrameMs = now;

        if (mob instanceof EvokerEntity evoker) {
            float targetBlend = evoker.isSpellcasting() ? 1.0f : 0.0f;
            float rate = MathHelper.clamp(dtSec * 8.5f, 0.0f, 1.0f);
            evokerCastBlend = MathHelper.lerp(rate, evokerCastBlend, targetBlend);
            if (targetBlend == 0.0f && evokerCastBlend < 0.002f) {
                evokerCastBlend = 0.0f;
            }
        } else {
            evokerCastBlend = 0.0f;
        }
    }

    private static void renderPlayerHeldItems(
            MinecraftClient client,
            MobEntity mob,
            MatrixStack matrices,
            VertexConsumerProvider consumers,
            int light,
            float tickDelta,
            float swing
    ) {
        ItemStack mainStack = mob.getMainHandStack();
        ItemStack offStack = mob.getOffHandStack();
        Hand preferredSwingHand = mob.preferredHand != null ? mob.preferredHand : Hand.MAIN_HAND;

        int drawTicks = resolveDrawTicks(mob);
        Hand activeAimHand = resolveActiveAimHand(mob, mainStack, offStack, drawTicks);
        boolean activelyUsing = activeAimHand != null && drawTicks > 0;
        boolean chargedCrossbowMain = mainStack.getItem() instanceof CrossbowItem && CrossbowItem.isCharged(mainStack);

        boolean renderMain = !mainStack.isEmpty() && (!activelyUsing || activeAimHand == Hand.MAIN_HAND);
        boolean renderOff = !offStack.isEmpty()
                && !chargedCrossbowMain
                && (!activelyUsing || activeAimHand == Hand.OFF_HAND);

        if (renderMain) {
            float handSwing = preferredSwingHand == Hand.MAIN_HAND ? swing : 0.0f;
            renderPlayerSingleHandItem(client, mob, mainStack, Arm.RIGHT, ModelTransformationMode.FIRST_PERSON_RIGHT_HAND,
                    false, matrices, consumers, light, tickDelta, handSwing, activelyUsing && activeAimHand == Hand.MAIN_HAND, drawTicks);
        }
        if (renderOff) {
            float handSwing = preferredSwingHand == Hand.OFF_HAND ? swing : 0.0f;
            renderPlayerSingleHandItem(client, mob, offStack, Arm.LEFT, ModelTransformationMode.FIRST_PERSON_LEFT_HAND,
                    true, matrices, consumers, light, tickDelta, handSwing, activelyUsing && activeAimHand == Hand.OFF_HAND, drawTicks);
        }
    }

    private static void renderPlayerSingleHandItem(
            MinecraftClient client,
            MobEntity mob,
            ItemStack stack,
            Arm arm,
            ModelTransformationMode mode,
            boolean leftHanded,
            MatrixStack matrices,
            VertexConsumerProvider consumers,
            int light,
            float tickDelta,
            float handSwing,
            boolean isAiming,
            int drawTicks
    ) {
        int side = arm == Arm.RIGHT ? 1 : -1;
        float partial = mob.isUsingItem() ? tickDelta : 0.0f;

        matrices.push();
        if (isAiming && stack.getItem() instanceof BowItem) {
            applyEquipOffset(matrices, arm);
            matrices.translate(side * -0.2785682f, 0.18344387f, 0.15731531f);
            matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-13.935f));
            matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(side * 35.3f));
            matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(side * -9.785f));
            float rawTicks = Math.max(0.0f, drawTicks + partial - 1.0f);
            float pull = MobFirstPersonHandMath.computeBowPullProgress(drawTicks, partial);
            applyPullWobbleAndScale(matrices, side, rawTicks, pull, 0.04f);
        } else if (isAiming && stack.getItem() instanceof CrossbowItem && !CrossbowItem.isCharged(stack)) {
            applyEquipOffset(matrices, arm);
            matrices.translate(side * -0.4785682f, -0.094387f, 0.05731531f);
            matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-11.935f));
            matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(side * 65.3f));
            matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(side * -9.785f));
            int pullTime = Math.max(10, CrossbowItem.getPullTime(stack));
            float rawTicks = Math.max(0.0f, drawTicks + partial - 1.0f);
            float pull = MobFirstPersonHandMath.computeCrossbowPullProgress(drawTicks, partial, pullTime);
            applyPullWobbleAndScale(matrices, side, rawTicks, pull, 0.04f);
        } else if (isAiming && stack.isOf(Items.TRIDENT)) {
            applyEquipOffset(matrices, arm);
            matrices.translate(side * -0.5f, 0.7f, 0.1f);
            matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-55.0f));
            matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(side * 35.3f));
            matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(side * -9.785f));
            float rawTicks = Math.max(0.0f, drawTicks + partial - 1.0f);
            float pull = MobFirstPersonHandMath.computeTridentPullProgress(drawTicks, partial);
            applyPullWobbleAndScale(matrices, side, rawTicks, pull, 0.2f);
        } else {
            applySwingTranslate(matrices, arm, handSwing);
            applyEquipOffset(matrices, arm);
            applySwingOffset(matrices, arm, handSwing);
        }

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

    private static void applyPullWobbleAndScale(
            MatrixStack matrices,
            int side,
            float rawTicks,
            float pull,
            float zOffsetFactor
    ) {
        if (pull > 0.1f) {
            float wobble = MathHelper.sin((rawTicks - 0.1f) * 1.3f) * (pull - 0.1f);
            matrices.translate(0.0f, wobble * 0.004f, 0.0f);
        }
        matrices.translate(0.0f, 0.0f, pull * zOffsetFactor);
        matrices.scale(1.0f, 1.0f, 1.0f + pull * 0.2f);
        matrices.multiply(RotationAxis.NEGATIVE_Y.rotationDegrees(side * 45.0f));
    }

    private static Hand resolveActiveAimHand(MobEntity mob, ItemStack mainStack, ItemStack offStack, int drawTicks) {
        if (drawTicks <= 0) {
            return null;
        }
        if (mob.isUsingItem()) {
            Hand active = mob.getActiveHand();
            ItemStack activeStack = mob.getStackInHand(active);
            if (isAimUseItem(activeStack)) {
                return active;
            }
        }
        if (isAimUseItem(mainStack)) {
            return Hand.MAIN_HAND;
        }
        if (isAimUseItem(offStack)) {
            return Hand.OFF_HAND;
        }
        return null;
    }

    private static boolean isAimUseItem(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        if (stack.getItem() instanceof CrossbowItem) {
            return !CrossbowItem.isCharged(stack);
        }
        return stack.getItem() instanceof BowItem || stack.isOf(Items.TRIDENT);
    }

    private static ItemStack findHandStack(LivingEntity entity, java.util.function.Predicate<ItemStack> matcher) {
        ItemStack mainStack = entity.getMainHandStack();
        if (matcher.test(mainStack)) {
            return mainStack;
        }
        ItemStack offStack = entity.getOffHandStack();
        return matcher.test(offStack) ? offStack : ItemStack.EMPTY;
    }

    private static int resolveDrawTicks(LivingEntity entity) {
        int synced = ClientProjectionState.getAbilityStateTicks();
        int vanillaUse = entity.isUsingItem() ? entity.getItemUseTime() : 0;
        return Math.max(synced, vanillaUse);
    }

    private static void renderBareUndeadHands(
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
        float walkBob = MathHelper.sin(walkPos * 0.6f) * walkSpeed * 0.045f;
        float swingSin = MathHelper.sin(MathHelper.sqrt(swing) * (float) Math.PI);

        renderReachArm(model.leftArm, baseTex, overlayTex, matrices, consumers, light,
                -0.52f, -0.45f + breathY - walkBob, -0.34f,
                -78.0f, -12.0f, -6.0f, 1.0f, 1.0f);

        renderReachArm(model.rightArm, baseTex, overlayTex, matrices, consumers, light,
                0.52f - swingSin * 0.10f, -0.44f + breathY + walkBob + swingSin * 0.06f, -0.34f - swingSin * 0.24f,
                -78.0f - swingSin * 26.0f, 12.0f + swingSin * 16.0f, 6.0f, 1.0f, 1.0f);
    }

    private static void renderBareSingleArm(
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
        float walkBob = MathHelper.sin(walkPos * 0.6f) * walkSpeed * 0.04f;
        float swingSin = MathHelper.sin(MathHelper.sqrt(swing) * (float) Math.PI);
        renderReachArm(model.rightArm, baseTex, overlayTex, matrices, consumers, light,
                0.52f - swingSin * 0.12f, -0.45f + breathY + walkBob, -0.34f - swingSin * 0.24f,
                -78.0f - swingSin * 26.0f, 12.0f + swingSin * 16.0f, 6.0f, 1.0f, 1.0f);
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

    private static void renderIronGolemAttackArms(
            IronGolemEntity golem,
            ModelPart root,
            Identifier baseTex,
            MatrixStack matrices,
            VertexConsumerProvider consumers,
            int light,
            float tickDelta
    ) {
        float slamProg = MobFirstPersonHandMath.computeIronGolemSlamProgress(golem.getAttackTicksLeft(), tickDelta);
        float lift = MobFirstPersonHandMath.computeIronGolemSlamLift(slamProg);
        if (lift <= 0.001f) {
            return;
        }
        ModelPart rightArm = findChildPath(root, "right_arm");
        ModelPart leftArm = findChildPath(root, "left_arm");

        // Sweeps both heavy iron forearms upward from screen bottom into a two-handed uppercut slam.
        float ty = MathHelper.lerp(lift, -1.10f, -0.42f);
        float tz = -0.22f - lift * 0.28f;
        float pitchDeg = MathHelper.lerp(slamProg, -95.0f, -52.0f);
        float inward = lift * 0.08f;

        renderEntityArmPart(leftArm, baseTex, null, matrices, consumers, light,
                -0.60f + inward, ty, tz, pitchDeg, -14.0f, -8.0f,
                0.72f, 0.42f, 0.6875f, 0.0f, 0.0f, 0.0f);
        renderEntityArmPart(rightArm, baseTex, null, matrices, consumers, light,
                0.60f - inward, ty, tz, pitchDeg, 14.0f, 8.0f,
                0.72f, 0.42f, -0.6875f, 0.0f, 0.0f, 0.0f);
    }

    private static void renderWardenAttackArms(
            MobEntity mob,
            ModelPart root,
            Identifier baseTex,
            MatrixStack matrices,
            VertexConsumerProvider consumers,
            int light,
            float tickDelta,
            float swing
    ) {
        ModelPart rightArm = findChildPath(root, "bone", "body", "right_arm");
        ModelPart leftArm = findChildPath(root, "bone", "body", "left_arm");

        int sonicTicks = ClientProjectionState.getAbilityStateTicks();
        if (sonicTicks > 0) {
            float charge = MobFirstPersonHandMath.computeWardenSonicChargeProgress(sonicTicks, tickDelta);
            float raise = MobFirstPersonHandMath.computeWardenSonicRaiseFactor(charge);
            float jitter = (0.012f + charge * 0.024f) * MathHelper.sin(charge * 48.0f);
            float ty = MathHelper.lerp(raise, -1.08f, -0.40f) + jitter * 0.6f;
            float tz = -0.30f - raise * 0.14f;
            float pitchDeg = -64.0f - charge * 14.0f;

            renderEntityArmPart(leftArm, baseTex, null, matrices, consumers, light,
                    -0.56f + charge * 0.06f - jitter, ty, tz, pitchDeg, -20.0f, -14.0f,
                    0.56f, 0.46f, 0.0f, 0.0f, 0.0f, 0.0f);
            renderEntityArmPart(rightArm, baseTex, null, matrices, consumers, light,
                    0.56f - charge * 0.06f + jitter, ty, tz, pitchDeg, 20.0f, 14.0f,
                    0.56f, 0.46f, 0.0f, 0.0f, 0.0f, 0.0f);
            return;
        }

        if (swing <= 0.0f) {
            return;
        }
        float swingSin = MathHelper.sin(MathHelper.sqrt(swing) * (float) Math.PI);
        float rightY = MathHelper.lerp(swingSin, -1.04f, -0.40f);
        float rightZ = -0.24f - swingSin * 0.34f;
        renderEntityArmPart(rightArm, baseTex, null, matrices, consumers, light,
                0.56f - swingSin * 0.18f, rightY, rightZ,
                -72.0f - swingSin * 30.0f, 16.0f + swingSin * 18.0f, 10.0f,
                0.56f, 0.46f, 0.0f, 0.0f, 0.0f, 0.0f);

        float leftLift = swingSin * 0.65f;
        renderEntityArmPart(leftArm, baseTex, null, matrices, consumers, light,
                -0.62f, MathHelper.lerp(leftLift, -1.08f, -0.62f), -0.30f - leftLift * 0.12f,
                -68.0f, -14.0f, -10.0f,
                0.56f, 0.46f, 0.0f, 0.0f, 0.0f, 0.0f);
    }

    private static void renderEvokerCastArms(
            MobEntity mob,
            ModelPart root,
            Identifier baseTex,
            MatrixStack matrices,
            VertexConsumerProvider consumers,
            int light,
            float tickDelta
    ) {
        if (evokerCastBlend <= 0.002f) {
            return;
        }
        ModelPart rightArm = findChildPath(root, "right_arm");
        ModelPart leftArm = findChildPath(root, "left_arm");

        float chantWave = MathHelper.cos((mob.age + tickDelta) * 0.666f) * 10.0f * evokerCastBlend;
        float ty = MathHelper.lerp(evokerCastBlend, -1.04f, -0.42f);
        float tz = -0.30f - evokerCastBlend * 0.06f;

        renderEntityArmPart(leftArm, baseTex, null, matrices, consumers, light,
                -0.54f, ty, tz, -68.0f + chantWave, -16.0f, -14.0f,
                1.0f, 1.0f, 0.0f, 0.0f, 0.0f, 0.0f);
        renderEntityArmPart(rightArm, baseTex, null, matrices, consumers, light,
                0.54f, ty, tz, -68.0f - chantWave, 16.0f, 14.0f,
                1.0f, 1.0f, 0.0f, 0.0f, 0.0f, 0.0f);
    }

    private static void renderIllagerMeleeArm(
            MobEntity mob,
            ModelPart root,
            Identifier baseTex,
            MatrixStack matrices,
            VertexConsumerProvider consumers,
            int light,
            float swing
    ) {
        if (swing <= 0.0f) {
            return;
        }
        boolean isVex = mob instanceof VexEntity;
        ModelPart rightArm = isVex
                ? findChildPath(root, "body", "right_arm")
                : findChildPath(root, "right_arm");

        float swingSin = MathHelper.sin(MathHelper.sqrt(swing) * (float) Math.PI);
        float thick = isVex ? 1.85f : 1.0f;
        float len = isVex ? 2.4f : 1.0f;
        renderEntityArmPart(rightArm, baseTex, null, matrices, consumers, light,
                0.54f - swingSin * 0.16f, MathHelper.lerp(swingSin, -0.96f, -0.42f), -0.24f - swingSin * 0.28f,
                -72.0f - swingSin * 30.0f, 12.0f + swingSin * 20.0f, 8.0f,
                thick, len, 0.0f, 0.0f, 0.0f, 0.0f);
    }

    private static void renderSnowGolemThrowArm(
            ModelPart root,
            Identifier baseTex,
            MatrixStack matrices,
            VertexConsumerProvider consumers,
            int light,
            float swing
    ) {
        if (swing <= 0.0f) {
            return;
        }
        ModelPart rightArm = findChildPath(root, "right_arm");
        float swingSin = MathHelper.sin(MathHelper.sqrt(swing) * (float) Math.PI);
        // Snow Golem stick arm cuboid extends along +X; +90° Z-alignment maps it along +Y cleanly.
        renderEntityArmPart(rightArm, baseTex, null, matrices, consumers, light,
                0.52f - swingSin * 0.18f, MathHelper.lerp(swingSin, -0.92f, -0.44f), -0.26f - swingSin * 0.26f,
                -68.0f - swingSin * 34.0f, 14.0f + swingSin * 18.0f, 4.0f,
                1.25f, 0.95f, 0.0f, 0.0f, 0.0f, 90.0f);
    }

    private static ModelPart findChildPath(ModelPart root, String... path) {
        ModelPart current = root;
        for (String name : path) {
            if (current == null || !current.hasChild(name)) {
                return null;
            }
            current = current.getChild(name);
        }
        return current;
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
        renderEntityArmPart(
                arm, baseTex, overlayTex, matrices, consumers, light,
                tx, ty, tz, pitchDeg, yawDeg, rollDeg,
                thicknessScale, lengthScale,
                0.0f, 0.0f, 0.0f, 0.0f
        );
    }

    private static void renderEntityArmPart(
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
            float lengthScale,
            float localCenterBlocksX,
            float localCenterBlocksY,
            float localCenterBlocksZ,
            float alignZDeg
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
        float oldXScale = arm.xScale;
        float oldYScale = arm.yScale;
        float oldZScale = arm.zScale;
        boolean oldVisible = arm.visible;
        boolean oldHidden = arm.hidden;

        try {
            arm.pivotX = 0.0f;
            arm.pivotY = 0.0f;
            arm.pivotZ = 0.0f;
            arm.pitch = 0.0f;
            arm.yaw = 0.0f;
            arm.roll = 0.0f;
            arm.xScale = 1.0f;
            arm.yScale = 1.0f;
            arm.zScale = 1.0f;
            arm.visible = true;
            arm.hidden = false;

            matrices.push();
            matrices.translate(tx, ty, tz);
            matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(yawDeg));
            matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(pitchDeg));
            matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(rollDeg));
            matrices.scale(thicknessScale, lengthScale, thicknessScale);
            if (alignZDeg != 0.0f) {
                matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(alignZDeg));
            }
            if (localCenterBlocksX != 0.0f || localCenterBlocksY != 0.0f || localCenterBlocksZ != 0.0f) {
                matrices.translate(-localCenterBlocksX, -localCenterBlocksY, -localCenterBlocksZ);
            }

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
            arm.xScale = oldXScale;
            arm.yScale = oldYScale;
            arm.zScale = oldZScale;
            arm.visible = oldVisible;
            arm.hidden = oldHidden;
        }
    }
}
