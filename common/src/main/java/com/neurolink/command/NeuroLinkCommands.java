package com.neurolink.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.config.NeuroLinkConfig;
import com.neurolink.config.NeuroLinkConfigManager;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.logic.ConsciousnessStealthManager;
import com.neurolink.logic.NeuralChipType;
import com.neurolink.logic.NeuralProjectionManager;
import com.neurolink.network.ModNetworking;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Registers server-side OP administration commands under {@code /neurolink}.
 * Intentionally omits {@code config} so the client-side {@code /neurolink config} command remains unobstructed.
 */
public final class NeuroLinkCommands {
    private NeuroLinkCommands() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        registerCommands(dispatcher);
    }

    private static void registerCommands(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("neurolink")
                .requires(source -> source.hasPermission(2))
                .then(Commands.literal("reload")
                        .executes(NeuroLinkCommands::executeReload))
                .then(Commands.literal("status")
                        .executes(ctx -> executeStatus(ctx, ctx.getSource().getPlayerOrException()))
                        .then(Commands.argument("target", EntityArgument.player())
                                .executes(ctx -> executeStatus(ctx, EntityArgument.getPlayer(ctx, "target")))))
                .then(Commands.literal("disconnect")
                        .then(Commands.argument("target", EntityArgument.player())
                                .executes(ctx -> executeDisconnect(ctx, EntityArgument.getPlayer(ctx, "target")))))
                .then(Commands.literal("charge")
                        .executes(ctx -> executeCharge(ctx, ctx.getSource().getPlayerOrException(), -1))
                        .then(Commands.argument("target", EntityArgument.player())
                                .executes(ctx -> executeCharge(ctx, EntityArgument.getPlayer(ctx, "target"), -1))
                                .then(Commands.argument("amount", IntegerArgumentType.integer(1))
                                        .executes(ctx -> executeCharge(
                                                ctx,
                                                EntityArgument.getPlayer(ctx, "target"),
                                                IntegerArgumentType.getInteger(ctx, "amount")
                                        ))))));
    }

    private static int executeReload(CommandContext<CommandSourceStack> ctx) {
        MinecraftServer server = ctx.getSource().getServer();
        NeuroLinkConfig reloaded = NeuroLinkConfigManager.loadLocal();
        ModNetworking.broadcastConfigSync(server, reloaded.toServerSyncSnapshot());
        ctx.getSource().sendSuccess(() -> Component.translatable("command.neurolink.reload.success"), true);
        return 1;
    }

    private static int executeStatus(CommandContext<CommandSourceStack> ctx, ServerPlayer target) {
        PlayerNeuralComponent comp = ModComponents.getPlayerNeural(target);
        ItemStack equipped = comp.getEquippedInterface();
        int overloadPct = (int) Math.round(comp.getOverload());

        ctx.getSource().sendSuccess(
                () -> Component.translatable("command.neurolink.status.header", target.getDisplayName()),
                false
        );

        if (equipped.isEmpty() || !(equipped.getItem() instanceof NeuralInterfaceItem iface)) {
            ctx.getSource().sendSuccess(
                    () -> Component.translatable("command.neurolink.status.interface_none"),
                    false
            );
        } else {
            int energy = NeuralInterfaceItem.getEnergy(equipped);
            int maxEnergy = NeuralInterfaceItem.getMaxEnergy(equipped);
            ctx.getSource().sendSuccess(
                    () -> Component.translatable("command.neurolink.status.interface", iface.getTier(), energy, maxEnergy),
                    false
            );
            Component chipsText = formatInstalledChips(equipped);
            ctx.getSource().sendSuccess(
                    () -> Component.translatable("command.neurolink.status.chips", chipsText),
                    false
            );
        }

        ctx.getSource().sendSuccess(
                () -> Component.translatable("command.neurolink.status.overload", overloadPct),
                false
        );

        if (comp.isProjecting()) {
            Component mobName = resolvePossessedMobName(ctx.getSource().getServer(), comp.getPossessedEntityUuid());
            ctx.getSource().sendSuccess(
                    () -> Component.translatable("command.neurolink.status.projection_active", mobName),
                    false
            );
        } else if (comp.isStealthing()) {
            ctx.getSource().sendSuccess(
                    () -> Component.translatable("command.neurolink.status.stealth_active"),
                    false
            );
        } else {
            ctx.getSource().sendSuccess(
                    () -> Component.translatable("command.neurolink.status.projection_inactive"),
                    false
            );
        }
        return 1;
    }

    private static Component formatInstalledChips(ItemStack equipped) {
        List<NeuralChipType> installed = new ArrayList<>();
        for (NeuralChipType chip : NeuralInterfaceItem.getInstalledChipTypes(equipped)) {
            if (chip != null) {
                installed.add(chip);
            }
        }
        if (installed.isEmpty()) {
            return Component.translatable("command.neurolink.status.chips_none");
        }
        MutableComponent result = Component.empty();
        for (int i = 0; i < installed.size(); i++) {
            if (i > 0) {
                result.append(", ");
            }
            result.append(Component.translatable("item.neurolink." + installed.get(i).id()));
        }
        return result;
    }

    private static Component resolvePossessedMobName(MinecraftServer server, UUID mobUuid) {
        if (server != null && mobUuid != null) {
            for (ServerLevel sw : server.getAllLevels()) {
                Entity found = sw.getEntity(mobUuid);
                if (found != null) {
                    return found.getDisplayName();
                }
            }
            return Component.literal(mobUuid.toString());
        }
        return Component.translatable("command.neurolink.status.unknown_entity");
    }

    private static int executeDisconnect(CommandContext<CommandSourceStack> ctx, ServerPlayer target) {
        PlayerNeuralComponent comp = ModComponents.getPlayerNeural(target);
        if (!comp.isConsciousnessDetached() && comp.getBodyEntityUuid() == null) {
            ctx.getSource().sendSuccess(
                    () -> Component.translatable("command.neurolink.disconnect.not_projecting", target.getDisplayName()),
                    false
            );
            return 0;
        }
        if (comp.isStealthing()) {
            ConsciousnessStealthManager.stopStealth(target, false);
        } else {
            NeuralProjectionManager.disconnectProjection(target, false);
        }
        ctx.getSource().sendSuccess(
                () -> Component.translatable("command.neurolink.disconnect.success", target.getDisplayName()),
                true
        );
        return 1;
    }

    private static int executeCharge(CommandContext<CommandSourceStack> ctx, ServerPlayer target, int amount) {
        PlayerNeuralComponent comp = ModComponents.getPlayerNeural(target);
        ItemStack equipped = comp.getEquippedInterface();
        if (equipped.isEmpty() || !(equipped.getItem() instanceof NeuralInterfaceItem)) {
            ctx.getSource().sendFailure(Component.translatable("command.neurolink.charge.no_interface", target.getDisplayName()));
            return 0;
        }
        int maxEnergy = NeuralInterfaceItem.getMaxEnergy(equipped);
        int current = NeuralInterfaceItem.getEnergy(equipped);
        int requested = amount < 0 ? (maxEnergy - current) : amount;
        int transferred = NeuralInterfaceItem.chargeEnergy(equipped, requested);
        if (transferred <= 0) {
            ctx.getSource().sendSuccess(
                    () -> Component.translatable("command.neurolink.charge.already_full", target.getDisplayName(), current, maxEnergy),
                    false
            );
            return 0;
        }
        comp.sync();
        int updated = NeuralInterfaceItem.getEnergy(equipped);
        ctx.getSource().sendSuccess(
                () -> Component.translatable("command.neurolink.charge.success", target.getDisplayName(), transferred, updated, maxEnergy),
                true
        );
        return transferred;
    }
}
