package com.neurolink.client.screen;

import com.neurolink.logic.RemoteInteractBindings;
import com.neurolink.client.ClientNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * Compact NeuroLink-styled modal Screen for naming a newly bound Remote Terminal block
 * or renaming an existing entry from the Inventory Remote Terminal tab.
 */
public class RemoteTargetNameScreen extends Screen {
    private static final int BOX_WIDTH = 248;
    private static final int BOX_HEIGHT = 114;

    private final @Nullable Screen parent;
    private final boolean renameMode;
    private final int bindingIndex;
    private final BlockPos targetPos;
    private final Component defaultDisplayName;
    private final String initialCustomName;

    private EditBox nameField;

    private RemoteTargetNameScreen(
            @Nullable Screen parent,
            boolean renameMode,
            int bindingIndex,
            BlockPos targetPos,
            Component defaultDisplayName,
            String initialCustomName
    ) {
        super(Component.translatable(renameMode
                ? "gui.neurolink.rename_target_title"
                : "gui.neurolink.bind_name_title"));
        this.parent = parent;
        this.renameMode = renameMode;
        this.bindingIndex = bindingIndex;
        this.targetPos = targetPos != null ? targetPos.immutable() : BlockPos.ZERO;
        this.defaultDisplayName = defaultDisplayName != null ? defaultDisplayName : Component.empty();
        this.initialCustomName = initialCustomName != null ? initialCustomName : "";
    }

    public static RemoteTargetNameScreen forBind(BlockPos pos, Component defaultDisplayName) {
        return new RemoteTargetNameScreen(null, false, -1, pos, defaultDisplayName, "");
    }

    public static RemoteTargetNameScreen forRename(
            @Nullable Screen parent,
            int bindingIndex,
            String currentCustomName,
            Component defaultDisplayName,
            BlockPos pos
    ) {
        return new RemoteTargetNameScreen(parent, true, bindingIndex, pos, defaultDisplayName, currentCustomName);
    }

    @Override
    protected void init() {
        super.init();
        int left = (this.width - BOX_WIDTH) / 2;
        int top = (this.height - BOX_HEIGHT) / 2;

        String preserved = nameField != null ? nameField.getValue() : initialCustomName;
        nameField = new EditBox(
                this.font,
                left + 14,
                top + 46,
                BOX_WIDTH - 28,
                18,
                this.title
        );
        nameField.setMaxLength(RemoteInteractBindings.MAX_CUSTOM_NAME_LENGTH);
        nameField.setValue(preserved);
        nameField.setHint(
                Component.translatable("gui.neurolink.naming_placeholder", defaultDisplayName)
                        .withStyle(ChatFormatting.DARK_GRAY)
        );
        nameField.setTextColor(0xFFE6FAFF);
        nameField.moveCursorToEnd();
        addRenderableWidget(nameField);
        setInitialFocus(nameField);

        int btnW = (BOX_WIDTH - 36) / 2;
        int btnY = top + BOX_HEIGHT - 28;

        addRenderableWidget(Button.builder(
                Component.translatable(renameMode
                        ? "gui.neurolink.naming_confirm_rename"
                        : "gui.neurolink.naming_confirm_bind"),
                btn -> submitAndClose()
        ).bounds(left + 14, btnY, btnW, 18).build());

        addRenderableWidget(Button.builder(
                Component.translatable("gui.neurolink.naming_cancel"),
                btn -> onClose()
        ).bounds(left + 22 + btnW, btnY, btnW, 18).build());
    }

    private void submitAndClose() {
        String entered = nameField != null ? RemoteInteractBindings.sanitizeCustomName(nameField.getValue()) : "";
        if (renameMode) {
            ClientNetworking.sendRenameRemoteInteract(bindingIndex, entered);
        } else {
            ClientNetworking.sendBindRemoteInteract(targetPos, entered);
        }
        onClose();
    }

    @Override
    public void tick() {
        super.tick();
        if (nameField != null) {
            nameField.tick();
        }
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            submitAndClose();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void onClose() {
        if (this.minecraft != null) {
            this.minecraft.setScreen(parent);
        }
    }

    @Override
    public void render(GuiGraphics context, int mouseX, int mouseY, float delta) {
        this.renderBackground(context);

        int left = (this.width - BOX_WIDTH) / 2;
        int top = (this.height - BOX_HEIGHT) / 2;

        // NeuroLink dark-cyan & amethyst modal frame
        context.fill(left - 2, top - 2, left + BOX_WIDTH + 2, top + BOX_HEIGHT + 2, 0xFF14424A);
        context.fill(left, top, left + BOX_WIDTH, top + BOX_HEIGHT, 0xEE0E171D);
        context.fill(left, top, left + BOX_WIDTH, top + 18, 0xFF1A2933);
        context.fill(left, top + 18, left + BOX_WIDTH, top + 19, 0xFF8C53B5);

        context.drawString(this.font, this.title, left + 10, top + 5, 0xFFE6C8FF, false);

        // Target block name & coordinate subtitle
        Component sub = Component.literal(defaultDisplayName.getString()
                + " (" + targetPos.getX() + ", " + targetPos.getY() + ", " + targetPos.getZ() + ")");
        String subStr = sub.getString();
        int maxSubW = BOX_WIDTH - 24;
        String trimmedSub = this.font.width(subStr) > maxSubW
                ? this.font.plainSubstrByWidth(subStr, Math.max(12, maxSubW - this.font.width("..."))) + "..."
                : subStr;
        context.drawString(this.font, trimmedSub, left + 14, top + 27, 0xFF8BE8E5, false);

        // Subtle helper hint under input box
        Component hint = Component.translatable(renameMode
                ? "gui.neurolink.rename_clear_hint"
                : "gui.neurolink.bind_hint");
        context.pose().pushPose();
        context.pose().translate(left + 14, top + 69.0f, 0.0f);
        context.pose().scale(0.82f, 0.82f, 1.0f);
        context.drawString(this.font, hint, 0, 0, 0xFF7FA3AE, false);
        context.pose().popPose();

        super.render(context, mouseX, mouseY, delta);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
