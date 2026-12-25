package com.neurolink.client.render.model;

import com.neurolink.NeuroLinkMod;
import com.neurolink.logic.NeuralRenderMath;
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
 * T3 Advanced Neural Interface wearable 3D model (sculk-infused chassis, echo conduits, dual antennae, swaying neural tendrils).
 */
public class AdvancedNeuralInterfaceModel extends NeuralHeadWearableModel {
    public static final ModelLayerLocation LAYER = new ModelLayerLocation(
            new ResourceLocation(NeuroLinkMod.MOD_ID, "advanced_neural_interface"),
            "main"
    );
    public static final ResourceLocation BASE_TEXTURE = new ResourceLocation(
            NeuroLinkMod.MOD_ID,
            "textures/entity/advanced_neural_interface.png"
    );
    public static final ResourceLocation EMISSIVE_TEXTURE = new ResourceLocation(
            NeuroLinkMod.MOD_ID,
            "textures/entity/advanced_neural_interface_emissive.png"
    );

    private final ModelPart tendrilLeft;
    private final ModelPart tendrilRight;

    public AdvancedNeuralInterfaceModel(ModelPart root) {
        super(
                root,
                List.of("chassis", "antennae", "amethyst_nodes"),
                List.of("emissive", "tendril_left", "tendril_right"),
                "visor",
                BASE_TEXTURE,
                EMISSIVE_TEXTURE
        );
        this.tendrilLeft = this.head.getChild("tendril_left");
        this.tendrilRight = this.head.getChild("tendril_right");
    }

    @Override
    public void animateWearable(float animationProgress, boolean powered, boolean projectingBody) {
        NeuralRenderMath.TendrilPose pose = NeuralRenderMath.computeTendrilPose(
                animationProgress,
                powered,
                projectingBody
        );
        tendrilLeft.xRot = pose.leftPitch();
        tendrilLeft.zRot = pose.leftRoll();
        tendrilRight.xRot = pose.rightPitch();
        tendrilRight.zRot = pose.rightRoll();
    }

