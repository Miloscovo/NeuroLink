package com.neurolink.logic;

import com.mojang.authlib.GameProfile;
import com.neurolink.component.ModComponents;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.entity.NeuralBodyEntity;
import com.neurolink.item.NeuralInterfaceItem;
import com.neurolink.logic.VitalScanMath.EffectEntry;
import com.neurolink.logic.VitalScanMath.ScanPayload;
import com.neurolink.network.ModNetworking;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.camel.Camel;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.animal.horse.Llama;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.entity.npc.VillagerDataHolder;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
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
    private static final ResourceLocation DEFAULT_PROFESSION_ID = new ResourceLocation("minecraft", "none");

    private VitalScanManager() {
    }

    public static void handleScanRequest(ServerPlayer player, int targetEntityId) {
        if (player == null || !player.isAlive() || player.isSpectator() || targetEntityId < 0) {
            return;
        }
        PlayerNeuralComponent comp = ModComponents.getPlayerNeural(player);
        if (comp.isProjecting()) {
            return;
        }
        ItemStack equipped = comp.getEquippedInterface();
        if (equipped.isEmpty() || !(equipped.getItem() instanceof NeuralInterfaceItem)
                || NeuralInterfaceItem.getEnergy(equipped) <= 0) {
            return;
        }

        Entity rawTarget = player.level().getEntity(targetEntityId);
        if (!(rawTarget instanceof LivingEntity target)
                || !target.isAlive()
                || target.isSpectator()
                || target == player
                || target instanceof NeuralBodyEntity) {
            return;
        }

        Vec3 targetCenter = target.position().add(0.0, target.getBbHeight() * 0.5, 0.0);
        if (player.getEyePosition().distanceToSqr(targetCenter) > VitalScanMath.SERVER_RANGE_TOLERANCE * VitalScanMath.SERVER_RANGE_TOLERANCE) {
            return;
        }

        ScanPayload payload = collectTargetPayload(player.getServer(), target);
        ModNetworking.sendVitalScanResult(player, payload);
    }

    private static ScanPayload collectTargetPayload(MinecraftServer server, LivingEntity target) {
        boolean hasAtk = target.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE);
        float atk = hasAtk ? (float) target.getAttributeValue(Attributes.ATTACK_DAMAGE) : 0.0f;
        if (atk <= 0.0f || !Float.isFinite(atk)) {
            hasAtk = false;
            atk = 0.0f;
        }

        byte tameState = VitalScanMath.TAME_NONE;
        String ownerName = "";
        if (target instanceof TamableAnimal tameable) {
            if (tameable.isTame()) {
                tameState = VitalScanMath.TAME_TAMED;
                ownerName = resolveOwnerName(server, tameable.getOwnerUUID());
            } else {
                tameState = VitalScanMath.TAME_UNTAMED;
            }
        } else if (target instanceof AbstractHorse horse) {
            if (horse.isTamed()) {
                tameState = VitalScanMath.TAME_TAMED;
                ownerName = resolveOwnerName(server, horse.getOwnerUUID());
            } else {
                tameState = VitalScanMath.TAME_UNTAMED;
            }
        }

        boolean hasVillager = false;
        ResourceLocation professionId = DEFAULT_PROFESSION_ID;
        int villagerLevel = 0;
        if (target instanceof VillagerDataHolder container) {
            VillagerData data = container.getVillagerData();
            hasVillager = true;
            ResourceLocation resolved = BuiltInRegistries.VILLAGER_PROFESSION.getKey(data.getProfession());
            professionId = resolved != null ? resolved : DEFAULT_PROFESSION_ID;
            villagerLevel = data.getLevel();
        }

        boolean hasMountStats = false;
        float mountSpeed = 0.0f;
        float mountJump = 0.0f;
        if (target instanceof AbstractHorse horse
                && !(target instanceof Llama)
                && !(target instanceof Camel)) {
            hasMountStats = true;
            double speedAttr = horse.getAttributeValue(Attributes.MOVEMENT_SPEED);
            double jumpAttr = horse.getCustomJump();
            mountSpeed = (float) VitalScanMath.computeHorseSpeedBlocksPerSec(speedAttr);
            mountJump = (float) VitalScanMath.computeHorseJumpBlocks(jumpAttr);
        }

        List<MobEffectInstance> sortedEffects = new ArrayList<>(target.getActiveEffects());
        sortedEffects.sort(Comparator
                .comparing((MobEffectInstance e) -> !e.isInfiniteDuration())
                .thenComparing(Comparator.comparingInt(MobEffectInstance::getDuration).reversed()));

        List<EffectEntry> effectEntries = new ArrayList<>();
        for (MobEffectInstance inst : sortedEffects) {
            if (effectEntries.size() >= VitalScanMath.MAX_TRANSMITTED_EFFECTS) {
                break;
            }
            ResourceLocation effectId = BuiltInRegistries.MOB_EFFECT.getKey(inst.getEffect());
            if (effectId == null) {
                continue;
            }
            MobEffectCategory cat = inst.getEffect().getCategory();
            byte catCode = cat == MobEffectCategory.BENEFICIAL
                    ? VitalScanMath.EFFECT_CAT_BENEFICIAL
                    : (cat == MobEffectCategory.HARMFUL ? VitalScanMath.EFFECT_CAT_HARMFUL : VitalScanMath.EFFECT_CAT_NEUTRAL);
            effectEntries.add(new EffectEntry(
                    effectId,
                    inst.getAmplifier(),
                    inst.getDuration(),
                    inst.isInfiniteDuration(),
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
        ServerPlayer online = server.getPlayerList().getPlayer(ownerUuid);
        if (online != null) {
            return online.getName().getString();
        }
        if (server.getProfileCache() != null) {
            return server.getProfileCache().get(ownerUuid)
                    .map(GameProfile::getName)
                    .orElse("");
        }
        return "";
    }
}
