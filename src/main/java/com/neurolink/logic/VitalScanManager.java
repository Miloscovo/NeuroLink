package com.neurolink.logic;

import com.mojang.authlib.GameProfile;
import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.entity.NeuralBodyEntity;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.logic.VitalScanMath.EffectEntry;
import com.neurolink.logic.VitalScanMath.ScanPayload;
import com.neurolink.network.ModNetworking;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.effect.StatusEffectCategory;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.passive.AbstractHorseEntity;
import net.minecraft.entity.passive.CamelEntity;
import net.minecraft.entity.passive.LlamaEntity;
import net.minecraft.entity.passive.TameableEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;
import net.minecraft.village.VillagerData;
import net.minecraft.village.VillagerDataContainer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Collects authoritative server-side Vital Scan telemetry (attack damage, status effects,
 * tame ownership, villager profession/level, and mount speed/jump stats) and dispatches it
 * to the scanning player.
 */
public final class VitalScanManager {
    private static final Identifier DEFAULT_PROFESSION_ID = new Identifier("minecraft", "none");

    private VitalScanManager() {
    }

    public static void handleScanRequest(ServerPlayerEntity player, int targetEntityId) {
        if (player == null || !player.isAlive() || player.isSpectator() || targetEntityId < 0) {
            return;
        }
        PlayerNeuralComponent comp = ModComponents.PLAYER_NEURAL.get(player);
        if (comp.isConsciousnessDetached()) {
            return;
        }
        ItemStack equipped = comp.getEquippedInterface();
        if (equipped.isEmpty() || !(equipped.getItem() instanceof NeuralInterfaceItem)
                || NeuralInterfaceItem.getEnergy(equipped) <= 0) {
            return;
        }

        Entity rawTarget = player.getWorld().getEntityById(targetEntityId);
        if (!(rawTarget instanceof LivingEntity target)
                || !target.isAlive()
                || target.isSpectator()
                || target == player
                || target instanceof NeuralBodyEntity) {
            return;
        }

        Vec3d targetCenter = target.getPos().add(0.0, target.getHeight() * 0.5, 0.0);
        if (player.getEyePos().squaredDistanceTo(targetCenter) > VitalScanMath.SERVER_RANGE_TOLERANCE * VitalScanMath.SERVER_RANGE_TOLERANCE) {
            return;
        }

        ScanPayload payload = collectTargetPayload(player.getServer(), target);
        ModNetworking.sendVitalScanResult(player, payload);
    }

    private static ScanPayload collectTargetPayload(MinecraftServer server, LivingEntity target) {
        boolean hasAtk = target.getAttributes().hasAttribute(EntityAttributes.GENERIC_ATTACK_DAMAGE);
        float atk = hasAtk ? (float) target.getAttributeValue(EntityAttributes.GENERIC_ATTACK_DAMAGE) : 0.0f;
        if (atk <= 0.0f || !Float.isFinite(atk)) {
            hasAtk = false;
            atk = 0.0f;
        }

        byte tameState = VitalScanMath.TAME_NONE;
        String ownerName = "";
        if (target instanceof TameableEntity tameable) {
            if (tameable.isTamed()) {
                tameState = VitalScanMath.TAME_TAMED;
                ownerName = resolveOwnerName(server, tameable.getOwnerUuid());
            } else {
                tameState = VitalScanMath.TAME_UNTAMED;
            }
        } else if (target instanceof AbstractHorseEntity horse) {
            if (horse.isTame()) {
                tameState = VitalScanMath.TAME_TAMED;
                ownerName = resolveOwnerName(server, horse.getOwnerUuid());
            } else {
                tameState = VitalScanMath.TAME_UNTAMED;
            }
        }

        boolean hasVillager = false;
        Identifier professionId = DEFAULT_PROFESSION_ID;
        int villagerLevel = 0;
        if (target instanceof VillagerDataContainer container) {
            VillagerData data = container.getVillagerData();
            hasVillager = true;
            Identifier resolved = Registries.VILLAGER_PROFESSION.getId(data.getProfession());
            professionId = resolved != null ? resolved : DEFAULT_PROFESSION_ID;
            villagerLevel = data.getLevel();
        }

        boolean hasMountStats = false;
        float mountSpeed = 0.0f;
        float mountJump = 0.0f;
        if (target instanceof AbstractHorseEntity horse
                && !(target instanceof LlamaEntity)
                && !(target instanceof CamelEntity)) {
            hasMountStats = true;
            double speedAttr = horse.getAttributeValue(EntityAttributes.GENERIC_MOVEMENT_SPEED);
            double jumpAttr = horse.getJumpStrength();
            mountSpeed = (float) VitalScanMath.computeHorseSpeedBlocksPerSec(speedAttr);
            mountJump = (float) VitalScanMath.computeHorseJumpBlocks(jumpAttr);
        }

        List<StatusEffectInstance> sortedEffects = new ArrayList<>(target.getStatusEffects());
        sortedEffects.sort(Comparator
                .comparing((StatusEffectInstance e) -> !e.isInfinite())
                .thenComparing(Comparator.comparingInt(StatusEffectInstance::getDuration).reversed()));

        List<EffectEntry> effectEntries = new ArrayList<>();
        for (StatusEffectInstance inst : sortedEffects) {
            if (effectEntries.size() >= VitalScanMath.MAX_TRANSMITTED_EFFECTS) {
                break;
            }
            Identifier effectId = Registries.STATUS_EFFECT.getId(inst.getEffectType());
            if (effectId == null) {
                continue;
            }
            StatusEffectCategory cat = inst.getEffectType().getCategory();
            byte catCode = cat == StatusEffectCategory.BENEFICIAL
                    ? VitalScanMath.EFFECT_CAT_BENEFICIAL
                    : (cat == StatusEffectCategory.HARMFUL ? VitalScanMath.EFFECT_CAT_HARMFUL : VitalScanMath.EFFECT_CAT_NEUTRAL);
            effectEntries.add(new EffectEntry(
                    effectId,
                    inst.getAmplifier(),
                    inst.getDuration(),
                    inst.isInfinite(),
                    catCode
            ));
        }

        return new ScanPayload(
                target.getId(),
                hasAtk,
                atk,
                tameState,
                ownerName,
                hasVillager,
                professionId,
                villagerLevel,
                hasMountStats,
                mountSpeed,
                mountJump,
                effectEntries
        );
    }

    private static String resolveOwnerName(MinecraftServer server, UUID ownerUuid) {
        if (ownerUuid == null || server == null) {
            return "";
        }
        ServerPlayerEntity online = server.getPlayerManager().getPlayer(ownerUuid);
        if (online != null) {
            return online.getName().getString();
        }
        if (server.getUserCache() != null) {
            return server.getUserCache().getByUuid(ownerUuid)
                    .map(GameProfile::getName)
                    .orElse("");
        }
        return "";
    }
}
