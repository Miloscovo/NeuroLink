package com.neurolink.fabric.platform;

import com.neurolink.component.MobNeuralComponent;
import com.neurolink.component.PlayerNeuralComponent;
import com.neurolink.fabric.component.FabricComponents;
import com.neurolink.platform.INeuralDataHelper;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;

public final class FabricNeuralDataHelper implements INeuralDataHelper {
    @Override
    public PlayerNeuralComponent getPlayerNeural(Player player) {
        return FabricComponents.PLAYER_NEURAL.get(player).inner();
    }

    @Override
    public MobNeuralComponent getMobNeural(Mob mob) {
        return FabricComponents.MOB_NEURAL.get(mob).inner();
    }

    @Override
    public void syncPlayerNeural(Player player) {
        FabricComponents.PLAYER_NEURAL.sync(player);
    }

    @Override
    public void syncMobNeural(Mob mob) {
        FabricComponents.MOB_NEURAL.sync(mob);
    }
}
