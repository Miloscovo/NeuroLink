package com.neurolink.forge.platform;

import com.neurolink.component.MobNeuralComponent;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.forge.capability.ForgeNeuralCapabilities;
import com.neurolink.forge.network.ForgeNetwork;
import com.neurolink.platform.INeuralDataHelper;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;

public final class ForgeNeuralDataHelper implements INeuralDataHelper {
    @Override
    public PlayerNeuralComponent getPlayerNeural(Player player) {
        return ForgeNeuralCapabilities.getPlayerNeural(player);
    }

    @Override
    public MobNeuralComponent getMobNeural(Mob mob) {
        return ForgeNeuralCapabilities.getMobNeural(mob);
    }

    @Override
    public void syncPlayerNeural(Player player) {
        ForgeNetwork.syncPlayerNeural(player);
    }

    @Override
    public void syncMobNeural(Mob mob) {
        ForgeNetwork.syncMobNeural(mob);
    }
}
