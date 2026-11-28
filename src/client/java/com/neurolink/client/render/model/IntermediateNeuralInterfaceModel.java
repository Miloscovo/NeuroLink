package com.neurolink.client.render.model;

import com.neurolink.NeuroLinkMod;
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
 * T2 Intermediate Neural Interface wearable 3D model (refined slate crown, dual short antennae,
 * diamond-amethyst hybrid nodes, glowing conduits, and left-eye AR visor).
 */
public class IntermediateNeuralInterfaceModel extends NeuralHeadWearableModel {
    public static final EntityModelLayer LAYER = new EntityModelLayer(
            new Identifier(NeuroLinkMod.MOD_ID, "intermediate_neural_interface"),
            "main"
    );
    public static final Identifier BASE_TEXTURE = new Identifier(
            NeuroLinkMod.MOD_ID,
            "textures/entity/intermediate_neural_interface.png"
    );
    public static final Identifier EMISSIVE_TEXTURE = new Identifier(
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

    public static TexturedModelData getTexturedModelData() {
        ModelData modelData = new ModelData();
        ModelPartData root = modelData.getRoot();
        ModelPartData head = root.addChild("head", ModelPartBuilder.create(), ModelTransform.NONE);

        head.addChild(
                "chassis",
                ModelPartBuilder.create()
                        .uv(0, 0).cuboid(-4.5F, -6.6F, -4.85F, 9.0F, 1.0F, 1.0F, new Dilation(0.05F))
                        .uv(22, 0).cuboid(-2.5F, -7.6F, -4.75F, 5.0F, 1.0F, 1.0F, new Dilation(-0.08F))
                        .uv(34, 0).cuboid(3.85F, -6.8F, -4.6F, 1.0F, 1.0F, 4.0F, new Dilation(0.05F))
                        .uv(44, 0).cuboid(-4.85F, -6.8F, -4.6F, 1.0F, 1.0F, 4.0F, new Dilation(0.05F))
                        .uv(54, 0).cuboid(-1.5F, -5.2F, 4.05F, 3.0F, 2.0F, 1.0F, new Dilation(-0.05F))
                        .uv(0, 5).cuboid(4.0F, -6.3F, -1.0F, 1.0F, 3.0F, 2.0F, new Dilation(0.02F))
                        .uv(6, 5).cuboid(-5.0F, -6.3F, -1.0F, 1.0F, 3.0F, 2.0F, new Dilation(0.02F))
                        .uv(12, 5).cuboid(3.85F, -4.7F, 0.7F, 1.0F, 1.0F, 4.0F, new Dilation(0.02F))
                        .uv(22, 5).cuboid(-4.85F, -4.7F, 0.7F, 1.0F, 1.0F, 4.0F, new Dilation(0.02F))
                        .uv(32, 5).cuboid(-4.5F, -4.7F, 3.85F, 9.0F, 1.0F, 1.0F, new Dilation(0.06F))
                        .uv(52, 5).cuboid(3.85F, -6.2F, -4.6F, 1.0F, 2.0F, 1.0F, new Dilation(-0.05F)),
                ModelTransform.pivot(0.0F, 0.0F, 0.0F)
        );

        ModelPartData antennae = head.addChild("antennae", ModelPartBuilder.create(), ModelTransform.pivot(0.0F, 0.0F, 0.0F));
        antennae.addChild(
                "antenna_right_r1",
                ModelPartBuilder.create().uv(60, 5).cuboid(-0.5F, -2.0F, -0.5F, 1.0F, 2.0F, 1.0F, new Dilation(-0.24F)),
                ModelTransform.of(-4.35F, -6.2F, 0.3F, 0.3142F, 0.0F, -0.1745F)
        );
        antennae.addChild(
                "antenna_left_r1",
                ModelPartBuilder.create().uv(56, 5).cuboid(-0.5F, -2.0F, -0.5F, 1.0F, 2.0F, 1.0F, new Dilation(-0.24F)),
                ModelTransform.of(4.35F, -6.2F, 0.3F, 0.3142F, 0.0F, 0.1745F)
        );

        head.addChild(
                "amethyst_nodes",
                ModelPartBuilder.create()
                        .uv(0, 10).cuboid(4.35F, -6.3F, -0.5F, 1.0F, 3.0F, 1.0F, new Dilation(-0.1F))
                        .uv(4, 10).cuboid(4.35F, -5.3F, -1.0F, 1.0F, 1.0F, 2.0F, new Dilation(-0.08F))
                        .uv(10, 10).cuboid(-5.35F, -6.3F, -0.5F, 1.0F, 3.0F, 1.0F, new Dilation(-0.1F))
                        .uv(14, 10).cuboid(-5.35F, -5.3F, -1.0F, 1.0F, 1.0F, 2.0F, new Dilation(-0.08F))
                        .uv(20, 10).cuboid(-1.5F, -7.7F, -4.95F, 3.0F, 1.0F, 1.0F, new Dilation(-0.22F))
                        .uv(28, 10).cuboid(-0.5F, -4.7F, 4.45F, 1.0F, 1.0F, 1.0F, new Dilation(-0.1F)),
                ModelTransform.pivot(0.0F, 0.0F, 0.0F)
        );

        head.addChild(
                "emissive",
                ModelPartBuilder.create()
                        .uv(32, 10).cuboid(2.0F, -6.6F, -5.25F, 2.0F, 1.0F, 1.0F, new Dilation(-0.25F))
                        .uv(38, 10).cuboid(-4.0F, -6.6F, -5.25F, 2.0F, 1.0F, 1.0F, new Dilation(-0.25F))
                        .uv(44, 10).cuboid(4.15F, -6.8F, -3.4F, 1.0F, 1.0F, 2.0F, new Dilation(-0.25F))
                        .uv(50, 10).cuboid(-5.15F, -6.8F, -3.4F, 1.0F, 1.0F, 2.0F, new Dilation(-0.25F))
                        .uv(56, 10).cuboid(-1.0F, -4.7F, 4.65F, 2.0F, 1.0F, 1.0F, new Dilation(-0.24F)),
                ModelTransform.pivot(0.0F, 0.0F, 0.0F)
        );

        head.addChild(
                "visor",
                ModelPartBuilder.create()
                        .uv(0, 14).cuboid(0.2F, -5.6F, -5.1F, 4.0F, 2.0F, 1.0F, new Dilation(-0.22F)),
                ModelTransform.pivot(0.0F, 0.0F, 0.0F)
        );

        return TexturedModelData.of(modelData, 64, 64);
    }
}
