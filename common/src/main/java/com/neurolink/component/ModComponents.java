package com.neurolink.component;

import com.neurolink.platform.Services;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;

/**
 * Platform-neutral facade over Cardinal Components API (Fabric) and Forge Capabilities (Forge).
 */
public final class ModComponents {
    private ModComponents() {
    }

    public static PlayerNeuralComponent getPlayerNeural(Player player) {
        return Services.DATA.getPlayerNeural(player);
    }

    public static MobNeuralComponent getMobNeural(Mob mob) {
        return Services.DATA.getMobNeural(mob);
    }

    public static void syncPlayerNeural(Player player) {
        Services.DATA.syncPlayerNeural(player);
    }

    public static void syncMobNeural(Mob mob) {
        Services.DATA.syncMobNeural(mob);
    }
}
