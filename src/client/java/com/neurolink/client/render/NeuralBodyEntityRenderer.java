package com.neurolink.client.render;

import com.neurolink.entity.NeuralBodyEntity;
import com.neurolink.logic.ConsciousnessStealthRules;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.client.render.Frustum;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.BipedEntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.feature.ArmorFeatureRenderer;
import net.minecraft.client.render.entity.model.BipedEntityModel;
import net.minecraft.client.render.entity.model.EntityModelLayers;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.util.DefaultSkinHelper;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;

import java.util.Optional;
import java.util.UUID;

/**
 * Renders NeuralBodyEntity using the owner's player skin (classic or slim) and full 4-piece armor.
 */
public class NeuralBodyEntityRenderer extends BipedEntityRenderer<NeuralBodyEntity, PlayerEntityModel<NeuralBodyEntity>> {
    private static final float DEFAULT_SHADOW_RADIUS = 0.5f;
    private final PlayerEntityModel<NeuralBodyEntity> classicModel;
    private final PlayerEntityModel<NeuralBodyEntity> slimModel;

    public NeuralBodyEntityRenderer(EntityRendererFactory.Context ctx) {
        super(ctx, new PlayerEntityModel<>(ctx.getPart(EntityModelLayers.PLAYER), false), DEFAULT_SHADOW_RADIUS);
        this.classicModel = this.model;
        this.slimModel = new PlayerEntityModel<>(ctx.getPart(EntityModelLayers.PLAYER_SLIM), true);
        this.addFeature(new ArmorFeatureRenderer<>(
                this,
                new BipedEntityModel<>(ctx.getPart(EntityModelLayers.PLAYER_INNER_ARMOR)),
                new BipedEntityModel<>(ctx.getPart(EntityModelLayers.PLAYER_OUTER_ARMOR)),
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
            MatrixStack matrixStack,
            VertexConsumerProvider vertexConsumerProvider,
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
    protected boolean hasLabel(NeuralBodyEntity entity) {
        return !shouldHideOwnBody(entity) && super.hasLabel(entity);
    }

    private static boolean shouldHideOwnBody(NeuralBodyEntity entity) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc == null || mc.player == null) {
            return false;
        }
        Optional<UUID> ownerId = entity.getOwnerUuid();
        if (ownerId.isEmpty() || !mc.player.getUuid().equals(ownerId.get())) {
            return false;
        }
        double minDistSq = mc.player.squaredDistanceTo(entity);
        if (mc.gameRenderer != null && mc.gameRenderer.getCamera() != null) {
            var camPos = mc.gameRenderer.getCamera().getPos();
            double torsoDistSq = camPos.squaredDistanceTo(entity.getX(), entity.getY() + entity.getHeight() * 0.5, entity.getZ());
            double eyeDistSq = camPos.squaredDistanceTo(entity.getEyePos());
            minDistSq = Math.min(minDistSq, Math.min(torsoDistSq, eyeDistSq));
        }
        return ConsciousnessStealthRules.shouldHideOwnBody(minDistSq);
    }

    @Override
    public Identifier getTexture(NeuralBodyEntity entity) {
        Optional<UUID> ownerId = entity.getOwnerUuid();
        if (ownerId.isPresent()) {
            ClientPlayNetworkHandler nh = MinecraftClient.getInstance().getNetworkHandler();
            if (nh != null) {
                PlayerListEntry entry = nh.getPlayerListEntry(ownerId.get());
                if (entry != null) {
                    return entry.getSkinTexture();
                }
            }
            return DefaultSkinHelper.getTexture(ownerId.get());
        }
        return DefaultSkinHelper.getTexture();
    }

    private boolean isSlimSkin(NeuralBodyEntity entity) {
        Optional<UUID> ownerId = entity.getOwnerUuid();
        if (ownerId.isEmpty()) {
            return false;
        }
        ClientPlayNetworkHandler nh = MinecraftClient.getInstance().getNetworkHandler();
        if (nh != null) {
            PlayerListEntry entry = nh.getPlayerListEntry(ownerId.get());
            if (entry != null) {
                return "slim".equals(entry.getModel());
            }
        }
        return "slim".equals(DefaultSkinHelper.getModel(ownerId.get()));
    }
}
