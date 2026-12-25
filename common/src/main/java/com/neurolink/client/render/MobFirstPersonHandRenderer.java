package com.neurolink.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.neurolink.client.ClientProjectionState;
import com.neurolink.logic.MobFirstPersonHandMath;
import com.neurolink.logic.MobFirstPersonHandMath.FirstPersonHandMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.SnowGolem;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.monster.CrossbowAttackMob;
import net.minecraft.world.entity.monster.Drowned;
import net.minecraft.world.entity.monster.EnderMan;
import net.minecraft.world.entity.monster.Evoker;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.entity.monster.Skeleton;
import net.minecraft.world.entity.monster.Stray;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.entity.monster.Vindicator;
import net.minecraft.world.entity.monster.WitherSkeleton;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.monster.ZombifiedPiglin;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.entity.monster.piglin.PiglinBrute;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Renders first-person possessed mob arms when empty-handed, attack/cast-only arms for heavy golems,
 * Wardens, Evokers, unarmed Illagers/Vexes, and Snow Golems, and player-equivalent arm-free weapon views
 * whenever the possessed mob holds any weapon or item.
 */
public final class MobFirstPersonHandRenderer {
    private static final ResourceLocation DROWNED_OUTER_TEXTURE = new ResourceLocation("textures/entity/zombie/drowned_outer_layer.png");
    private static final ResourceLocation STRAY_OUTER_TEXTURE = new ResourceLocation("textures/entity/skeleton/stray_overlay.png");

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

    public static FirstPersonHandMode resolveMode(Mob mob) {
        return resolveMode(mob, 1.0f);
    }

