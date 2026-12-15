package ac.grim.grimac.utils.inventory;

/**
 * Coordinates for the player's direct inventory (the modern SET_PLAYER_INVENTORY packet,
 * and native Bukkit/Fabric inventory reads) versus Grim's backing storage.
 *
 * These are not inventory menu slot numbers: the menu has a crafting result before its inputs.
 */
public final class PlayerInventorySlots {
    private static final int ARMOR_START = 36;
    private static final int OFFHAND = 40;

    private PlayerInventorySlots() {}

    /**
     * Converts a direct player inventory slot to a backing storage slot, or -1 if invalid.
     */
    public static int toStorageSlot(int directSlot) {
        if (directSlot < 0) return -1;
        if (directSlot < Inventory.ITEMS_START) return directSlot + Inventory.HOTBAR_OFFSET;
        if (directSlot < ARMOR_START) return directSlot;
        if (directSlot < OFFHAND) return Inventory.SLOT_BOOTS - (directSlot - ARMOR_START);
        return directSlot == OFFHAND ? Inventory.SLOT_OFFHAND : -1;
    }

    /**
     * Converts a backing storage slot to a direct player inventory slot, or -1 if
     * it has no direct counterpart (crafting slots and unused/out-of-range storage).
     */
    public static int toDirectSlot(int storageSlot) {
        if (storageSlot >= Inventory.SLOT_HELMET && storageSlot <= Inventory.SLOT_BOOTS) {
            return ARMOR_START + (Inventory.SLOT_BOOTS - storageSlot);
        }
        if (storageSlot >= Inventory.ITEMS_START && storageSlot < Inventory.HOTBAR_OFFSET) {
            return storageSlot;
        }
        if (storageSlot >= Inventory.HOTBAR_OFFSET && storageSlot < Inventory.SLOT_OFFHAND) {
            return storageSlot - Inventory.HOTBAR_OFFSET;
        }
        return storageSlot == Inventory.SLOT_OFFHAND ? OFFHAND : -1;
    }
}
