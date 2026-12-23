package com.neurolink.item;

import com.neurolink.component.ModComponents;
import com.neurolink.logic.KeybindLabelFormatter;
import com.neurolink.logic.NeuralChipType;
import com.neurolink.logic.RemoteInteractManager;
import com.neurolink.logic.RemoteInteractRules;
import net.minecraft.block.BlockState;
import net.minecraft.client.item.TooltipContext;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemUsageContext;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Formatting;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Reusable handheld binding tool for linking containers and GUI blocks into
 * an equipped Neural Interface's Remote Terminal via Shift + right-click.
 */
public class NeuralLinkConnectorItem extends Item {
    public NeuralLinkConnectorItem(Settings settings) {
        super(settings.maxCount(1));
    }

    @Override
    public ActionResult useOnBlock(ItemUsageContext context) {
        PlayerEntity player = context.getPlayer();
        if (player == null) {
            return ActionResult.PASS;
        }

        World world = context.getWorld();
        BlockPos pos = context.getBlockPos();
        if (world.isClient) {
            var comp = ModComponents.PLAYER_NEURAL.get(player);
            ItemStack equipped = comp.getEquippedInterface();
            BlockState state = world.getBlockState(pos);
            RemoteInteractRules.ConnectorAction action = RemoteInteractRules.evaluateConnectorUse(
                    player.isSneaking(),
                    comp.isConsciousnessDetached(),
                    player.isSpectator(),
                    NeuralInterfaceItem.hasChip(equipped, NeuralChipType.REMOTE_INTERACT),
                    RemoteInteractRules.isBindableGuiBlock(world, pos, state)
            );
            return action == RemoteInteractRules.ConnectorAction.BIND_OR_UNBIND
                    ? ActionResult.SUCCESS
                    : ActionResult.PASS;
        }

        if (player instanceof ServerPlayerEntity serverPlayer) {
            if (!player.isSneaking()) {
                return ActionResult.PASS;
            }
            boolean handled = RemoteInteractManager.bindBlockTarget(serverPlayer, pos);
            return handled ? ActionResult.SUCCESS : ActionResult.CONSUME;
        }
        return ActionResult.PASS;
    }

    @Override
    public void appendTooltip(ItemStack stack, @Nullable World world, List<Text> tooltip, TooltipContext context) {
        tooltip.add(Text.translatable(
                "tooltip.neurolink.neural_link_connector",
                KeybindLabelFormatter.getSneakUseComboLabel()
        ).formatted(Formatting.GRAY));
        tooltip.add(Text.translatable("tooltip.neurolink.neural_link_connector_req").formatted(Formatting.DARK_AQUA));
    }
}