    public static FirstPersonHandMode resolveMode(Mob mob, float tickDelta) {
        if (mob == null) {
            return FirstPersonHandMode.NONE;
        }
        boolean isDrowned = mob instanceof Drowned;
        boolean isZombieVariant = mob instanceof Zombie && !(mob instanceof ZombifiedPiglin);
        boolean isEnderman = mob instanceof EnderMan;
        boolean isSkeletonVariant = mob instanceof Skeleton || mob instanceof Stray;
        boolean isPiglinCrossbow = mob instanceof Piglin piglin
                && (piglin.getMainHandItem().getItem() instanceof CrossbowItem
                || piglin.getOffhandItem().getItem() instanceof CrossbowItem);
        boolean isNetherMelee = mob instanceof ZombifiedPiglin
                || mob instanceof WitherSkeleton
                || mob instanceof PiglinBrute
                || (mob instanceof Piglin && !isPiglinCrossbow);

        boolean isIronGolem = mob instanceof IronGolem;
        boolean isWarden = mob instanceof Warden;
        boolean isEvoker = mob instanceof Evoker;
        boolean isIllagerMelee = mob instanceof Vindicator || mob instanceof Pillager || mob instanceof Vex;
        boolean isSnowGolem = mob instanceof SnowGolem;

        boolean supportsAnyFirstPerson = isDrowned || isZombieVariant || isEnderman
                || isSkeletonVariant || isPiglinCrossbow || isNetherMelee
                || isIronGolem || isWarden || isEvoker || isIllagerMelee || isSnowGolem;
        if (!supportsAnyFirstPerson) {
            return FirstPersonHandMode.NONE;
        }

        boolean hasHeldItem = !mob.getMainHandItem().isEmpty() || !mob.getOffhandItem().isEmpty();
        float swing = mob.getAttackAnim(tickDelta);
        boolean hasAttackOrCastMotion = (isIronGolem && ((IronGolem) mob).getAttackAnimationTick() > 0)
                || (isWarden && (swing > 0.0f || ClientProjectionState.getAbilityStateTicks() > 0))
                || (isEvoker && (((Evoker) mob).isCastingSpell() || evokerCastBlend > 0.002f))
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
    public static float getBowDrawFovOffset(Minecraft client, float tickDelta) {
        float targetOffset = 0.0f;
        if (ClientProjectionState.isProjecting() && client != null && client.level != null) {
            Entity possessed = client.level.getEntity(ClientProjectionState.getPossessedEntityId());
            if (possessed instanceof Mob mob) {
                targetOffset = computeAimDrawFovTarget(mob, tickDelta);
            }
        }
        smoothedBowFovOffset = Mth.lerp(0.28f, smoothedBowFovOffset, targetOffset);
        if (Math.abs(smoothedBowFovOffset) < 1.0E-3f && targetOffset == 0.0f) {
            smoothedBowFovOffset = 0.0f;
        }
        return smoothedBowFovOffset;
    }

    private static float computeAimDrawFovTarget(Mob mob, float tickDelta) {
        int drawTicks = resolveDrawTicks(mob);
        if (drawTicks <= 0) {
            return 0.0f;
        }
        float partial = mob.isUsingItem() ? tickDelta : 0.0f;
        if (mob instanceof AbstractSkeleton skeleton
                && (skeleton instanceof Skeleton || skeleton instanceof Stray)) {
            float pull = MobFirstPersonHandMath.computeBowPullProgress(drawTicks, partial);
            return MobFirstPersonHandMath.computeBowDrawFovOffset(pull);
        }
        if (mob instanceof CrossbowAttackMob) {
            ItemStack cb = findHandStack(mob, stack -> stack.getItem() instanceof CrossbowItem);
            if (!cb.isEmpty()) {
                int pullTime = Math.max(10, CrossbowItem.getChargeDuration(cb));
                float pull = MobFirstPersonHandMath.computeCrossbowPullProgress(drawTicks, partial, pullTime);
                return MobFirstPersonHandMath.computeCrossbowDrawFovOffset(pull);
            }
        }
        if (mob instanceof Drowned drowned && !findHandStack(drowned, s -> s.is(Items.TRIDENT)).isEmpty()) {
            float pull = MobFirstPersonHandMath.computeTridentPullProgress(drawTicks, partial);
            return MobFirstPersonHandMath.computeTridentDrawFovOffset(pull);
        }
        return 0.0f;
    }

    public static void render(
            Minecraft client,
            PoseStack matrices,
            MultiBufferSource.BufferSource consumers,
            float tickDelta,
            int fallbackLight
    ) {
        if (client == null || client.level == null || !ClientProjectionState.isProjecting()) {
            return;
        }
        Entity target = client.level.getEntity(ClientProjectionState.getPossessedEntityId());
        if (!(target instanceof Mob mob)) {
            return;
        }
        updateMotionBlends(mob);
        FirstPersonHandMode mode = resolveMode(mob, tickDelta);
        if (mode == FirstPersonHandMode.NONE) {
            return;
        }

        int light = client.getEntityRenderDispatcher().getPackedLightCoords(mob, tickDelta);
        if (light <= 0) {
            light = fallbackLight;
        }
        float swing = mob.getAttackAnim(tickDelta);

        if (mode == FirstPersonHandMode.PLAYER_HELD_ITEMS
                || mode == FirstPersonHandMode.SKELETON_BOW
                || mode == FirstPersonHandMode.PIGLIN_CROSSBOW) {
            renderPlayerHeldItems(client, mob, matrices, consumers, light, tickDelta, swing);
            return;
        }

        EntityRenderer<? super Mob> renderer = client.getEntityRenderDispatcher().getRenderer(mob);
        if (!(renderer instanceof LivingEntityRenderer<?, ?> livingRenderer)) {
            return;
        }

        ResourceLocation baseTexture = renderer.getTextureLocation(mob);
        ResourceLocation overlayTexture = mob instanceof Drowned
                ? DROWNED_OUTER_TEXTURE
                : (mob instanceof Stray ? STRAY_OUTER_TEXTURE : null);
        float walkSpeed = mob.walkAnimation.speed(tickDelta);
        float walkPos = mob.walkAnimation.position(tickDelta);
        float breathY = MobFirstPersonHandMath.computeBreathingSwayY(System.currentTimeMillis());

        if (livingRenderer.getModel() instanceof HumanoidModel<?> biped) {
            switch (mode) {
                case ZOMBIE_REACH, DROWNED_REACH -> renderBareUndeadHands(
                        biped, baseTexture, overlayTexture, matrices, consumers, light, swing, walkSpeed, walkPos, breathY
                );
                case ENDERMAN_REACH -> renderEndermanHands(
                        client, (EnderMan) mob, biped, baseTexture, matrices, consumers, light, swing, walkSpeed, walkPos, breathY
                );
                case NETHER_MELEE -> renderBareSingleArm(
                        biped, baseTexture, overlayTexture, matrices, consumers, light, swing, walkSpeed, walkPos, breathY
                );
                default -> {
                }
            }
            return;
        }

        if (livingRenderer.getModel() instanceof HierarchicalModel<?> singleModel) {
            ModelPart root = singleModel.root();
            switch (mode) {
                case IRON_GOLEM_ATTACK -> renderIronGolemAttackArms(
                        (IronGolem) mob, root, baseTexture, matrices, consumers, light, tickDelta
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

    private static void updateMotionBlends(Mob mob) {
        long now = System.currentTimeMillis();
        if (mob.getId() != lastRenderedEntityId) {
            lastRenderedEntityId = mob.getId();
            evokerCastBlend = 0.0f;
            lastRenderFrameMs = now;
        }
        float dtSec = lastRenderFrameMs == 0L ? 0.016f : Mth.clamp((now - lastRenderFrameMs) / 1000.0f, 0.0f, 0.1f);
        lastRenderFrameMs = now;

        if (mob instanceof Evoker evoker) {
            float targetBlend = evoker.isCastingSpell() ? 1.0f : 0.0f;
            float rate = Mth.clamp(dtSec * 8.5f, 0.0f, 1.0f);
            evokerCastBlend = Mth.lerp(rate, evokerCastBlend, targetBlend);
            if (targetBlend == 0.0f && evokerCastBlend < 0.002f) {
                evokerCastBlend = 0.0f;
            }
        } else {
            evokerCastBlend = 0.0f;
        }
    }

    private static void renderPlayerHeldItems(
            Minecraft client,
            Mob mob,
            PoseStack matrices,
            MultiBufferSource consumers,
            int light,
            float tickDelta,
            float swing
    ) {
        ItemStack mainStack = mob.getMainHandItem();
        ItemStack offStack = mob.getOffhandItem();
        InteractionHand preferredSwingHand = mob.swingingArm != null ? mob.swingingArm : InteractionHand.MAIN_HAND;

        int drawTicks = resolveDrawTicks(mob);
        InteractionHand activeAimHand = resolveActiveAimHand(mob, mainStack, offStack, drawTicks);
        boolean activelyUsing = activeAimHand != null && drawTicks > 0;
        boolean chargedCrossbowMain = mainStack.getItem() instanceof CrossbowItem && CrossbowItem.isCharged(mainStack);

        boolean renderMain = !mainStack.isEmpty() && (!activelyUsing || activeAimHand == InteractionHand.MAIN_HAND);
        boolean renderOff = !offStack.isEmpty()
                && !chargedCrossbowMain
                && (!activelyUsing || activeAimHand == InteractionHand.OFF_HAND);

        if (renderMain) {
            float handSwing = preferredSwingHand == InteractionHand.MAIN_HAND ? swing : 0.0f;
            renderPlayerSingleHandItem(client, mob, mainStack, HumanoidArm.RIGHT, ItemDisplayContext.FIRST_PERSON_RIGHT_HAND,
                    false, matrices, consumers, light, tickDelta, handSwing, activelyUsing && activeAimHand == InteractionHand.MAIN_HAND, drawTicks);
        }
        if (renderOff) {
            float handSwing = preferredSwingHand == InteractionHand.OFF_HAND ? swing : 0.0f;
            renderPlayerSingleHandItem(client, mob, offStack, HumanoidArm.LEFT, ItemDisplayContext.FIRST_PERSON_LEFT_HAND,
                    true, matrices, consumers, light, tickDelta, handSwing, activelyUsing && activeAimHand == InteractionHand.OFF_HAND, drawTicks);
        }
    }

    private static void renderPlayerSingleHandItem(
            Minecraft client,
            Mob mob,
            ItemStack stack,
            HumanoidArm arm,
            ItemDisplayContext mode,
            boolean leftHanded,
            PoseStack matrices,
            MultiBufferSource consumers,
            int light,
            float tickDelta,
            float handSwing,
            boolean isAiming,
            int drawTicks
    ) {
        int side = arm == HumanoidArm.RIGHT ? 1 : -1;
        float partial = mob.isUsingItem() ? tickDelta : 0.0f;

        matrices.pushPose();
        if (isAiming && stack.getItem() instanceof BowItem) {
            applyEquipOffset(matrices, arm);
            matrices.translate(side * -0.2785682f, 0.18344387f, 0.15731531f);
            matrices.mulPose(Axis.XP.rotationDegrees(-13.935f));
            matrices.mulPose(Axis.YP.rotationDegrees(side * 35.3f));
            matrices.mulPose(Axis.ZP.rotationDegrees(side * -9.785f));
            float rawTicks = Math.max(0.0f, drawTicks + partial - 1.0f);
            float pull = MobFirstPersonHandMath.computeBowPullProgress(drawTicks, partial);
            applyPullWobbleAndScale(matrices, side, rawTicks, pull, 0.04f);
        } else if (isAiming && stack.getItem() instanceof CrossbowItem && !CrossbowItem.isCharged(stack)) {
            applyEquipOffset(matrices, arm);
            matrices.translate(side * -0.4785682f, -0.094387f, 0.05731531f);
            matrices.mulPose(Axis.XP.rotationDegrees(-11.935f));
            matrices.mulPose(Axis.YP.rotationDegrees(side * 65.3f));
            matrices.mulPose(Axis.ZP.rotationDegrees(side * -9.785f));
            int pullTime = Math.max(10, CrossbowItem.getChargeDuration(stack));
            float rawTicks = Math.max(0.0f, drawTicks + partial - 1.0f);
            float pull = MobFirstPersonHandMath.computeCrossbowPullProgress(drawTicks, partial, pullTime);
            applyPullWobbleAndScale(matrices, side, rawTicks, pull, 0.04f);
        } else if (isAiming && stack.is(Items.TRIDENT)) {
            applyEquipOffset(matrices, arm);
            matrices.translate(side * -0.5f, 0.7f, 0.1f);
            matrices.mulPose(Axis.XP.rotationDegrees(-55.0f));
            matrices.mulPose(Axis.YP.rotationDegrees(side * 35.3f));
            matrices.mulPose(Axis.ZP.rotationDegrees(side * -9.785f));
            float rawTicks = Math.max(0.0f, drawTicks + partial - 1.0f);
            float pull = MobFirstPersonHandMath.computeTridentPullProgress(drawTicks, partial);
            applyPullWobbleAndScale(matrices, side, rawTicks, pull, 0.2f);
        } else {
            applySwingTranslate(matrices, arm, handSwing);
            applyEquipOffset(matrices, arm);
            applySwingOffset(matrices, arm, handSwing);
        }

        client.getItemRenderer().renderStatic(
                mob,
                stack,
                mode,
                leftHanded,
                matrices,
                consumers,
                mob.level(),
                light,
                OverlayTexture.NO_OVERLAY,
                mob.getId() + mode.ordinal()
        );
        matrices.popPose();
    }

    private static void applyPullWobbleAndScale(
            PoseStack matrices,
            int side,
            float rawTicks,
            float pull,
            float zOffsetFactor
    ) {
        if (pull > 0.1f) {
            float wobble = Mth.sin((rawTicks - 0.1f) * 1.3f) * (pull - 0.1f);
            matrices.translate(0.0f, wobble * 0.004f, 0.0f);
        }
        matrices.translate(0.0f, 0.0f, pull * zOffsetFactor);
        matrices.scale(1.0f, 1.0f, 1.0f + pull * 0.2f);
        matrices.mulPose(Axis.YN.rotationDegrees(side * 45.0f));
    }

    private static InteractionHand resolveActiveAimHand(Mob mob, ItemStack mainStack, ItemStack offStack, int drawTicks) {
        if (drawTicks <= 0) {
            return null;
        }
        if (mob.isUsingItem()) {
            InteractionHand active = mob.getUsedItemHand();
            ItemStack activeStack = mob.getItemInHand(active);
            if (isAimUseItem(activeStack)) {
                return active;
            }
        }
        if (isAimUseItem(mainStack)) {
            return InteractionHand.MAIN_HAND;
        }
        if (isAimUseItem(offStack)) {
            return InteractionHand.OFF_HAND;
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
        return stack.getItem() instanceof BowItem || stack.is(Items.TRIDENT);
    }

    private static ItemStack findHandStack(LivingEntity entity, java.util.function.Predicate<ItemStack> matcher) {
        ItemStack mainStack = entity.getMainHandItem();
        if (matcher.test(mainStack)) {
            return mainStack;
        }
        ItemStack offStack = entity.getOffhandItem();
        return matcher.test(offStack) ? offStack : ItemStack.EMPTY;
    }

    private static int resolveDrawTicks(LivingEntity entity) {
        int synced = ClientProjectionState.getAbilityStateTicks();
        int vanillaUse = entity.isUsingItem() ? entity.getTicksUsingItem() : 0;
        return Math.max(synced, vanillaUse);
    }

    private static void renderBareUndeadHands(
            HumanoidModel<?> model,
            ResourceLocation baseTex,
            ResourceLocation overlayTex,
            PoseStack matrices,
            MultiBufferSource consumers,
            int light,
            float swing,
            float walkSpeed,
            float walkPos,
            float breathY
    ) {
        float walkBob = Mth.sin(walkPos * 0.6f) * walkSpeed * 0.045f;
        float swingSin = Mth.sin(Mth.sqrt(swing) * (float) Math.PI);

        renderReachArm(model.leftArm, baseTex, overlayTex, matrices, consumers, light,
                -0.52f, -0.45f + breathY - walkBob, -0.34f,
                -78.0f, -12.0f, -6.0f, 1.0f, 1.0f);

        renderReachArm(model.rightArm, baseTex, overlayTex, matrices, consumers, light,
                0.52f - swingSin * 0.10f, -0.44f + breathY + walkBob + swingSin * 0.06f, -0.34f - swingSin * 0.24f,
                -78.0f - swingSin * 26.0f, 12.0f + swingSin * 16.0f, 6.0f, 1.0f, 1.0f);
    }

    private static void renderBareSingleArm(
            HumanoidModel<?> model,
            ResourceLocation baseTex,
            ResourceLocation overlayTex,
            PoseStack matrices,
            MultiBufferSource consumers,
            int light,
            float swing,
            float walkSpeed,
            float walkPos,
            float breathY
    ) {
        float walkBob = Mth.sin(walkPos * 0.6f) * walkSpeed * 0.04f;
        float swingSin = Mth.sin(Mth.sqrt(swing) * (float) Math.PI);
        renderReachArm(model.rightArm, baseTex, overlayTex, matrices, consumers, light,
                0.52f - swingSin * 0.12f, -0.45f + breathY + walkBob, -0.34f - swingSin * 0.24f,
                -78.0f - swingSin * 26.0f, 12.0f + swingSin * 16.0f, 6.0f, 1.0f, 1.0f);
    }

    private static void renderEndermanHands(
            Minecraft client,
            EnderMan enderman,
            HumanoidModel<?> model,
            ResourceLocation baseTex,
            PoseStack matrices,
            MultiBufferSource consumers,
            int light,
            float swing,
            float walkSpeed,
            float walkPos,
            float breathY
    ) {
        BlockState carried = enderman.getCarriedBlock();
        boolean carrying = carried != null && !carried.isAir();
        float walkBob = Mth.sin(walkPos * 0.55f) * walkSpeed * 0.04f;
        float swingSin = Mth.sin(Mth.sqrt(swing) * (float) Math.PI);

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
            matrices.pushPose();
            matrices.translate(0.0f, -0.48f + breathY, -0.84f);
            matrices.mulPose(Axis.YP.rotationDegrees(22.0f));
            matrices.mulPose(Axis.XP.rotationDegrees(-12.0f));
            matrices.scale(0.36f, 0.36f, 0.36f);
            matrices.translate(-0.5f, -0.5f, -0.5f);
            client.getBlockRenderer().renderSingleBlock(carried, matrices, consumers, light, OverlayTexture.NO_OVERLAY);
            matrices.popPose();
        }
    }

    private static void applyEquipOffset(PoseStack matrices, HumanoidArm arm) {
        int side = arm == HumanoidArm.RIGHT ? 1 : -1;
        matrices.translate(side * 0.56f, -0.52f, -0.72f);
    }

    private static void applySwingTranslate(PoseStack matrices, HumanoidArm arm, float swingProgress) {
        if (swingProgress <= 0.0f) {
            return;
        }
        int side = arm == HumanoidArm.RIGHT ? 1 : -1;
        float swingSqrtSin = Mth.sin(Mth.sqrt(swingProgress) * (float) Math.PI);
        matrices.translate(side * -0.4f * swingSqrtSin,
                0.2f * Mth.sin(Mth.sqrt(swingProgress) * (float) (Math.PI * 2.0)),
                -0.2f * Mth.sin(swingProgress * (float) Math.PI));
    }

    private static void applySwingOffset(PoseStack matrices, HumanoidArm arm, float swingProgress) {
        if (swingProgress <= 0.0f) {
            return;
        }
        int side = arm == HumanoidArm.RIGHT ? 1 : -1;
        float swingSqSin = Mth.sin(swingProgress * swingProgress * (float) Math.PI);
        float swingSqrtSin = Mth.sin(Mth.sqrt(swingProgress) * (float) Math.PI);
        matrices.mulPose(Axis.YP.rotationDegrees(side * (45.0f + swingSqSin * -20.0f)));
        matrices.mulPose(Axis.ZP.rotationDegrees(side * swingSqrtSin * -20.0f));
        matrices.mulPose(Axis.XP.rotationDegrees(swingSqrtSin * -80.0f));
        matrices.mulPose(Axis.YP.rotationDegrees(side * -45.0f));
    }

    private static void renderIronGolemAttackArms(
            IronGolem golem,
            ModelPart root,
            ResourceLocation baseTex,
            PoseStack matrices,
            MultiBufferSource consumers,
            int light,
            float tickDelta
    ) {
        float slamProg = MobFirstPersonHandMath.computeIronGolemSlamProgress(golem.getAttackAnimationTick(), tickDelta);
        float lift = MobFirstPersonHandMath.computeIronGolemSlamLift(slamProg);
        if (lift <= 0.001f) {
            return;
        }
        ModelPart rightArm = findChildPath(root, "right_arm");
        ModelPart leftArm = findChildPath(root, "left_arm");

        // Sweeps both heavy iron forearms upward from screen bottom into a two-handed uppercut slam.
        float ty = Mth.lerp(lift, -1.10f, -0.42f);
        float tz = -0.22f - lift * 0.28f;
        float pitchDeg = Mth.lerp(slamProg, -95.0f, -52.0f);
        float inward = lift * 0.08f;

        renderEntityArmPart(leftArm, baseTex, null, matrices, consumers, light,
                -0.60f + inward, ty, tz, pitchDeg, -14.0f, -8.0f,
                0.72f, 0.42f, 0.6875f, 0.0f, 0.0f, 0.0f);
        renderEntityArmPart(rightArm, baseTex, null, matrices, consumers, light,
                0.60f - inward, ty, tz, pitchDeg, 14.0f, 8.0f,
                0.72f, 0.42f, -0.6875f, 0.0f, 0.0f, 0.0f);
    }

    private static void renderWardenAttackArms(
            Mob mob,
            ModelPart root,
            ResourceLocation baseTex,
            PoseStack matrices,
            MultiBufferSource consumers,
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
            float jitter = (0.012f + charge * 0.024f) * Mth.sin(charge * 48.0f);
            float ty = Mth.lerp(raise, -1.08f, -0.40f) + jitter * 0.6f;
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
        float swingSin = Mth.sin(Mth.sqrt(swing) * (float) Math.PI);
        float rightY = Mth.lerp(swingSin, -1.04f, -0.40f);
        float rightZ = -0.24f - swingSin * 0.34f;
        renderEntityArmPart(rightArm, baseTex, null, matrices, consumers, light,
                0.56f - swingSin * 0.18f, rightY, rightZ,
                -72.0f - swingSin * 30.0f, 16.0f + swingSin * 18.0f, 10.0f,
                0.56f, 0.46f, 0.0f, 0.0f, 0.0f, 0.0f);

        float leftLift = swingSin * 0.65f;
        renderEntityArmPart(leftArm, baseTex, null, matrices, consumers, light,
                -0.62f, Mth.lerp(leftLift, -1.08f, -0.62f), -0.30f - leftLift * 0.12f,
                -68.0f, -14.0f, -10.0f,
                0.56f, 0.46f, 0.0f, 0.0f, 0.0f, 0.0f);
    }

    private static void renderEvokerCastArms(
            Mob mob,
            ModelPart root,
            ResourceLocation baseTex,
            PoseStack matrices,
            MultiBufferSource consumers,
            int light,
            float tickDelta
    ) {
        if (evokerCastBlend <= 0.002f) {
            return;
        }
        ModelPart rightArm = findChildPath(root, "right_arm");
        ModelPart leftArm = findChildPath(root, "left_arm");

        float chantWave = Mth.cos((mob.tickCount + tickDelta) * 0.666f) * 10.0f * evokerCastBlend;
        float ty = Mth.lerp(evokerCastBlend, -1.04f, -0.42f);
        float tz = -0.30f - evokerCastBlend * 0.06f;

        renderEntityArmPart(leftArm, baseTex, null, matrices, consumers, light,
                -0.54f, ty, tz, -68.0f + chantWave, -16.0f, -14.0f,
                1.0f, 1.0f, 0.0f, 0.0f, 0.0f, 0.0f);
        renderEntityArmPart(rightArm, baseTex, null, matrices, consumers, light,
                0.54f, ty, tz, -68.0f - chantWave, 16.0f, 14.0f,
                1.0f, 1.0f, 0.0f, 0.0f, 0.0f, 0.0f);
    }

    private static void renderIllagerMeleeArm(
            Mob mob,
            ModelPart root,
            ResourceLocation baseTex,
            PoseStack matrices,
            MultiBufferSource consumers,
            int light,
            float swing
    ) {
        if (swing <= 0.0f) {
            return;
        }
        boolean isVex = mob instanceof Vex;
        ModelPart rightArm = isVex
                ? findChildPath(root, "body", "right_arm")
                : findChildPath(root, "right_arm");

        float swingSin = Mth.sin(Mth.sqrt(swing) * (float) Math.PI);
        float thick = isVex ? 1.85f : 1.0f;
        float len = isVex ? 2.4f : 1.0f;
        renderEntityArmPart(rightArm, baseTex, null, matrices, consumers, light,
                0.54f - swingSin * 0.16f, Mth.lerp(swingSin, -0.96f, -0.42f), -0.24f - swingSin * 0.28f,
                -72.0f - swingSin * 30.0f, 12.0f + swingSin * 20.0f, 8.0f,
                thick, len, 0.0f, 0.0f, 0.0f, 0.0f);
    }

    private static void renderSnowGolemThrowArm(
            ModelPart root,
            ResourceLocation baseTex,
            PoseStack matrices,
            MultiBufferSource consumers,
            int light,
            float swing
    ) {
        if (swing <= 0.0f) {
            return;
        }
        ModelPart rightArm = findChildPath(root, "right_arm");
        float swingSin = Mth.sin(Mth.sqrt(swing) * (float) Math.PI);
        // Snow Golem stick arm cuboid extends along +X; +90° Z-alignment maps it along +Y cleanly.
        renderEntityArmPart(rightArm, baseTex, null, matrices, consumers, light,
                0.52f - swingSin * 0.18f, Mth.lerp(swingSin, -0.92f, -0.44f), -0.26f - swingSin * 0.26f,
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
            ResourceLocation baseTex,
            ResourceLocation overlayTex,
            PoseStack matrices,
            MultiBufferSource consumers,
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
            ResourceLocation baseTex,
            ResourceLocation overlayTex,
            PoseStack matrices,
            MultiBufferSource consumers,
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
        float oldPivotX = arm.x;
        float oldPivotY = arm.y;
        float oldPivotZ = arm.z;
        float oldPitch = arm.xRot;
        float oldYaw = arm.yRot;
        float oldRoll = arm.zRot;
        float oldXScale = arm.xScale;
        float oldYScale = arm.yScale;
        float oldZScale = arm.zScale;
        boolean oldVisible = arm.visible;
        boolean oldHidden = arm.skipDraw;

        try {
            arm.x = 0.0f;
            arm.y = 0.0f;
            arm.z = 0.0f;
            arm.xRot = 0.0f;
            arm.yRot = 0.0f;
            arm.zRot = 0.0f;
            arm.xScale = 1.0f;
            arm.yScale = 1.0f;
            arm.zScale = 1.0f;
            arm.visible = true;
            arm.skipDraw = false;

            matrices.pushPose();
            matrices.translate(tx, ty, tz);
            matrices.mulPose(Axis.YP.rotationDegrees(yawDeg));
            matrices.mulPose(Axis.XP.rotationDegrees(pitchDeg));
            matrices.mulPose(Axis.ZP.rotationDegrees(rollDeg));
            matrices.scale(thicknessScale, lengthScale, thicknessScale);
            if (alignZDeg != 0.0f) {
                matrices.mulPose(Axis.ZP.rotationDegrees(alignZDeg));
            }
            if (localCenterBlocksX != 0.0f || localCenterBlocksY != 0.0f || localCenterBlocksZ != 0.0f) {
                matrices.translate(-localCenterBlocksX, -localCenterBlocksY, -localCenterBlocksZ);
            }

            arm.render(matrices, consumers.getBuffer(RenderType.entityCutoutNoCull(baseTex)),
                    light, OverlayTexture.NO_OVERLAY);
            if (overlayTex != null) {
                matrices.pushPose();
                matrices.scale(1.06f, 1.02f, 1.06f);
                arm.render(matrices, consumers.getBuffer(RenderType.entityCutoutNoCull(overlayTex)),
                        light, OverlayTexture.NO_OVERLAY);
                matrices.popPose();
            }
            matrices.popPose();
        } finally {
            arm.x = oldPivotX;
            arm.y = oldPivotY;
            arm.z = oldPivotZ;
            arm.xRot = oldPitch;
            arm.yRot = oldYaw;
            arm.zRot = oldRoll;
            arm.xScale = oldXScale;
            arm.yScale = oldYScale;
            arm.zScale = oldZScale;
            arm.visible = oldVisible;
            arm.skipDraw = oldHidden;
        }
    }
}
