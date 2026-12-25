package com.neurolink.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.neurolink.entity.NeuralBodyEntity;
import com.neurolink.logic.ConsciousnessStealthRules;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.ResourceLocation;

/**
 * Renders NeuralBodyEntity using the owner's player skin (classic or slim) and full 4-piece armor.
 */
public class NeuralBodyEntityRenderer extends HumanoidMobRenderer<NeuralBodyEntity, PlayerModel<NeuralBodyEntity>> {
    private static final float DEFAULT_SHADOW_RADIUS = 0.5f;
    private final PlayerModel<NeuralBodyEntity> classicModel;
    private final PlayerModel<NeuralBodyEntity> slimModel;

    public NeuralBodyEntityRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new PlayerModel<>(ctx.bakeLayer(ModelLayers.PLAYER), false), DEFAULT_SHADOW_RADIUS);
        this.classicModel = this.model;
        this.slimModel = new PlayerModel<>(ctx.bakeLayer(ModelLayers.PLAYER_SLIM), true);
        this.addLayer(new HumanoidArmorLayer<>(
                this,
                new HumanoidModel<>(ctx.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR)),
                new HumanoidModel<>(ctx.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR)),
                ctx.getModelManager()
        ));
    }

    @Override
    public boolean shouldRender(NeuralBodyEntity entity, Frustum frustum, double x, double y, double z) {
        if (shouldHideOwnBody(entity)) {
            return false;
        }
        return super.shouldRender(entity, frustum, x, y, z);
    }

    @Override
    public void render(
            NeuralBodyEntity entity,
            float f,
            float g,
            PoseStack matrixStack,
            MultiBufferSource vertexConsumerProvider,
            int i
    ) {
        if (shouldHideOwnBody(entity)) {
            this.shadowRadius = 0.0f;
            return;
        }
        this.shadowRadius = DEFAULT_SHADOW_RADIUS;
        this.model = isSlimSkin(entity) ? slimModel : classicModel;
        super.render(entity, f, g, matrixStack, vertexConsumerProvider, i);
    }

    @Override
    protected boolean shouldShowName(NeuralBodyEntity entity) {
        return !shouldHideOwnBody(entity) && super.shouldShowName(entity);
    }

    private static boolean shouldHideOwnBody(NeuralBodyEntity entity) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) {
            return false;
        }
        Optional<UUID> ownerId = entity.getOwnerUuid();
        if (ownerId.isEmpty() || !mc.player.getUUID().equals(ownerId.get())) {
            return false;
        }
        double minDistSq = mc.player.distanceToSqr(entity);
        if (mc.gameRenderer != null && mc.gameRenderer.getMainCamera() != null) {
            var camPos = mc.gameRenderer.getMainCamera().getPosition();
            double torsoDistSq = camPos.distanceToSqr(entity.getX(), entity.getY() + entity.getBbHeight() * 0.5, entity.getZ());
            double eyeDistSq = camPos.distanceToSqr(entity.getEyePosition());
            minDistSq = Math.min(minDistSq, Math.min(torsoDistSq, eyeDistSq));
        }
        return ConsciousnessStealthRules.shouldHideOwnBody(minDistSq);
    }

    @Override
    public ResourceLocation getTextureLocation(NeuralBodyEntity entity) {
        Optional<UUID> ownerId = entity.getOwnerUuid();
        if (ownerId.isPresent()) {
            ClientPacketListener nh = Minecraft.getInstance().getConnection();
            if (nh != null) {
                PlayerInfo entry = nh.getPlayerInfo(ownerId.get());
                if (entry != null) {
                    return entry.getSkinLocation();
                }
            }
            return DefaultPlayerSkin.getDefaultSkin(ownerId.get());
        }
        return DefaultPlayerSkin.getDefaultSkin();
    }

    private boolean isSlimSkin(NeuralBodyEntity entity) {
        Optional<UUID> ownerId = entity.getOwnerUuid();
        if (ownerId.isEmpty()) {
            return false;
        }
        ClientPacketListener nh = Minecraft.getInstance().getConnection();
        if (nh != null) {
            PlayerInfo entry = nh.getPlayerInfo(ownerId.get());
            if (entry != null) {
                return "slim".equals(entry.getModelName());
            }
        }
        return "slim".equals(DefaultPlayerSkin.getSkinModelName(ownerId.get()));
    }
}
