package com.neurolink.client;

import com.neurolink.logic.VirtualSpaceInteractionRules.BuildBounds;
import com.neurolink.registry.ModDimensions;
import net.minecraft.client.MinecraftClient;

/**
 * Tracks client-side Neural Dive Virtual Space state and active reproduction bounds synchronized from the server.
 */
public final class ClientVirtualSpaceState {
    private static boolean inVirtualSpace = false;
    private static int slotIndex = -1;
    private static BuildBounds activeBuildBounds = null;

    private ClientVirtualSpaceState() {
    }

    public static void onStatePacket(boolean nextInVirtualSpace, int nextSlotIndex) {
        boolean prev = isInVirtualSpace(MinecraftClient.getInstance());
        inVirtualSpace = nextInVirtualSpace;
        slotIndex = nextSlotIndex;

        if (nextInVirtualSpace && !prev) {
            ClientSpatialImprintHandler.clear();
        } else if (!nextInVirtualSpace) {
            activeBuildBounds = null;
            ClientSpatialImprintHandler.cancelResizeMode();
            ClientAiBuildState.reset();
        }
    }

    public static void onBuildBoundsPacket(boolean present, BuildBounds bounds) {
        activeBuildBounds = present ? bounds : null;
        if (!present) {
            ClientSpatialImprintHandler.cancelResizeMode();
        }
    }

    public static BuildBounds getActiveBuildBounds() {
        return activeBuildBounds;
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
        activeBuildBounds = null;
        ClientSpatialImprintHandler.cancelResizeMode();
        ClientAiBuildState.reset();
    }
}
