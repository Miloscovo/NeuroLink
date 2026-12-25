package com.neurolink.logic;

import com.neurolink.logic.ProjectileTrackingHudMath.CardPlacement;
import com.neurolink.logic.ProjectileTrackingHudMath.ProjectedPoint;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ProjectileTrackingHudMathTest {
    @Test
    void clipProjectionHandlesCenterBoundsAndBehindCamera() {
        ProjectedPoint center = ProjectileTrackingHudMath.projectClipToScreen(0.0f, 0.0f, 10.0f, 480, 270);
        assertTrue(center.visible());
        assertEquals(240.0f, center.screenX(), 1e-4f);
        assertEquals(135.0f, center.screenY(), 1e-4f);

        ProjectedPoint topRight = ProjectileTrackingHudMath.projectClipToScreen(5.0f, 5.0f, 5.0f, 480, 270);
        assertTrue(topRight.visible());
        assertEquals(480.0f, topRight.screenX(), 1e-4f);
        assertEquals(0.0f, topRight.screenY(), 1e-4f);

        assertFalse(ProjectileTrackingHudMath.projectClipToScreen(0.0f, 0.0f, 0.0f, 480, 270).visible());
        assertFalse(ProjectileTrackingHudMath.projectClipToScreen(0.0f, 0.0f, -4.0f, 480, 270).visible());
        assertFalse(ProjectileTrackingHudMath.projectClipToScreen(Float.NaN, 0.0f, 5.0f, 480, 270).visible());
    }

    @Test
    void placementDefaultsToUpperLeftAndFlipsCleanlyNearEdges() {
        // Middle of screen -> default upper-left (does not flip)
        CardPlacement center = ProjectileTrackingHudMath.computeCardPlacement(
                240.0f, 135.0f, 12.0f, 84, 36, 480, 270
        );
        assertFalse(center.flippedRight());
        assertFalse(center.flippedDown());
        assertTrue(center.cardX() + 84 <= 240);
        assertTrue(center.cardY() < 135);

        // Near top-left edge -> flips right and down while staying inside screen margins
        CardPlacement nearTopLeft = ProjectileTrackingHudMath.computeCardPlacement(
                20.0f, 12.0f, 10.0f, 84, 36, 480, 270
        );
        assertTrue(nearTopLeft.flippedRight());
        assertTrue(nearTopLeft.flippedDown());
        assertTrue(nearTopLeft.cardX() >= ProjectileTrackingHudMath.SCREEN_MARGIN);
        assertTrue(nearTopLeft.cardY() >= ProjectileTrackingHudMath.SCREEN_MARGIN);
        assertTrue(nearTopLeft.cardX() + 84 <= 480 - ProjectileTrackingHudMath.SCREEN_MARGIN);
        assertTrue(nearTopLeft.cardY() + 36 <= 270 - ProjectileTrackingHudMath.SCREEN_MARGIN);
    }
}
