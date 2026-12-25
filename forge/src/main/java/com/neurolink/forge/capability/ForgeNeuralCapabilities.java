package com.neurolink.forge.capability;

import com.neurolink.NeuroLinkMod;
import com.neurolink.component.MobNeuralComponent;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.forge.network.ForgeNetwork;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameRules;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.CapabilityManager;
import net.minecraftforge.common.capabilities.CapabilityToken;
import net.minecraftforge.common.capabilities.ICapabilitySerializable;
import net.minecraftforge.common.capabilities.RegisterCapabilitiesEvent;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.event.AttachCapabilitiesEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Registers, attaches, clones, and syncs Forge Capabilities wrapping common neural components.
 */
public final class ForgeNeuralCapabilities {
    public static final Capability<PlayerNeuralComponent> PLAYER_NEURAL = CapabilityManager.get(new CapabilityToken<>() {
    });
    public static final Capability<MobNeuralComponent> MOB_NEURAL = CapabilityManager.get(new CapabilityToken<>() {
    });

    private static final ResourceLocation PLAYER_KEY = new ResourceLocation(NeuroLinkMod.MOD_ID, "player_neural");
    private static final ResourceLocation MOB_KEY = new ResourceLocation(NeuroLinkMod.MOD_ID, "mob_neural");

    private ForgeNeuralCapabilities() {
    }

    public static void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.register(PlayerNeuralComponent.class);
        event.register(MobNeuralComponent.class);
    }

    public static void attachCapabilities(AttachCapabilitiesEvent<Entity> event) {
        Entity entity = event.getObject();
        if (entity instanceof Player player) {
            PlayerProvider provider = new PlayerProvider(player);
            event.addCapability(PLAYER_KEY, provider);
            event.addListener(provider::invalidate);
        } else if (entity instanceof Mob mob) {
            MobProvider provider = new MobProvider(mob);
            event.addCapability(MOB_KEY, provider);
            event.addListener(provider::invalidate);
        }
    }

    public static PlayerNeuralComponent getPlayerNeural(Player player) {
        return player.getCapability(PLAYER_NEURAL)
                .orElseGet(() -> new PlayerNeuralComponent(player));
    }

    public static MobNeuralComponent getMobNeural(Mob mob) {
        return mob.getCapability(MOB_NEURAL)
                .orElseGet(() -> new MobNeuralComponent(mob));
    }

    public static void onPlayerClone(PlayerEvent.Clone event) {
        event.getOriginal().reviveCaps();
        try {
            boolean keepInventory = event.getEntity().level().getGameRules().getBoolean(GameRules.RULE_KEEPINVENTORY);
            PlayerNeuralComponent original = getPlayerNeural(event.getOriginal());
            PlayerNeuralComponent copy = getPlayerNeural(event.getEntity());
            copy.copyFromRespawn(original, !event.isWasDeath(), keepInventory);
        } finally {
            event.getOriginal().invalidateCaps();
        }
    }

    public static void onStartTracking(PlayerEvent.StartTracking event) {
        if (!(event.getEntity() instanceof ServerPlayer tracker)) {
            return;
        }
        Entity target = event.getTarget();
        if (target instanceof ServerPlayer targetPlayer) {
            ForgeNetwork.sendPlayerNeuralTo(targetPlayer, tracker, false);
        } else if (target instanceof Mob mob && getMobNeural(mob).isControlledByPlayer()) {
            ForgeNetwork.sendMobNeuralTo(mob, tracker);
        }
    }

    private static final class PlayerProvider implements ICapabilitySerializable<CompoundTag> {
        private final PlayerNeuralComponent component;
        private final LazyOptional<PlayerNeuralComponent> optional;

        private PlayerProvider(Player player) {
            this.component = new PlayerNeuralComponent(player);
            this.optional = LazyOptional.of(() -> component);
        }

        void invalidate() {
            optional.invalidate();
        }

        @Override
        public @NotNull <T> LazyOptional<T> getCapability(@NotNull Capability<T> cap, @Nullable Direction side) {
            return PLAYER_NEURAL.orEmpty(cap, optional);
        }

        @Override
        public CompoundTag serializeNBT() {
            CompoundTag tag = new CompoundTag();
            component.writeToNbt(tag);
            return tag;
        }

        @Override
        public void deserializeNBT(CompoundTag nbt) {
            if (nbt != null) {
                component.readFromNbt(nbt);
            }
        }
    }

    private static final class MobProvider implements ICapabilitySerializable<CompoundTag> {
        private final MobNeuralComponent component;
        private final LazyOptional<MobNeuralComponent> optional;

        private MobProvider(Mob mob) {
            this.component = new MobNeuralComponent(mob);
            this.optional = LazyOptional.of(() -> component);
        }

        void invalidate() {
            optional.invalidate();
        }

        @Override
        public @NotNull <T> LazyOptional<T> getCapability(@NotNull Capability<T> cap, @Nullable Direction side) {
            return MOB_NEURAL.orEmpty(cap, optional);
        }

        @Override
        public CompoundTag serializeNBT() {
            CompoundTag tag = new CompoundTag();
            component.writeToNbt(tag);
            return tag;
        }

        @Override
        public void deserializeNBT(CompoundTag nbt) {
            if (nbt != null) {
                component.readFromNbt(nbt);
            }
        }
    }
}
