package ac.grim.grimac;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GrimExternalAPITest {
    @Test
    void unavailableGlobalTpsIsNotRenderedAsANumber() {
        assertEquals("N/A", GrimExternalAPI.formatTPS(Double.NaN));
        assertEquals("N/A", GrimExternalAPI.formatTPS(Double.POSITIVE_INFINITY));
        assertEquals("N/A", GrimExternalAPI.formatTPS(Double.NEGATIVE_INFINITY));
    }

    @Test
    void measuredTpsRetainsTheExistingTwoDecimalFormat() {
        for (double tps : new double[]{0, 19.876, 20}) {
            assertEquals(String.format("%.2f", tps), GrimExternalAPI.formatTPS(tps));
        }
    }
}
