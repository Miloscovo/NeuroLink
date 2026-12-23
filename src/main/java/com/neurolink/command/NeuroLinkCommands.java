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
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.command.argument.EntityArgumentType;
import net.minecraft.entity.Entity;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;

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

    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> register(dispatcher));
    }

    private static void register(CommandDispatcher<ServerCommandSource> dispatcher) {
        dispatcher.register(CommandManager.literal("neurolink")
                .requires(source -> source.hasPermissionLevel(2))
                .then(CommandManager.literal("reload")
                        .executes(NeuroLinkCommands::executeReload))
                .then(CommandManager.literal("status")
                        .executes(ctx -> executeStatus(ctx, ctx.getSource().getPlayerOrThrow()))
                        .then(CommandManager.argument("target", EntityArgumentType.player())
                                .executes(ctx -> executeStatus(ctx, EntityArgumentType.getPlayer(ctx, "target")))))
                .then(CommandManager.literal("disconnect")
                        .then(CommandManager.argument("target", EntityArgumentType.player())
                                .executes(ctx -> executeDisconnect(ctx, EntityArgumentType.getPlayer(ctx, "target")))))
                .then(CommandManager.literal("charge")
                        .executes(ctx -> executeCharge(ctx, ctx.getSource().getPlayerOrThrow(), -1))
                        .then(CommandManager.argument("target", EntityArgumentType.player())
                                .executes(ctx -> executeCharge(ctx, EntityArgumentType.getPlayer(ctx, "target"), -1))
                                .then(CommandManager.argument("amount", IntegerArgumentType.integer(1))
                                        .executes(ctx -> executeCharge(
                                                ctx,
                                                EntityArgumentType.getPlayer(ctx, "target"),
                                                IntegerArgumentType.getInteger(ctx, "amount")
                                        ))))));
    }

    private static int executeReload(CommandContext<ServerCommandSource> ctx) {
        MinecraftServer server = ctx.getSource().getServer();
        NeuroLinkConfig reloaded = NeuroLinkConfigManager.loadLocal();
        ModNetworking.broadcastConfigSync(server, reloaded.toServerSyncSnapshot());
        ctx.getSource().sendFeedback(() -> Text.translatable("command.neurolink.reload.success"), true);
        return 1;
    }

    private static int executeStatus(CommandContext<ServerCommandSource> ctx, ServerPlayerEntity target) {
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(target);
        ItemStack equipped = comp.getEquippedInterface();
        int overloadPct = (int) Math.round(comp.getOverload());

        ctx.getSource().sendFeedback(
                () -> Text.translatable("command.neurolink.status.header", target.getDisplayName()),
                false
        );

        if (equipped.isEmpty() || !(equipped.getItem() instanceof NeuralInterfaceItem iface)) {
            ctx.getSource().sendFeedback(
                    () -> Text.translatable("command.neurolink.status.interface_none"),
                    false
            );
        } else {
            int energy = NeuralInterfaceItem.getEnergy(equipped);
            int maxEnergy = NeuralInterfaceItem.getMaxEnergy(equipped);
            ctx.getSource().sendFeedback(
                    () -> Text.translatable("command.neurolink.status.interface", iface.getTier(), energy, maxEnergy),
                    false
            );
            Text chipsText = formatInstalledChips(equipped);
            ctx.getSource().sendFeedback(
                    () -> Text.translatable("command.neurolink.status.chips", chipsText),
                    false
            );
        }

        ctx.getSource().sendFeedback(
                () -> Text.translatable("command.neurolink.status.overload", overloadPct),
                false
        );

        if (comp.isProjecting()) {
            Text mobName = resolvePossessedMobName(ctx.getSource().getServer(), comp.getPossessedEntityUuid());
            ctx.getSource().sendFeedback(
                    () -> Text.translatable("command.neurolink.status.projection_active", mobName),
                    false
            );
        } else if (comp.isStealthing()) {
            int remSec = Math.max(0, (comp.getStealthTicksRemaining() + 19) / 20);
            ctx.getSource().sendFeedback(
                    () -> Text.translatable("command.neurolink.status.stealth_active", remSec),
                    false
            );
        } else {
            ctx.getSource().sendFeedback(
                    () -> Text.translatable("command.neurolink.status.projection_inactive"),
                    false
            );
        }
        return 1;
    }

    private static Text formatInstalledChips(ItemStack equipped) {
        List<NeuralChipType> installed = new ArrayList<>();
        for (NeuralChipType chip : NeuralInterfaceItem.getInstalledChipTypes(equipped)) {
            if (chip != null) {
                installed.add(chip);
            }
        }
        if (installed.isEmpty()) {
            return Text.translatable("command.neurolink.status.chips_none");
        }
        MutableText result = Text.empty();
        for (int i = 0; i < installed.size(); i++) {
            if (i > 0) {
                result.append(", ");
            }
            result.append(Text.translatable("item.neurolink." + installed.get(i).id()));
        }
        return result;
    }

    private static Text resolvePossessedMobName(MinecraftServer server, UUID mobUuid) {
        if (server != null && mobUuid != null) {
            for (ServerWorld sw : server.getWorlds()) {
                Entity found = sw.getEntity(mobUuid);
                if (found != null) {
                    return found.getDisplayName();
                }
            }
            return Text.literal(mobUuid.toString());
        }
        return Text.translatable("command.neurolink.status.unknown_entity");
    }

    private static int executeDisconnect(CommandContext<ServerCommandSource> ctx, ServerPlayerEntity target) {
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(target);
        if (!comp.isConsciousnessDetached() && comp.getBodyEntityUuid() == null) {
            ctx.getSource().sendFeedback(
                    () -> Text.translatable("command.neurolink.disconnect.not_projecting", target.getDisplayName()),
                    false
            );
            return 0;
        }
        if (comp.isStealthing()) {
            ConsciousnessStealthManager.stopStealth(target, false);
        } else {
            NeuralProjectionManager.disconnectProjection(target, false);
        }
        ctx.getSource().sendFeedback(
                () -> Text.translatable("command.neurolink.disconnect.success", target.getDisplayName()),
                true
        );
        return 1;
    }

    private static int executeCharge(CommandContext<ServerCommandSource> ctx, ServerPlayerEntity target, int amount) {
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(target);
        ItemStack equipped = comp.getEquippedInterface();
        if (equipped.isEmpty() || !(equipped.getItem() instanceof NeuralInterfaceItem)) {
            ctx.getSource().sendError(Text.translatable("command.neurolink.charge.no_interface", target.getDisplayName()));
            return 0;
        }
        int maxEnergy = NeuralInterfaceItem.getMaxEnergy(equipped);
        int current = NeuralInterfaceItem.getEnergy(equipped);
        int requested = amount < 0 ? (maxEnergy - current) : amount;
        int transferred = NeuralInterfaceItem.chargeEnergy(equipped, requested);
        if (transferred <= 0) {
            ctx.getSource().sendFeedback(
                    () -> Text.translatable("command.neurolink.charge.already_full", target.getDisplayName(), current, maxEnergy),
                    false
            );
            return 0;
        }
        comp.sync();
        int updated = NeuralInterfaceItem.getEnergy(equipped);
        ctx.getSource().sendFeedback(
                () -> Text.translatable("command.neurolink.charge.success", target.getDisplayName(), transferred, updated, maxEnergy),
                true
        );
        return transferred;
    }
}
