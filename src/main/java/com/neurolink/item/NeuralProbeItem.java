package com.neurolink.item;

import com.neurolink.component.MobNeuralComponent;
import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.logic.BoundMobEntry;
import com.neurolink.logic.NeuralChipType;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.passive.AllayEntity;
import net.minecraft.entity.passive.IronGolemEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.TypedActionResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.List;
import java.util.UUID;

/**
 * Neural Probe tool used to implant neural nodes into Allays, Iron Golems, and weakened Creepers,
 * and to cycle between up to 3 bound entities via Sneak + Right-Click.
 */
public class NeuralProbeItem extends Item {
    public NeuralProbeItem(Settings settings) {
        super(settings.maxCount(1));
    }

    @Override
    public TypedActionResult<ItemStack> use(World world, PlayerEntity user, Hand hand) {
        ItemStack stack = user.getStackInHand(hand);
        if (!user.isSneaking()) {
            return TypedActionResult.pass(stack);
        }
        if (!world.isClient && user instanceof ServerPlayerEntity serverPlayer) {
            cycleSelectedTarget(serverPlayer);
        }
        return TypedActionResult.success(stack, world.isClient);
    }

    @Override
    public ActionResult useOnEntity(ItemStack stack, PlayerEntity user, LivingEntity entity, Hand hand) {
        if (user.getWorld().isClient) {
            return ActionResult.SUCCESS;
        }
        if (!(user instanceof ServerPlayerEntity serverPlayer)) {
            return ActionResult.PASS;
        }
        if (user.isSneaking()) {
            cycleSelectedTarget(serverPlayer);
            return ActionResult.SUCCESS;
        }
        if (!(entity instanceof MobEntity mob)) {
            serverPlayer.sendMessage(Text.translatable("message.neurolink.probe_invalid_target"), true);
            return ActionResult.FAIL;
        }

        PlayerNeuralComponent playerComp = ModComponents.PLAYER_NEURAL.get(serverPlayer);
        ItemStack equipped = playerComp.getEquippedInterface();
        if (equipped.isEmpty() || !(equipped.getItem() instanceof NeuralInterfaceItem iface) || !iface.supportsProjection()) {
            serverPlayer.sendMessage(Text.translatable("message.neurolink.probe_need_t2"), true);
            return ActionResult.FAIL;
        }

        NeuralChipType requiredChip = requiredChipForMob(mob);
        if (requiredChip == null) {
            serverPlayer.sendMessage(Text.translatable("message.neurolink.probe_unsupported_mob"), true);
            return ActionResult.FAIL;
        }
        if (requiredChip.tier() > iface.getTier()) {
            serverPlayer.sendMessage(Text.translatable("message.neurolink.need_chip_tier", requiredChip.tier()), true);
            return ActionResult.FAIL;
        }
        if (!NeuralInterfaceItem.hasChip(equipped, requiredChip)) {
            serverPlayer.sendMessage(Text.translatable("message.neurolink.probe_missing_chip",
                    Text.translatable("item.neurolink." + requiredChip.id())), true);
            return ActionResult.FAIL;
        }

        MobNeuralComponent mobComp = ModComponents.MOB_NEURAL.get(mob);
        if (mobComp.isImplanted() && mobComp.getOwnerUuid() != null && !mobComp.getOwnerUuid().equals(serverPlayer.getUuid())) {
            serverPlayer.sendMessage(Text.translatable("message.neurolink.probe_owned_by_other"), true);
            return ActionResult.FAIL;
        }

        if (mob instanceof CreeperEntity creeper && !canImplantCreeper(creeper)) {
            serverPlayer.sendMessage(Text.translatable("message.neurolink.probe_creeper_condition"), true);
            return ActionResult.FAIL;
        }

        boolean alreadyOwned = mobComp.isImplanted() && serverPlayer.getUuid().equals(mobComp.getOwnerUuid());
        BoundMobEntry entry = new BoundMobEntry(
                mob.getUuid(),
                Registries.ENTITY_TYPE.getId(mob.getType()),
                mob.getDisplayName().getString(),
                mob.getWorld().getRegistryKey().getValue(),
                mob.getBlockPos()
        );

        UUID evicted = playerComp.bindOrSelectMob(entry);
        if (evicted != null && serverPlayer.getServer() != null) {
            for (ServerWorld sw : serverPlayer.getServer().getWorlds()) {
                Entity old = sw.getEntity(evicted);
                if (old instanceof MobEntity oldMob) {
                    ModComponents.MOB_NEURAL.get(oldMob).clearImplant();
                    break;
                }
            }
        }

        if (!alreadyOwned) {
            mobComp.implant(serverPlayer.getUuid());
            if (mob.getWorld() instanceof ServerWorld sw) {
                sw.spawnParticles(ParticleTypes.SCULK_SOUL, mob.getX(), mob.getBodyY(0.6), mob.getZ(),
                        12, 0.35, 0.35, 0.35, 0.02);
                sw.playSound(null, mob.getBlockPos(), SoundEvents.BLOCK_SCULK_SENSOR_CLICKING,
                        SoundCategory.PLAYERS, 0.9f, 1.3f);
            }
            serverPlayer.sendMessage(Text.translatable("message.neurolink.probe_implanted", mob.getDisplayName()), true);
        } else {
            BlockPos pos = mob.getBlockPos();
            serverPlayer.sendMessage(Text.translatable("message.neurolink.probe_selected",
                    mob.getDisplayName(), pos.getX(), pos.getY(), pos.getZ()), true);
        }
        return ActionResult.SUCCESS;
    }

