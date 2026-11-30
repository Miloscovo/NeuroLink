package com.neurolink.client.render.model;

import com.neurolink.NeuroLinkMod;
import com.neurolink.logic.NeuralRenderMath;
import net.minecraft.client.model.Dilation;
import net.minecraft.client.model.ModelData;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.model.ModelPartBuilder;
import net.minecraft.client.model.ModelPartData;
import net.minecraft.client.model.ModelTransform;
import net.minecraft.client.model.TexturedModelData;
import net.minecraft.client.render.entity.model.EntityModelLayer;
import net.minecraft.util.Identifier;

import java.util.List;

/**
 * T3 Advanced Neural Interface wearable 3D model (sculk-infused chassis, echo conduits, dual antennae, swaying neural tendrils).
 */
public class AdvancedNeuralInterfaceModel extends NeuralHeadWearableModel {
    public static final EntityModelLayer LAYER = new EntityModelLayer(
            new Identifier(NeuroLinkMod.MOD_ID, "advanced_neural_interface"),
            "main"
    );
    public static final Identifier BASE_TEXTURE = new Identifier(
            NeuroLinkMod.MOD_ID,
            "textures/entity/advanced_neural_interface.png"
    );
    public static final Identifier EMISSIVE_TEXTURE = new Identifier(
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
        tendrilLeft.pitch = pose.leftPitch();
        tendrilLeft.roll = pose.leftRoll();
        tendrilRight.pitch = pose.rightPitch();
        tendrilRight.roll = pose.rightRoll();
    }

