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
 * T1 Basic Neural Interface wearable 3D model (copper crown chassis, amethyst nodes, redstone LEDs, left-eye AR visor).
 */
public class BasicNeuralInterfaceModel extends NeuralHeadWearableModel {
    public static final EntityModelLayer LAYER = new EntityModelLayer(
            new Identifier(NeuroLinkMod.MOD_ID, "basic_neural_interface"),
            "main"
    );
    public static final Identifier BASE_TEXTURE = new Identifier(
            NeuroLinkMod.MOD_ID,
            "textures/entity/basic_neural_interface.png"
    );
    public static final Identifier EMISSIVE_TEXTURE = new Identifier(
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

    public static TexturedModelData getTexturedModelData() {
        ModelData modelData = new ModelData();
        ModelPartData root = modelData.getRoot();
        ModelPartData head = root.addChild("head", ModelPartBuilder.create(), ModelTransform.NONE);

        head.addChild(
                "chassis",
                ModelPartBuilder.create()
                        .uv(0, 0).cuboid(-4.5F, -6.5F, -4.8F, 9.0F, 1.0F, 1.0F, new Dilation(0.0F))
                        .uv(21, 0).cuboid(-2.5F, -7.2F, -4.7F, 5.0F, 1.0F, 1.0F, new Dilation(-0.1F))
                        .uv(34, 0).cuboid(3.8F, -7.0F, -4.6F, 1.0F, 1.0F, 4.0F, new Dilation(0.0F))
                        .uv(45, 0).cuboid(-4.8F, -7.0F, -4.6F, 1.0F, 1.0F, 4.0F, new Dilation(0.0F))
                        .uv(56, 0).cuboid(3.8F, -6.5F, -1.6F, 1.0F, 2.0F, 1.0F, new Dilation(0.0F))
                        .uv(0, 6).cuboid(-4.8F, -6.5F, -1.6F, 1.0F, 2.0F, 1.0F, new Dilation(0.0F))
                        .uv(5, 6).cuboid(3.9F, -6.3F, -1.0F, 1.0F, 3.0F, 2.0F, new Dilation(0.0F))
                        .uv(12, 6).cuboid(-4.9F, -6.3F, -1.0F, 1.0F, 3.0F, 2.0F, new Dilation(0.0F))
                        .uv(19, 6).cuboid(3.9F, -3.8F, -0.5F, 1.0F, 1.0F, 1.0F, new Dilation(-0.1F))
                        .uv(24, 6).cuboid(-4.9F, -3.8F, -0.5F, 1.0F, 1.0F, 1.0F, new Dilation(-0.1F))
                        .uv(29, 6).cuboid(3.8F, -4.7F, 0.6F, 1.0F, 1.0F, 4.0F, new Dilation(0.0F))
                        .uv(40, 6).cuboid(-4.8F, -4.7F, 0.6F, 1.0F, 1.0F, 4.0F, new Dilation(0.0F))
                        .uv(0, 12).cuboid(-4.5F, -4.7F, 3.8F, 9.0F, 1.0F, 1.0F, new Dilation(0.05F))
                        .uv(21, 12).cuboid(-1.5F, -5.2F, 4.0F, 3.0F, 2.0F, 1.0F, new Dilation(-0.05F))
                        .uv(30, 12).cuboid(3.9F, -6.2F, -4.6F, 1.0F, 2.0F, 1.0F, new Dilation(-0.05F))
                        .uv(35, 12).cuboid(4.0F, -5.2F, -3.7F, 1.0F, 1.0F, 2.0F, new Dilation(-0.1F)),
                ModelTransform.pivot(0.0F, 0.0F, 0.0F)
        );

        head.addChild(
                "amethyst_nodes",
                ModelPartBuilder.create()
                        .uv(42, 12).cuboid(4.3F, -6.3F, -0.5F, 1.0F, 3.0F, 1.0F, new Dilation(-0.08F))
                        .uv(47, 12).cuboid(4.3F, -5.3F, -1.5F, 1.0F, 1.0F, 3.0F, new Dilation(-0.08F))
                        .uv(56, 12).cuboid(4.6F, -5.3F, -0.5F, 1.0F, 1.0F, 1.0F, new Dilation(-0.18F))
                        .uv(0, 17).cuboid(-5.3F, -6.3F, -0.5F, 1.0F, 3.0F, 1.0F, new Dilation(-0.08F))
                        .uv(5, 17).cuboid(-5.3F, -5.3F, -1.5F, 1.0F, 1.0F, 3.0F, new Dilation(-0.08F))
                        .uv(14, 17).cuboid(-5.6F, -5.3F, -0.5F, 1.0F, 1.0F, 1.0F, new Dilation(-0.18F)),
                ModelTransform.pivot(0.0F, 0.0F, 0.0F)
        );

        head.addChild(
                "emissive",
                ModelPartBuilder.create()
                        .uv(19, 17).cuboid(-1.0F, -4.7F, 4.45F, 2.0F, 1.0F, 1.0F, new Dilation(-0.12F))
                        .uv(26, 17).cuboid(4.4F, -5.1F, -3.5F, 1.0F, 1.0F, 1.0F, new Dilation(-0.25F)),
                ModelTransform.pivot(0.0F, 0.0F, 0.0F)
        );

        head.addChild(
                "visor",
                ModelPartBuilder.create()
                        .uv(31, 17).cuboid(0.2F, -5.6F, -5.0F, 4.0F, 2.0F, 1.0F, new Dilation(-0.25F)),
                ModelTransform.pivot(0.0F, 0.0F, 0.0F)
        );

        return TexturedModelData.of(modelData, 64, 64);
    }
}