    public static void cycleSelectedTarget(ServerPlayerEntity player) {
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        pruneConfirmedDeadMobs(player, comp);
        BoundMobEntry next = comp.cycleSelectedMob();
        if (next == null) {
            player.sendMessage(Text.translatable("message.neurolink.probe_no_bound"), true);
            return;
        }
        BlockPos pos = next.getLastKnownPos();
        if (player.getServer() != null) {
            for (ServerWorld sw : player.getServer().getWorlds()) {
                if (sw.getRegistryKey().getValue().equals(next.getDimensionId())) {
                    Entity live = sw.getEntity(next.getMobUuid());
                    if (live != null) {
                        pos = live.getBlockPos();
                        next.setLastKnownPos(pos);
                        next.setDisplayName(live.getDisplayName().getString());
                        comp.sync();
                    }
                    break;
                }
            }
        }
        player.sendMessage(Text.translatable("message.neurolink.probe_selected",
                next.getDisplayName(), pos.getX(), pos.getY(), pos.getZ()), true);
    }

    private static void pruneConfirmedDeadMobs(ServerPlayerEntity player, PlayerNeuralComponent comp) {
        if (player.getServer() == null) {
            return;
        }
        for (BoundMobEntry entry : List.copyOf(comp.getBoundMobs())) {
            for (ServerWorld sw : player.getServer().getWorlds()) {
                if (sw.getRegistryKey().getValue().equals(entry.getDimensionId())) {
                    Entity live = sw.getEntity(entry.getMobUuid());
                    if (live != null && !live.isAlive()) {
                        comp.removeBoundMob(entry.getMobUuid());
                    }
                    break;
                }
            }
        }
    }

    public static NeuralChipType requiredChipForMob(MobEntity mob) {
        if (mob instanceof AllayEntity) {
            return NeuralChipType.LIGHT_LINK;
        }
        if (mob instanceof IronGolemEntity || mob instanceof CreeperEntity) {
            return NeuralChipType.ASSAULT_HIJACK;
        }
        return null;
    }

    public static boolean canImplantCreeper(CreeperEntity creeper) {
        return creeper.getHealth() <= creeper.getMaxHealth() * 0.5f
                || creeper.hasStatusEffect(StatusEffects.WEAKNESS)
                || creeper.hasStatusEffect(StatusEffects.SLOWNESS);
    }
}
