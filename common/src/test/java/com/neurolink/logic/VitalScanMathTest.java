package com.neurolink.logic;

import com.neurolink.logic.VitalScanMath.EffectEntry;
import com.neurolink.logic.VitalScanMath.ScanPayload;
import com.neurolink.network.ModNetworking;
import io.netty.buffer.Unpooled;
import org.junit.jupiter.api.Test;

import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;

import static org.junit.jupiter.api.Assertions.*;

class VitalScanMathTest {
    @Test
    void horseSpeedAndJumpConversionsMatchVanillaPhysics() {
        assertEquals(0.0, VitalScanMath.computeHorseSpeedBlocksPerSec(0.0), 1e-6);
        assertEquals(0.0, VitalScanMath.computeHorseSpeedBlocksPerSec(-0.1), 1e-6);
        assertEquals(0.0, VitalScanMath.computeHorseJumpBlocks(0.0), 1e-6);
        assertEquals(0.0, VitalScanMath.computeHorseJumpBlocks(-0.2), 1e-6);

        // Vanilla horse min speed 0.1125 (~4.86 m/s) to max 0.3375 (~14.57 m/s)
        double minSpeed = VitalScanMath.computeHorseSpeedBlocksPerSec(0.1125);
        double maxSpeed = VitalScanMath.computeHorseSpeedBlocksPerSec(0.3375);
        assertEquals(4.86, minSpeed, 0.05);
        assertEquals(14.57, maxSpeed, 0.05);

        // Vanilla 1.20.1 horse jump: 0.4 (~1.15 blocks) to 1.0 (~5.92 blocks with travelControlled order)
        double minJump = VitalScanMath.computeHorseJumpBlocks(0.4);
        double maxJump = VitalScanMath.computeHorseJumpBlocks(1.0);
        assertTrue(minJump > 1.10 && minJump < 1.20, "Unexpected min jump: " + minJump);
        assertTrue(maxJump > 5.85 && maxJump < 6.00, "Unexpected max jump: " + maxJump);
    }

    @Test
    void effectDurationsAndAmplifiersFormatCleanly() {
        assertEquals("∞", VitalScanMath.formatEffectDuration(-1, true));
        assertEquals("∞", VitalScanMath.formatEffectDuration(200, true));
        assertEquals("1s", VitalScanMath.formatEffectDuration(1, false));
        assertEquals("15s", VitalScanMath.formatEffectDuration(300, false));
        assertEquals("1:00", VitalScanMath.formatEffectDuration(1200, false));
        assertEquals("2:05", VitalScanMath.formatEffectDuration(2500, false));

        assertEquals("", VitalScanMath.formatAmplifierSuffix(0));
        assertEquals(" II", VitalScanMath.formatAmplifierSuffix(1));
        assertEquals(" III", VitalScanMath.formatAmplifierSuffix(2));
        assertEquals(" IV", VitalScanMath.formatAmplifierSuffix(3));
        assertEquals(" X", VitalScanMath.formatAmplifierSuffix(9));
        assertEquals(" Lv.11", VitalScanMath.formatAmplifierSuffix(10));
    }

    @Test
    void vitalScanPayloadRoundTripsCleanlyAcrossPacketByteBuf() {
        ScanPayload expected = new ScanPayload(
                42,
                true,
                15.0f,
                VitalScanMath.TAME_TAMED,
                "Miloscovo",
                true,
                new ResourceLocation("minecraft", "librarian"),
                4,
                true,
                12.4f,
                3.8f,
                List.of(
                        new EffectEntry(new ResourceLocation("minecraft", "strength"), 1, 900, false, VitalScanMath.EFFECT_CAT_BENEFICIAL),
                        new EffectEntry(new ResourceLocation("minecraft", "poison"), 0, 120, false, VitalScanMath.EFFECT_CAT_HARMFUL),
                        new EffectEntry(new ResourceLocation("minecraft", "night_vision"), 0, -1, true, VitalScanMath.EFFECT_CAT_BENEFICIAL)
                )
        );

        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            ModNetworking.writeVitalScanPayload(buf, expected);
            ScanPayload decoded = ModNetworking.readVitalScanPayload(buf);
            assertEquals(expected, decoded);
            assertEquals(0, buf.readableBytes());
        } finally {
            buf.release();
        }
    }
}
