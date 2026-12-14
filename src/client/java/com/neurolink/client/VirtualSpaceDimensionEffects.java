package com.neurolink.client;

import net.minecraft.client.render.DimensionEffects;
import net.minecraft.util.math.Vec3d;

/**
 * Custom dark sculk-cyan cyber sky and horizon fog effects for neurolink:virtual_space.
 */
public final class VirtualSpaceDimensionEffects extends DimensionEffects {
    public static final VirtualSpaceDimensionEffects INSTANCE = new VirtualSpaceDimensionEffects();
    public static final Vec3d CYBER_SKY_COLOR = new Vec3d(0.012, 0.032, 0.044);
    private static final Vec3d CYBER_FOG_COLOR = new Vec3d(0.016, 0.052, 0.068);

    private VirtualSpaceDimensionEffects() {
        super(Float.NaN, false, SkyType.NONE, false, false);
    }

    @Override
    public Vec3d adjustFogColor(Vec3d color, float sunHeight) {
        return CYBER_FOG_COLOR;
    }

    @Override
    public boolean useThickFog(int camX, int camY) {
        return false;
    }
}
