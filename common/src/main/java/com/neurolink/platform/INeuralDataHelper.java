package com.neurolink.platform;

import com.neurolink.component.MobNeuralComponent;
import com.neurolink.component.PlayerNeuralComponent;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;

/**
 * Minimal platform SPI bridging pure common neural data components with
 * Cardinal Components API (Fabric) and Forge Capabilities (Forge).
 */
public interface INeuralDataHelper {
    PlayerNeuralComponent getPlayerNeural(Player player);

    MobNeuralComponent getMobNeural(Mob mob);

    void syncPlayerNeural(Player player);

    void syncMobNeural(Mob mob);
}
