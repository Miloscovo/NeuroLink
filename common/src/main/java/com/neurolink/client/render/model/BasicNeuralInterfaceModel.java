package com.neurolink.client.render.model;

import com.neurolink.NeuroLinkMod;
import java.util.List;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.resources.ResourceLocation;

/**
 * T1 Basic Neural Interface wearable 3D model (copper crown chassis, amethyst nodes, redstone LEDs, left-eye AR visor).
 */
public class BasicNeuralInterfaceModel extends NeuralHeadWearableModel {
    public static final ModelLayerLocation LAYER = new ModelLayerLocation(
            new ResourceLocation(NeuroLinkMod.MOD_ID, "basic_neural_interface"),
            "main"
    );
    public static final ResourceLocation BASE_TEXTURE = new ResourceLocation(
            NeuroLinkMod.MOD_ID,
            "textures/entity/basic_neural_interface.png"
    );
    public static final ResourceLocation EMISSIVE_TEXTURE = new ResourceLocation(
            NeuroLinkMod.MOD_ID,
            "textures/entity/basic_neural_interface_emissive.png"
    );

    public BasicNeuralInterfaceModel(ModelPart root) {
        super(
                root,
                List.of("chassis", "amethyst_nodes"),
                List.of("emissive"),
                "visor",
                BASE_TEXTURE,
                EMISSIVE_TEXTURE
        );
    }

    public static LayerDefinition getTexturedModelData() {
        MeshDefinition modelData = new MeshDefinition();
        PartDefinition root = modelData.getRoot();
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create(), PartPose.ZERO);

        head.addOrReplaceChild(
                "chassis",
                CubeListBuilder.create()
                        .texOffs(0, 0).addBox(-4.5F, -6.5F, -4.8F, 9.0F, 1.0F, 1.0F, new CubeDeformation(0.0F))
                        .texOffs(21, 0).addBox(-2.5F, -7.2F, -4.7F, 5.0F, 1.0F, 1.0F, new CubeDeformation(-0.1F))
                        .texOffs(34, 0).addBox(3.8F, -7.0F, -4.6F, 1.0F, 1.0F, 4.0F, new CubeDeformation(0.0F))
                        .texOffs(45, 0).addBox(-4.8F, -7.0F, -4.6F, 1.0F, 1.0F, 4.0F, new CubeDeformation(0.0F))
                        .texOffs(56, 0).addBox(3.8F, -6.5F, -1.6F, 1.0F, 2.0F, 1.0F, new CubeDeformation(0.0F))
                        .texOffs(0, 6).addBox(-4.8F, -6.5F, -1.6F, 1.0F, 2.0F, 1.0F, new CubeDeformation(0.0F))
                        .texOffs(5, 6).addBox(3.9F, -6.3F, -1.0F, 1.0F, 3.0F, 2.0F, new CubeDeformation(0.0F))
                        .texOffs(12, 6).addBox(-4.9F, -6.3F, -1.0F, 1.0F, 3.0F, 2.0F, new CubeDeformation(0.0F))
                        .texOffs(19, 6).addBox(3.9F, -3.8F, -0.5F, 1.0F, 1.0F, 1.0F, new CubeDeformation(-0.1F))
                        .texOffs(24, 6).addBox(-4.9F, -3.8F, -0.5F, 1.0F, 1.0F, 1.0F, new CubeDeformation(-0.1F))
                        .texOffs(29, 6).addBox(3.8F, -4.7F, 0.6F, 1.0F, 1.0F, 4.0F, new CubeDeformation(0.0F))
                        .texOffs(40, 6).addBox(-4.8F, -4.7F, 0.6F, 1.0F, 1.0F, 4.0F, new CubeDeformation(0.0F))
                        .texOffs(0, 12).addBox(-4.5F, -4.7F, 3.8F, 9.0F, 1.0F, 1.0F, new CubeDeformation(0.05F))
                        .texOffs(21, 12).addBox(-1.5F, -5.2F, 4.0F, 3.0F, 2.0F, 1.0F, new CubeDeformation(-0.05F))
                        .texOffs(30, 12).addBox(3.9F, -6.2F, -4.6F, 1.0F, 2.0F, 1.0F, new CubeDeformation(-0.05F))
                        .texOffs(35, 12).addBox(4.0F, -5.2F, -3.7F, 1.0F, 1.0F, 2.0F, new CubeDeformation(-0.1F)),
                PartPose.offset(0.0F, 0.0F, 0.0F)
        );

        head.addOrReplaceChild(
                "amethyst_nodes",
                CubeListBuilder.create()
                        .texOffs(42, 12).addBox(4.3F, -6.3F, -0.5F, 1.0F, 3.0F, 1.0F, new CubeDeformation(-0.08F))
                        .texOffs(47, 12).addBox(4.3F, -5.3F, -1.5F, 1.0F, 1.0F, 3.0F, new CubeDeformation(-0.08F))
                        .texOffs(56, 12).addBox(4.6F, -5.3F, -0.5F, 1.0F, 1.0F, 1.0F, new CubeDeformation(-0.18F))
                        .texOffs(0, 17).addBox(-5.3F, -6.3F, -0.5F, 1.0F, 3.0F, 1.0F, new CubeDeformation(-0.08F))
                        .texOffs(5, 17).addBox(-5.3F, -5.3F, -1.5F, 1.0F, 1.0F, 3.0F, new CubeDeformation(-0.08F))
                        .texOffs(14, 17).addBox(-5.6F, -5.3F, -0.5F, 1.0F, 1.0F, 1.0F, new CubeDeformation(-0.18F)),
                PartPose.offset(0.0F, 0.0F, 0.0F)
        );

        head.addOrReplaceChild(
                "emissive",
                CubeListBuilder.create()
                        .texOffs(19, 17).addBox(-1.0F, -4.7F, 4.45F, 2.0F, 1.0F, 1.0F, new CubeDeformation(-0.12F))
                        .texOffs(26, 17).addBox(4.4F, -5.1F, -3.5F, 1.0F, 1.0F, 1.0F, new CubeDeformation(-0.25F)),
                PartPose.offset(0.0F, 0.0F, 0.0F)
        );

        head.addOrReplaceChild(
                "visor",
                CubeListBuilder.create()
                        .texOffs(31, 17).addBox(0.2F, -5.6F, -5.0F, 4.0F, 2.0F, 1.0F, new CubeDeformation(-0.25F)),
                PartPose.offset(0.0F, 0.0F, 0.0F)
        );

        return LayerDefinition.create(modelData, 64, 64);
    }
}