    public static TexturedModelData getTexturedModelData() {
        ModelData modelData = new ModelData();
        ModelPartData root = modelData.getRoot();
        ModelPartData head = root.addChild("head", ModelPartBuilder.create(), ModelTransform.NONE);

        head.addChild(
                "chassis",
                ModelPartBuilder.create()
                        .uv(0, 0).cuboid(-4.5F, -7.4F, -4.9F, 9.0F, 2.0F, 1.0F, new Dilation(-0.05F))
                        .uv(21, 0).cuboid(-2.5F, -7.8F, -4.8F, 5.0F, 1.0F, 1.0F, new Dilation(-0.12F))
                        .uv(34, 0).cuboid(3.9F, -7.0F, -4.6F, 1.0F, 2.0F, 4.0F, new Dilation(-0.05F))
                        .uv(45, 0).cuboid(-4.9F, -7.0F, -4.6F, 1.0F, 2.0F, 4.0F, new Dilation(-0.05F))
                        .uv(56, 0).cuboid(4.1F, -6.2F, -1.5F, 1.0F, 3.0F, 3.0F, new Dilation(0.0F))
                        .uv(0, 7).cuboid(-5.1F, -6.2F, -1.5F, 1.0F, 3.0F, 3.0F, new Dilation(0.0F))
                        .uv(9, 7).cuboid(3.8F, -5.5F, 0.8F, 1.0F, 2.0F, 4.0F, new Dilation(-0.05F))
                        .uv(20, 7).cuboid(-4.8F, -5.5F, 0.8F, 1.0F, 2.0F, 4.0F, new Dilation(-0.05F))
                        .uv(31, 7).cuboid(-4.5F, -5.5F, 3.9F, 9.0F, 2.0F, 1.0F, new Dilation(0.05F))
                        .uv(52, 7).cuboid(-2.5F, -6.0F, 4.1F, 5.0F, 3.0F, 1.0F, new Dilation(-0.05F))
                        .uv(0, 14).cuboid(3.9F, -6.0F, -4.6F, 1.0F, 2.0F, 1.0F, new Dilation(-0.05F)),
                ModelTransform.pivot(0.0F, 0.0F, 0.0F)
        );

        ModelPartData antennae = head.addChild("antennae", ModelPartBuilder.create(), ModelTransform.pivot(0.0F, 0.0F, 0.0F));
        antennae.addChild(
                "antenna_right_r1",
                ModelPartBuilder.create().uv(10, 14).cuboid(-0.5F, -2.0F, -0.5F, 1.0F, 2.0F, 1.0F, new Dilation(-0.22F)),
                ModelTransform.of(-4.4F, -6.0F, 0.5F, 0.3927F, 0.0F, -0.2094F)
        );
        antennae.addChild(
                "antenna_left_r1",
                ModelPartBuilder.create().uv(5, 14).cuboid(-0.5F, -2.0F, -0.5F, 1.0F, 2.0F, 1.0F, new Dilation(-0.22F)),
                ModelTransform.of(4.4F, -6.0F, 0.5F, 0.3927F, 0.0F, 0.2094F)
        );

        head.addChild(
                "amethyst_nodes",
                ModelPartBuilder.create()
                        .uv(15, 14).cuboid(4.5F, -6.2F, -0.5F, 1.0F, 3.0F, 1.0F, new Dilation(-0.08F))
                        .uv(20, 14).cuboid(4.5F, -5.2F, -1.5F, 1.0F, 1.0F, 3.0F, new Dilation(-0.08F))
                        .uv(29, 14).cuboid(4.8F, -5.2F, -0.5F, 1.0F, 1.0F, 1.0F, new Dilation(-0.18F))
                        .uv(34, 14).cuboid(-5.5F, -6.2F, -0.5F, 1.0F, 3.0F, 1.0F, new Dilation(-0.08F))
                        .uv(39, 14).cuboid(-5.5F, -5.2F, -1.5F, 1.0F, 1.0F, 3.0F, new Dilation(-0.08F))
                        .uv(48, 14).cuboid(-5.8F, -5.2F, -0.5F, 1.0F, 1.0F, 1.0F, new Dilation(-0.18F))
                        .uv(53, 14).cuboid(-0.5F, -6.0F, 4.5F, 1.0F, 3.0F, 1.0F, new Dilation(-0.05F))
                        .uv(0, 19).cuboid(-1.5F, -5.0F, 4.5F, 3.0F, 1.0F, 1.0F, new Dilation(-0.05F))
                        .uv(9, 19).cuboid(-0.5F, -5.0F, 4.7F, 1.0F, 1.0F, 1.0F, new Dilation(-0.12F)),
                ModelTransform.pivot(0.0F, 0.0F, 0.0F)
        );

        head.addChild(
                "emissive",
                ModelPartBuilder.create()
                        .uv(14, 19).cuboid(2.2F, -6.6F, -5.45F, 2.0F, 1.0F, 1.0F, new Dilation(-0.22F))
                        .uv(21, 19).cuboid(-4.2F, -6.6F, -5.45F, 2.0F, 1.0F, 1.0F, new Dilation(-0.22F))
                        .uv(28, 19).cuboid(4.45F, -6.5F, -3.5F, 1.0F, 1.0F, 2.0F, new Dilation(-0.22F))
                        .uv(35, 19).cuboid(-5.45F, -6.5F, -3.5F, 1.0F, 1.0F, 2.0F, new Dilation(-0.22F))
                        .uv(42, 19).cuboid(2.3F, -5.5F, 4.55F, 1.0F, 2.0F, 1.0F, new Dilation(-0.16F))
                        .uv(47, 19).cuboid(-3.3F, -5.5F, 4.55F, 1.0F, 2.0F, 1.0F, new Dilation(-0.16F)),
                ModelTransform.pivot(0.0F, 0.0F, 0.0F)
        );

        head.addChild(
                "visor",
                ModelPartBuilder.create()
                        .uv(52, 19).cuboid(0.25F, -6.1F, -5.1F, 4.0F, 3.0F, 1.0F, new Dilation(-0.3F)),
                ModelTransform.pivot(0.0F, 0.0F, 0.0F)
        );

        ModelPartData tendrilLeft = head.addChild("tendril_left", ModelPartBuilder.create(), ModelTransform.pivot(4.6F, -3.3F, 0.0F));
        tendrilLeft.addChild(
                "tendril_left_back_r1",
                ModelPartBuilder.create().uv(5, 24).cuboid(-0.5F, 0.0F, -0.5F, 1.0F, 2.0F, 1.0F, new Dilation(-0.28F)),
                ModelTransform.of(0.0F, 0.0F, 0.8F, -0.2094F, 0.0F, 0.1745F)
        );
        tendrilLeft.addChild(
                "tendril_left_front_r1",
                ModelPartBuilder.create().uv(0, 24).cuboid(-0.5F, -0.1F, -0.5F, 1.0F, 3.0F, 1.0F, new Dilation(-0.25F)),
                ModelTransform.of(-0.1F, 0.0F, -0.8F, 0.1745F, 0.0F, 0.1396F)
        );

        ModelPartData tendrilRight = head.addChild("tendril_right", ModelPartBuilder.create(), ModelTransform.pivot(-4.6F, -3.3F, 0.0F));
        tendrilRight.addChild(
                "tendril_right_back_r1",
                ModelPartBuilder.create().uv(15, 24).cuboid(-0.5F, 0.0F, -0.5F, 1.0F, 2.0F, 1.0F, new Dilation(-0.28F)),
                ModelTransform.of(0.0F, 0.0F, 0.8F, -0.2094F, 0.0F, -0.1745F)
        );
        tendrilRight.addChild(
                "tendril_right_front_r1",
                ModelPartBuilder.create().uv(10, 24).cuboid(-0.5F, -0.1F, -0.5F, 1.0F, 3.0F, 1.0F, new Dilation(-0.25F)),
                ModelTransform.of(0.1F, 0.0F, -0.8F, 0.1745F, 0.0F, -0.1396F)
        );

        return TexturedModelData.of(modelData, 64, 64);
    }
}
