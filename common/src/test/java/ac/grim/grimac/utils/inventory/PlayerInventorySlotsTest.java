package ac.grim.grimac.utils.inventory;

import ac.grim.grimac.testsupport.MappingTestApi;
import ac.grim.grimac.utils.lists.CorrectingPlayerInventoryStorage;
import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.PacketEventsAPI;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayerInventorySlotsTest {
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

    @Test
    void allDirectSlotsUseTheCorrectStorageAndResyncCoordinates() {
        int[] storageSlots = {
                36, 37, 38, 39, 40, 41, 42, 43, 44, // hotbar
                9, 10, 11, 12, 13, 14, 15, 16, 17,
                18, 19, 20, 21, 22, 23, 24, 25, 26,
                27, 28, 29, 30, 31, 32, 33, 34, 35, // main inventory
                7, 6, 5, 4, // boots through helmet
                45 // offhand
        };
        Set<Integer> mappedStorage = new HashSet<>();
        for (int directSlot = 0; directSlot < storageSlots.length; directSlot++) {
            int storageSlot = PlayerInventorySlots.toStorageSlot(directSlot);
            assertEquals(storageSlots[directSlot], storageSlot, "direct slot " + directSlot);
            assertTrue(mappedStorage.add(storageSlot), "duplicate storage slot " + storageSlot);
            assertEquals(directSlot, PlayerInventorySlots.toDirectSlot(storageSlot));
            assertEquals(directSlot, CorrectingPlayerInventoryStorage.getBukkitSlot(storageSlot));
        }

        for (int storageSlot = 0; storageSlot < 46; storageSlot++) {
            if (!mappedStorage.contains(storageSlot)) {
                assertEquals(-1, PlayerInventorySlots.toDirectSlot(storageSlot), "unmapped storage " + storageSlot);
            }
        }
    }

    @Test
    void directArmorCoordinatesUseBackingStorageNotMenuIndexes() {
        Inventory inventory = new Inventory(null, new CorrectingPlayerInventoryStorage(null, 46));
        for (int directArmorSlot = 36; directArmorSlot < 40; directArmorSlot++) {
            int menuSlot = 44 - directArmorSlot;
            assertEquals(PlayerInventorySlots.toStorageSlot(directArmorSlot), inventory.getSlot(menuSlot).inventoryStorageSlot);
        }

        for (int craftMenuSlot = 0; craftMenuSlot <= 4; craftMenuSlot++) {
            int craftStorageSlot = inventory.getSlot(craftMenuSlot).inventoryStorageSlot;
            assertEquals(-1, PlayerInventorySlots.toDirectSlot(craftStorageSlot));
            for (int directSlot = 0; directSlot <= 40; directSlot++) {
                assertFalse(craftStorageSlot == PlayerInventorySlots.toStorageSlot(directSlot));
            }
        }
    }

    @Test
    void rejectsUnsupportedDirectAndStorageSlots() {
        for (int directSlot : new int[]{Integer.MIN_VALUE, -1, 41, 45, 46, Integer.MAX_VALUE}) {
            assertEquals(-1, PlayerInventorySlots.toStorageSlot(directSlot));
        }
        for (int storageSlot : new int[]{Integer.MIN_VALUE, -1, 0, 3, 8, 46, Integer.MAX_VALUE}) {
            assertEquals(-1, PlayerInventorySlots.toDirectSlot(storageSlot));
            assertEquals(-1, CorrectingPlayerInventoryStorage.getBukkitSlot(storageSlot));
        }
    }
}