    public static LayerDefinition getTexturedModelData() {
        MeshDefinition modelData = new MeshDefinition();
        PartDefinition root = modelData.getRoot();
        PartDefinition head = root.addOrReplaceChild("head", CubeListBuilder.create(), PartPose.ZERO);

        head.addOrReplaceChild(
                "chassis",
                CubeListBuilder.create()
                        .texOffs(0, 0).addBox(-4.5F, -7.4F, -4.9F, 9.0F, 2.0F, 1.0F, new CubeDeformation(-0.05F))
                        .texOffs(21, 0).addBox(-2.5F, -7.8F, -4.8F, 5.0F, 1.0F, 1.0F, new CubeDeformation(-0.12F))
                        .texOffs(34, 0).addBox(3.9F, -7.0F, -4.6F, 1.0F, 2.0F, 4.0F, new CubeDeformation(-0.05F))
                        .texOffs(45, 0).addBox(-4.9F, -7.0F, -4.6F, 1.0F, 2.0F, 4.0F, new CubeDeformation(-0.05F))
                        .texOffs(56, 0).addBox(4.1F, -6.2F, -1.5F, 1.0F, 3.0F, 3.0F, new CubeDeformation(0.0F))
                        .texOffs(0, 7).addBox(-5.1F, -6.2F, -1.5F, 1.0F, 3.0F, 3.0F, new CubeDeformation(0.0F))
                        .texOffs(9, 7).addBox(3.8F, -5.5F, 0.8F, 1.0F, 2.0F, 4.0F, new CubeDeformation(-0.05F))
                        .texOffs(20, 7).addBox(-4.8F, -5.5F, 0.8F, 1.0F, 2.0F, 4.0F, new CubeDeformation(-0.05F))
                        .texOffs(31, 7).addBox(-4.5F, -5.5F, 3.9F, 9.0F, 2.0F, 1.0F, new CubeDeformation(0.05F))
                        .texOffs(52, 7).addBox(-2.5F, -6.0F, 4.1F, 5.0F, 3.0F, 1.0F, new CubeDeformation(-0.05F))
                        .texOffs(0, 14).addBox(3.9F, -6.0F, -4.6F, 1.0F, 2.0F, 1.0F, new CubeDeformation(-0.05F)),
                PartPose.offset(0.0F, 0.0F, 0.0F)
        );

        PartDefinition antennae = head.addOrReplaceChild("antennae", CubeListBuilder.create(), PartPose.offset(0.0F, 0.0F, 0.0F));
        antennae.addOrReplaceChild(
                "antenna_right_r1",
                CubeListBuilder.create().texOffs(10, 14).addBox(-0.5F, -2.0F, -0.5F, 1.0F, 2.0F, 1.0F, new CubeDeformation(-0.22F)),
                PartPose.offsetAndRotation(-4.4F, -6.0F, 0.5F, 0.3927F, 0.0F, -0.2094F)
        );
        antennae.addOrReplaceChild(
                "antenna_left_r1",
                CubeListBuilder.create().texOffs(5, 14).addBox(-0.5F, -2.0F, -0.5F, 1.0F, 2.0F, 1.0F, new CubeDeformation(-0.22F)),
                PartPose.offsetAndRotation(4.4F, -6.0F, 0.5F, 0.3927F, 0.0F, 0.2094F)
        );

        head.addOrReplaceChild(
                "amethyst_nodes",
                CubeListBuilder.create()
                        .texOffs(15, 14).addBox(4.5F, -6.2F, -0.5F, 1.0F, 3.0F, 1.0F, new CubeDeformation(-0.08F))
                        .texOffs(20, 14).addBox(4.5F, -5.2F, -1.5F, 1.0F, 1.0F, 3.0F, new CubeDeformation(-0.08F))
                        .texOffs(29, 14).addBox(4.8F, -5.2F, -0.5F, 1.0F, 1.0F, 1.0F, new CubeDeformation(-0.18F))
                        .texOffs(34, 14).addBox(-5.5F, -6.2F, -0.5F, 1.0F, 3.0F, 1.0F, new CubeDeformation(-0.08F))
                        .texOffs(39, 14).addBox(-5.5F, -5.2F, -1.5F, 1.0F, 1.0F, 3.0F, new CubeDeformation(-0.08F))
                        .texOffs(48, 14).addBox(-5.8F, -5.2F, -0.5F, 1.0F, 1.0F, 1.0F, new CubeDeformation(-0.18F))
                        .texOffs(53, 14).addBox(-0.5F, -6.0F, 4.5F, 1.0F, 3.0F, 1.0F, new CubeDeformation(-0.05F))
                        .texOffs(0, 19).addBox(-1.5F, -5.0F, 4.5F, 3.0F, 1.0F, 1.0F, new CubeDeformation(-0.05F))
                        .texOffs(9, 19).addBox(-0.5F, -5.0F, 4.7F, 1.0F, 1.0F, 1.0F, new CubeDeformation(-0.12F)),
                PartPose.offset(0.0F, 0.0F, 0.0F)
        );

        head.addOrReplaceChild(
                "emissive",
                CubeListBuilder.create()
                        .texOffs(14, 19).addBox(2.2F, -6.6F, -5.45F, 2.0F, 1.0F, 1.0F, new CubeDeformation(-0.22F))
                        .texOffs(21, 19).addBox(-4.2F, -6.6F, -5.45F, 2.0F, 1.0F, 1.0F, new CubeDeformation(-0.22F))
                        .texOffs(28, 19).addBox(4.45F, -6.5F, -3.5F, 1.0F, 1.0F, 2.0F, new CubeDeformation(-0.22F))
                        .texOffs(35, 19).addBox(-5.45F, -6.5F, -3.5F, 1.0F, 1.0F, 2.0F, new CubeDeformation(-0.22F))
                        .texOffs(42, 19).addBox(2.3F, -5.5F, 4.55F, 1.0F, 2.0F, 1.0F, new CubeDeformation(-0.16F))
                        .texOffs(47, 19).addBox(-3.3F, -5.5F, 4.55F, 1.0F, 2.0F, 1.0F, new CubeDeformation(-0.16F)),
                PartPose.offset(0.0F, 0.0F, 0.0F)
        );

        head.addOrReplaceChild(
                "visor",
                CubeListBuilder.create()
                        .texOffs(52, 19).addBox(0.25F, -6.1F, -5.1F, 4.0F, 3.0F, 1.0F, new CubeDeformation(-0.3F)),
                PartPose.offset(0.0F, 0.0F, 0.0F)
        );

        PartDefinition tendrilLeft = head.addOrReplaceChild("tendril_left", CubeListBuilder.create(), PartPose.offset(4.6F, -3.3F, 0.0F));
        tendrilLeft.addOrReplaceChild(
                "tendril_left_back_r1",
                CubeListBuilder.create().texOffs(5, 24).addBox(-0.5F, 0.0F, -0.5F, 1.0F, 2.0F, 1.0F, new CubeDeformation(-0.28F)),
                PartPose.offsetAndRotation(0.0F, 0.0F, 0.8F, -0.2094F, 0.0F, 0.1745F)
        );
        tendrilLeft.addOrReplaceChild(
                "tendril_left_front_r1",
                CubeListBuilder.create().texOffs(0, 24).addBox(-0.5F, -0.1F, -0.5F, 1.0F, 3.0F, 1.0F, new CubeDeformation(-0.25F)),
                PartPose.offsetAndRotation(-0.1F, 0.0F, -0.8F, 0.1745F, 0.0F, 0.1396F)
        );

        PartDefinition tendrilRight = head.addOrReplaceChild("tendril_right", CubeListBuilder.create(), PartPose.offset(-4.6F, -3.3F, 0.0F));
        tendrilRight.addOrReplaceChild(
                "tendril_right_back_r1",
                CubeListBuilder.create().texOffs(15, 24).addBox(-0.5F, 0.0F, -0.5F, 1.0F, 2.0F, 1.0F, new CubeDeformation(-0.28F)),
                PartPose.offsetAndRotation(0.0F, 0.0F, 0.8F, -0.2094F, 0.0F, -0.1745F)
        );
        tendrilRight.addOrReplaceChild(
                "tendril_right_front_r1",
                CubeListBuilder.create().texOffs(10, 24).addBox(-0.5F, -0.1F, -0.5F, 1.0F, 3.0F, 1.0F, new CubeDeformation(-0.25F)),
                PartPose.offsetAndRotation(0.1F, 0.0F, -0.8F, 0.1745F, 0.0F, -0.1396F)
        );

        return LayerDefinition.create(modelData, 64, 64);
    }
}
