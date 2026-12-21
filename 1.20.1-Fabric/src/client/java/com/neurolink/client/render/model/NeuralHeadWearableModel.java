package com.neurolink.client.render.model;

import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.List;

/**
 * Shared two-pass wearable head model contract for T1 and T2 neural interfaces.
 */
public abstract class NeuralHeadWearableModel {
    protected final ModelPart head;
    private final List<ModelPart> solidParts;
    private final List<ModelPart> emissiveParts;
    private final ModelPart visor;
    private final Identifier baseTexture;
    private final Identifier emissiveTexture;

    protected NeuralHeadWearableModel(
            ModelPart root,
            List<String> solidChildNames,
            List<String> emissiveChildNames,
            String visorChildName,
            Identifier baseTexture,
            Identifier emissiveTexture
    ) {
        this.head = root.getChild("head");
        this.solidParts = resolveChildren(this.head, solidChildNames);
        this.emissiveParts = resolveChildren(this.head, emissiveChildNames);
        this.visor = this.head.getChild(visorChildName);
        this.baseTexture = baseTexture;
        this.emissiveTexture = emissiveTexture;
    }

    private static List<ModelPart> resolveChildren(ModelPart parent, List<String> names) {
        List<ModelPart> parts = new ArrayList<>(names.size());
        for (String name : names) {
            parts.add(parent.getChild(name));
        }
        return List.copyOf(parts);
    }

    public void animateWearable(float animationProgress, boolean powered, boolean projectingBody) {
    }

    public void renderBase(MatrixStack matrices, VertexConsumer vertices, int light, int overlay, boolean powered) {
        setVisible(solidParts, true);
        setVisible(emissiveParts, !powered);
        visor.visible = false;
        head.render(matrices, vertices, light, overlay);
    }

    public void renderEmissive(MatrixStack matrices, VertexConsumer vertices, int light, int overlay, float alpha) {
        setVisible(solidParts, false);
        setVisible(emissiveParts, true);
        visor.visible = true;
        head.render(matrices, vertices, light, overlay, 1.0f, 1.0f, 1.0f, alpha);
    }

    public Identifier getBaseTexture() {
        return baseTexture;
    }

    public Identifier getEmissiveTexture() {
        return emissiveTexture;
    }

    private static void setVisible(List<ModelPart> parts, boolean visible) {
        for (ModelPart part : parts) {
            part.visible = visible;
        }
    }
}
