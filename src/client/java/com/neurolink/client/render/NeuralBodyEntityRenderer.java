package com.neurolink.client.render;

import com.neurolink.entity.NeuralBodyEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.client.network.PlayerListEntry;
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
    private final PlayerEntityModel<NeuralBodyEntity> classicModel;
    private final PlayerEntityModel<NeuralBodyEntity> slimModel;

    public NeuralBodyEntityRenderer(EntityRendererFactory.Context ctx) {
        super(ctx, new PlayerEntityModel<>(ctx.getPart(EntityModelLayers.PLAYER), false), 0.5f);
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
    public void render(
            NeuralBodyEntity entity,
            float f,
            float g,
            MatrixStack matrixStack,
            VertexConsumerProvider vertexConsumerProvider,
            int i
    ) {
        this.model = isSlimSkin(entity) ? slimModel : classicModel;
        super.render(entity, f, g, matrixStack, vertexConsumerProvider, i);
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
