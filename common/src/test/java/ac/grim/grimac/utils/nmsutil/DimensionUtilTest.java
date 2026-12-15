package ac.grim.grimac.utils.nmsutil;

import ac.grim.grimac.testsupport.MappingTestApi;
import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.PacketEventsAPI;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.world.attributes.EnvironmentAttributes;
import com.github.retrooper.packetevents.protocol.world.dimension.DimensionType;
import com.github.retrooper.packetevents.protocol.world.dimension.DimensionTypeBuilder;
import com.github.retrooper.packetevents.resources.ResourceLocation;
import com.github.retrooper.packetevents.util.mappings.TypesBuilderData;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DimensionUtilTest {
    private static final double NORMAL_LAVA = 0.0023333333333333335;
    private static final double FAST_LAVA = 0.007;
    private static PacketEventsAPI<?> previousApi;

    @BeforeAll
    static void setUpMappings() {
        previousApi = PacketEvents.getAPI();
        PacketEvents.setAPI(new MappingTestApi());
    }

    @AfterAll
    static void restoreApi() {
        PacketEvents.setAPI(previousApi);
    }

    private static DimensionType registered(String name, int id, boolean hot) {
        // A single protocol ID avoids loading the entire server registry in this unit test.
        TypesBuilderData data = new TypesBuilderData(new ResourceLocation(name), new int[]{id}) {
            @Override
            public int getId(ClientVersion version) {
                return id;
            }
        };
        return DimensionTypeBuilder.dimensionTypeBuilder()
                .setAttribute(EnvironmentAttributes.GAMEPLAY_FAST_LAVA, hot)
                .setAttribute(EnvironmentAttributes.GAMEPLAY_WATER_EVAPORATES, hot)
                .build(data);
    }

    @Test
    void missingDimensionKeepsBothFluidPathsRunningWithNormalCurrent() {
        assertEquals(NORMAL_LAVA, DimensionUtil.lavaPushScale(null, false));
        assertEquals(NORMAL_LAVA, DimensionUtil.lavaPushScale(null, true));
    }

    @Test
    void normalAndFastLavaArePreservedForKnownDimensions() {
        DimensionType normal = registered("normal", 0, false);
        DimensionType hot = registered("hot", 1, true);
        for (boolean modern : new boolean[]{false, true}) {
            assertEquals(NORMAL_LAVA, DimensionUtil.lavaPushScale(normal, modern));
            assertEquals(FAST_LAVA, DimensionUtil.lavaPushScale(hot, modern));
        }
    }

    @Test
    void modernLavaAttributeCanDifferFromLegacyUltraWarmFlag() {
        DimensionType custom = DimensionTypeBuilder.dimensionTypeBuilder()
                .setAttribute(EnvironmentAttributes.GAMEPLAY_FAST_LAVA, true)
                .setAttribute(EnvironmentAttributes.GAMEPLAY_WATER_EVAPORATES, false)
                .build(null);
        assertEquals(NORMAL_LAVA, DimensionUtil.lavaPushScale(custom, false));
        assertEquals(FAST_LAVA, DimensionUtil.lavaPushScale(custom, true));
    }

    @Test
    void inlineDimensionsUseDataRatherThanUnsupportedRegistryAccessors() {
        DimensionType first = DimensionTypeBuilder.dimensionTypeBuilder().build(null);
        DimensionType same = DimensionTypeBuilder.dimensionTypeBuilder().build(null);
        DimensionType other = DimensionTypeBuilder.dimensionTypeBuilder().setHeight(384).build(null);
        DimensionType hot = registered("hot", 1, true);
        assertFalse(first.isRegistered());
        assertFalse(DimensionUtil.legacyWorldChanged(first, same, ClientVersion.V_1_16_4));
        assertTrue(DimensionUtil.legacyWorldChanged(first, other, ClientVersion.V_1_16_4));
        assertTrue(DimensionUtil.legacyWorldChanged(hot, first, ClientVersion.V_1_16_4));
        assertTrue(DimensionUtil.legacyWorldChanged(first, hot, ClientVersion.V_1_16_4));
    }

    @Test
    void legacyWorldComparisonHandlesKnownAndMissingMetadata() {
        ClientVersion version = ClientVersion.V_1_16_4;
        DimensionType overworld = registered("overworld", 0, false);
        assertTrue(overworld.isRegistered());
        assertFalse(DimensionUtil.legacyWorldChanged(overworld, overworld, version));
        assertTrue(DimensionUtil.legacyWorldChanged(overworld, registered("overworld", 1, false), version));
        assertTrue(DimensionUtil.legacyWorldChanged(overworld, registered("custom", 0, false), version));
        assertTrue(DimensionUtil.legacyWorldChanged(overworld, null, version));
        assertTrue(DimensionUtil.legacyWorldChanged(null, overworld, version));
        assertFalse(DimensionUtil.legacyWorldChanged(null, null, version));
    }
}
