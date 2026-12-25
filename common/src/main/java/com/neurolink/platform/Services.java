package com.neurolink.platform;

import java.util.ServiceLoader;

/**
 * Resolves platform-specific service implementations via Java {@link ServiceLoader}.
 */
public final class Services {
    public static final IPlatformHelper PLATFORM = load(IPlatformHelper.class);
    public static final INeuralDataHelper DATA = load(INeuralDataHelper.class);
    public static final INetworkHelper NETWORK = load(INetworkHelper.class);

    private Services() {
    }

    private static <T> T load(Class<T> clazz) {
        return ServiceLoader.load(clazz)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException(
                        "Failed to load NeuroLink platform service for " + clazz.getName()
                ));
    }
}
