package com.neurolink.client;

import com.neurolink.registry.ModDimensions;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundEvents;

/**
 * Tracks client-side Neural Dive Virtual Space state synchronized from the server.
 */
public final class ClientVirtualSpaceState {
    private static boolean inVirtualSpace = false;
    private static int slotIndex = -1;

    private ClientVirtualSpaceState() {
    }

    public static void onStatePacket(boolean nextInVirtualSpace, int nextSlotIndex) {
        boolean prev = isInVirtualSpace(MinecraftClient.getInstance());
        inVirtualSpace = nextInVirtualSpace;
        slotIndex = nextSlotIndex;

        MinecraftClient client = MinecraftClient.getInstance();
        if (nextInVirtualSpace && !prev) {
            ClientSpatialImprintHandler.clear();
            playSound(client, SoundEvents.BLOCK_BEACON_ACTIVATE, 1.35f, 0.45f);
        } else if (!nextInVirtualSpace && prev) {
            playSound(client, SoundEvents.BLOCK_BEACON_DEACTIVATE, 1.15f, 0.42f);
        }
    }

    public static boolean isInVirtualSpace(MinecraftClient client) {
        if (client != null && client.world != null
                && client.world.getRegistryKey().equals(ModDimensions.VIRTUAL_SPACE_WORLD)) {
            return true;
        }
        return inVirtualSpace;
    }

    public static int getSlotIndex() {
        return slotIndex;
    }

    public static void reset() {
        inVirtualSpace = false;
        slotIndex = -1;
    }

    private static void playSound(MinecraftClient client, net.minecraft.sound.SoundEvent sound, float pitch, float volume) {
        if (client != null && client.getSoundManager() != null) {
            client.getSoundManager().play(PositionedSoundInstance.master(sound, pitch, volume));
        }
    }
}
