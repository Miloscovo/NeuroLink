package com.neurolink.client.screen;

import com.neurolink.logic.RemoteInteractBindings;
import com.neurolink.network.ModNetworking;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketByteBufs;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.network.PacketByteBuf;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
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
    private final Text defaultDisplayName;
    private final String initialCustomName;

    private TextFieldWidget nameField;

    private RemoteTargetNameScreen(
            @Nullable Screen parent,
            boolean renameMode,
            int bindingIndex,
            BlockPos targetPos,
            Text defaultDisplayName,
            String initialCustomName
    ) {
        super(Text.translatable(renameMode
                ? "gui.neurolink.rename_target_title"
                : "gui.neurolink.bind_name_title"));
        this.parent = parent;
        this.renameMode = renameMode;
        this.bindingIndex = bindingIndex;
        this.targetPos = targetPos != null ? targetPos.toImmutable() : BlockPos.ORIGIN;
        this.defaultDisplayName = defaultDisplayName != null ? defaultDisplayName : Text.empty();
        this.initialCustomName = initialCustomName != null ? initialCustomName : "";
    }

    public static RemoteTargetNameScreen forBind(BlockPos pos, Text defaultDisplayName) {
        return new RemoteTargetNameScreen(null, false, -1, pos, defaultDisplayName, "");
    }

    public static RemoteTargetNameScreen forRename(
            @Nullable Screen parent,
            int bindingIndex,
            String currentCustomName,
            Text defaultDisplayName,
            BlockPos pos
    ) {
        return new RemoteTargetNameScreen(parent, true, bindingIndex, pos, defaultDisplayName, currentCustomName);
    }

    @Override
    protected void init() {
        super.init();
        int left = (this.width - BOX_WIDTH) / 2;
        int top = (this.height - BOX_HEIGHT) / 2;

        String preserved = nameField != null ? nameField.getText() : initialCustomName;
        nameField = new TextFieldWidget(
                this.textRenderer,
                left + 14,
                top + 46,
                BOX_WIDTH - 28,
                18,
                this.title
        );
        nameField.setMaxLength(RemoteInteractBindings.MAX_CUSTOM_NAME_LENGTH);
        nameField.setText(preserved);
        nameField.setPlaceholder(
                Text.translatable("gui.neurolink.naming_placeholder", defaultDisplayName)
                        .formatted(Formatting.DARK_GRAY)
        );
        nameField.setEditableColor(0xFFE6FAFF);
        nameField.setCursorToEnd();
        addDrawableChild(nameField);
        setInitialFocus(nameField);

        int btnW = (BOX_WIDTH - 36) / 2;
        int btnY = top + BOX_HEIGHT - 28;

        addDrawableChild(ButtonWidget.builder(
                Text.translatable(renameMode
                        ? "gui.neurolink.naming_confirm_rename"
                        : "gui.neurolink.naming_confirm_bind"),
                btn -> submitAndClose()
        ).dimensions(left + 14, btnY, btnW, 18).build());

        addDrawableChild(ButtonWidget.builder(
                Text.translatable("gui.neurolink.naming_cancel"),
                btn -> close()
        ).dimensions(left + 22 + btnW, btnY, btnW, 18).build());
    }

    private void submitAndClose() {
        String entered = nameField != null ? RemoteInteractBindings.sanitizeCustomName(nameField.getText()) : "";
        if (renameMode) {
            PacketByteBuf buf = PacketByteBufs.create();
            buf.writeInt(bindingIndex);
            buf.writeString(entered, 64);
            ClientPlayNetworking.send(ModNetworking.RENAME_REMOTE_INTERACT_C2S, buf);
        } else {
            PacketByteBuf buf = PacketByteBufs.create();
            buf.writeBlockPos(targetPos);
            buf.writeString(entered, 64);
            ClientPlayNetworking.send(ModNetworking.BIND_REMOTE_INTERACT_C2S, buf);
        }
        close();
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
            close();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void close() {
        if (this.client != null) {
            this.client.setScreen(parent);
        }
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        this.renderBackground(context);

        int left = (this.width - BOX_WIDTH) / 2;
        int top = (this.height - BOX_HEIGHT) / 2;

        // NeuroLink dark-cyan & amethyst modal frame
        context.fill(left - 2, top - 2, left + BOX_WIDTH + 2, top + BOX_HEIGHT + 2, 0xFF14424A);
        context.fill(left, top, left + BOX_WIDTH, top + BOX_HEIGHT, 0xEE0E171D);
        context.fill(left, top, left + BOX_WIDTH, top + 18, 0xFF1A2933);
        context.fill(left, top + 18, left + BOX_WIDTH, top + 19, 0xFF8C53B5);

        context.drawText(this.textRenderer, this.title, left + 10, top + 5, 0xFFE6C8FF, false);

        // Target block name & coordinate subtitle
        Text sub = Text.literal(defaultDisplayName.getString()
                + " (" + targetPos.getX() + ", " + targetPos.getY() + ", " + targetPos.getZ() + ")");
        String subStr = sub.getString();
        int maxSubW = BOX_WIDTH - 24;
        String trimmedSub = this.textRenderer.getWidth(subStr) > maxSubW
                ? this.textRenderer.trimToWidth(subStr, Math.max(12, maxSubW - this.textRenderer.getWidth("..."))) + "..."
                : subStr;
        context.drawText(this.textRenderer, trimmedSub, left + 14, top + 27, 0xFF8BE8E5, false);

        // Subtle helper hint under input box
        Text hint = Text.translatable(renameMode
                ? "gui.neurolink.rename_clear_hint"
                : "gui.neurolink.bind_hint");
        context.getMatrices().push();
        context.getMatrices().translate(left + 14, top + 69.0f, 0.0f);
        context.getMatrices().scale(0.82f, 0.82f, 1.0f);
        context.drawText(this.textRenderer, hint, 0, 0, 0xFF7FA3AE, false);
        context.getMatrices().pop();

        super.render(context, mouseX, mouseY, delta);
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
