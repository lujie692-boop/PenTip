package cn.bijian.assistant;

import org.junit.Test;
import static org.junit.Assert.*;

public class CoreTest {
    @Test public void overlayClampsAtAllScreenEdges() {
        assertEquals(0, OverlayGeometry.clamp(-100, 52, 800));
        assertEquals(748, OverlayGeometry.clamp(900, 52, 800));
        assertEquals(240, OverlayGeometry.clamp(240, 52, 800));
        assertEquals(0, OverlayGeometry.clamp(30, 1000, 800));
    }
    @Test public void overlayRemainsBoundedOnSmallAndLargeDisplays() {
        assertEquals(280, OverlayGeometry.panelWidth(800, 1));
        assertEquals(216, OverlayGeometry.panelWidth(240, 1));
        assertEquals(104, OverlayGeometry.bubbleSize(1600, 2560, 2));
        assertEquals(40, OverlayGeometry.bubbleSize(40, 800, 2));
    }
    @Test public void unknownSizeIsNotSilentlyRejected() {
        assertEquals(TouchFilter.Decision.UNKNOWN, TouchFilter.decide(0, 32, 1, false, true));
        assertEquals(TouchFilter.Decision.UNKNOWN, TouchFilter.decide(Float.NaN, 32, 1, false, true));
    }
    @Test public void penPalmAndSensitivityBehaveAsExpected() {
        assertEquals(TouchFilter.Decision.ACCEPT, TouchFilter.decide(8, 32, 1, false, true));
        assertEquals(TouchFilter.Decision.REJECT, TouchFilter.decide(60, 32, 1, false, true));
        assertEquals(TouchFilter.Decision.ACCEPT, TouchFilter.decide(35, 32, 0, false, true));
        assertEquals(TouchFilter.Decision.REJECT, TouchFilter.decide(28, 32, 2, false, true));
        assertEquals(TouchFilter.Decision.ACCEPT, TouchFilter.decide(60, 32, 1, true, true));
        assertEquals(TouchFilter.Decision.ACCEPT, TouchFilter.decide(60, 32, 1, false, false));
    }
}