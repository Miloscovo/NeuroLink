package com.neurolink.item;

import com.neurolink.component.ModComponents;
import com.neurolink.logic.KeybindLabelFormatter;
import com.neurolink.logic.NeuralChipType;
import com.neurolink.logic.RemoteInteractManager;
import com.neurolink.logic.RemoteInteractRules;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Reusable handheld binding tool for linking containers and GUI blocks into
 * an equipped Neural Interface's Remote Terminal via Shift + right-click.
 */
public class NeuralLinkConnectorItem extends Item {
    public NeuralLinkConnectorItem(Properties settings) {
        super(settings.stacksTo(1));
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null) {
            return InteractionResult.PASS;
        }

        Level world = context.getLevel();
        BlockPos pos = context.getClickedPos();
        if (world.isClientSide) {
            var comp = ModComponents.getPlayerNeural(player);
            ItemStack equipped = comp.getEquippedInterface();
            BlockState state = world.getBlockState(pos);
            RemoteInteractRules.ConnectorAction action = RemoteInteractRules.evaluateConnectorUse(
                    player.isShiftKeyDown(),
                    comp.isConsciousnessDetached(),
                    player.isSpectator(),
                    NeuralInterfaceItem.hasChip(equipped, NeuralChipType.REMOTE_INTERACT),
                    RemoteInteractRules.isBindableGuiBlock(world, pos, state)
            );
            return action == RemoteInteractRules.ConnectorAction.BIND_OR_UNBIND
                    ? InteractionResult.SUCCESS
                    : InteractionResult.PASS;
        }

        if (player instanceof ServerPlayer serverPlayer) {
            if (!player.isShiftKeyDown()) {
                return InteractionResult.PASS;
            }
            boolean handled = RemoteInteractManager.bindBlockTarget(serverPlayer, pos);
            return handled ? InteractionResult.SUCCESS : InteractionResult.CONSUME;
        }
        return InteractionResult.PASS;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level world, List<Component> tooltip, TooltipFlag context) {
        tooltip.add(Component.translatable(
                "tooltip.neurolink.neural_link_connector",
                KeybindLabelFormatter.getSneakUseComboLabel()
        ).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.neurolink.neural_link_connector_req").withStyle(ChatFormatting.DARK_AQUA));
    }
}
