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
 * T2 Intermediate Neural Interface wearable 3D model (refined slate crown, dual short antennae,
 * diamond-amethyst hybrid nodes, glowing conduits, and left-eye AR visor).
 */
public class IntermediateNeuralInterfaceModel extends NeuralHeadWearableModel {
    public static final ModelLayerLocation LAYER = new ModelLayerLocation(
            new ResourceLocation(NeuroLinkMod.MOD_ID, "intermediate_neural_interface"),
            "main"
    );
    public static final ResourceLocation BASE_TEXTURE = new ResourceLocation(
            NeuroLinkMod.MOD_ID,
            "textures/entity/intermediate_neural_interface.png"
    );
    public static final ResourceLocation EMISSIVE_TEXTURE = new ResourceLocation(
            NeuroLinkMod.MOD_ID,
            "textures/entity/intermediate_neural_interface_emissive.png"
    );

    public IntermediateNeuralInterfaceModel(ModelPart root) {
        super(
                root,
                List.of("chassis", "antennae", "amethyst_nodes"),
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
                        .texOffs(0, 0).addBox(-4.5F, -6.6F, -4.85F, 9.0F, 1.0F, 1.0F, new CubeDeformation(0.05F))
                        .texOffs(22, 0).addBox(-2.5F, -7.6F, -4.75F, 5.0F, 1.0F, 1.0F, new CubeDeformation(-0.08F))
                        .texOffs(34, 0).addBox(3.85F, -6.8F, -4.6F, 1.0F, 1.0F, 4.0F, new CubeDeformation(0.05F))
                        .texOffs(44, 0).addBox(-4.85F, -6.8F, -4.6F, 1.0F, 1.0F, 4.0F, new CubeDeformation(0.05F))
                        .texOffs(54, 0).addBox(-1.5F, -5.2F, 4.05F, 3.0F, 2.0F, 1.0F, new CubeDeformation(-0.05F))
                        .texOffs(0, 5).addBox(4.0F, -6.3F, -1.0F, 1.0F, 3.0F, 2.0F, new CubeDeformation(0.02F))
                        .texOffs(6, 5).addBox(-5.0F, -6.3F, -1.0F, 1.0F, 3.0F, 2.0F, new CubeDeformation(0.02F))
                        .texOffs(12, 5).addBox(3.85F, -4.7F, 0.7F, 1.0F, 1.0F, 4.0F, new CubeDeformation(0.02F))
                        .texOffs(22, 5).addBox(-4.85F, -4.7F, 0.7F, 1.0F, 1.0F, 4.0F, new CubeDeformation(0.02F))
                        .texOffs(32, 5).addBox(-4.5F, -4.7F, 3.85F, 9.0F, 1.0F, 1.0F, new CubeDeformation(0.06F))
                        .texOffs(52, 5).addBox(3.85F, -6.2F, -4.6F, 1.0F, 2.0F, 1.0F, new CubeDeformation(-0.05F)),
                PartPose.offset(0.0F, 0.0F, 0.0F)
        );

        PartDefinition antennae = head.addOrReplaceChild("antennae", CubeListBuilder.create(), PartPose.offset(0.0F, 0.0F, 0.0F));
        antennae.addOrReplaceChild(
                "antenna_right_r1",
                CubeListBuilder.create().texOffs(60, 5).addBox(-0.5F, -2.0F, -0.5F, 1.0F, 2.0F, 1.0F, new CubeDeformation(-0.24F)),
                PartPose.offsetAndRotation(-4.35F, -6.2F, 0.3F, 0.3142F, 0.0F, -0.1745F)
        );
        antennae.addOrReplaceChild(
                "antenna_left_r1",
                CubeListBuilder.create().texOffs(56, 5).addBox(-0.5F, -2.0F, -0.5F, 1.0F, 2.0F, 1.0F, new CubeDeformation(-0.24F)),
                PartPose.offsetAndRotation(4.35F, -6.2F, 0.3F, 0.3142F, 0.0F, 0.1745F)
        );

        head.addOrReplaceChild(
                "amethyst_nodes",
                CubeListBuilder.create()
                        .texOffs(0, 10).addBox(4.35F, -6.3F, -0.5F, 1.0F, 3.0F, 1.0F, new CubeDeformation(-0.1F))
                        .texOffs(4, 10).addBox(4.35F, -5.3F, -1.0F, 1.0F, 1.0F, 2.0F, new CubeDeformation(-0.08F))
                        .texOffs(10, 10).addBox(-5.35F, -6.3F, -0.5F, 1.0F, 3.0F, 1.0F, new CubeDeformation(-0.1F))
                        .texOffs(14, 10).addBox(-5.35F, -5.3F, -1.0F, 1.0F, 1.0F, 2.0F, new CubeDeformation(-0.08F))
                        .texOffs(20, 10).addBox(-1.5F, -7.7F, -4.95F, 3.0F, 1.0F, 1.0F, new CubeDeformation(-0.22F))
                        .texOffs(28, 10).addBox(-0.5F, -4.7F, 4.45F, 1.0F, 1.0F, 1.0F, new CubeDeformation(-0.1F)),
                PartPose.offset(0.0F, 0.0F, 0.0F)
        );

        head.addOrReplaceChild(
                "emissive",
                CubeListBuilder.create()
                        .texOffs(32, 10).addBox(2.0F, -6.6F, -5.25F, 2.0F, 1.0F, 1.0F, new CubeDeformation(-0.25F))
                        .texOffs(38, 10).addBox(-4.0F, -6.6F, -5.25F, 2.0F, 1.0F, 1.0F, new CubeDeformation(-0.25F))
                        .texOffs(44, 10).addBox(4.15F, -6.8F, -3.4F, 1.0F, 1.0F, 2.0F, new CubeDeformation(-0.25F))
                        .texOffs(50, 10).addBox(-5.15F, -6.8F, -3.4F, 1.0F, 1.0F, 2.0F, new CubeDeformation(-0.25F))
                        .texOffs(56, 10).addBox(-1.0F, -4.7F, 4.65F, 2.0F, 1.0F, 1.0F, new CubeDeformation(-0.24F)),
                PartPose.offset(0.0F, 0.0F, 0.0F)
        );

        head.addOrReplaceChild(
                "visor",
                CubeListBuilder.create()
                        .texOffs(0, 14).addBox(0.2F, -5.6F, -5.1F, 4.0F, 2.0F, 1.0F, new CubeDeformation(-0.22F)),
                PartPose.offset(0.0F, 0.0F, 0.0F)
        );

        return LayerDefinition.create(modelData, 64, 64);
    }
}
