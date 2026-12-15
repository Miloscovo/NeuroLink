package com.neurolink.client;

import com.neurolink.registry.ModDimensions;
import net.minecraft.client.MinecraftClient;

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

        if (nextInVirtualSpace && !prev) {
            ClientSpatialImprintHandler.clear();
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
}
