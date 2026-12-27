package com.sitakoauction.util;

import org.bukkit.inventory.ItemStack;

import java.util.Base64;

/**
 * 100% lossless Paper 1.20.1 ItemStack serializer preserving all NBT, PDC tags,
 * Slimefun IDs, SitakoItems stats, SitakoGenPawners spawner tags, custom enchants, and Shulker contents.
 */
public final class ItemSerializer {

    private ItemSerializer() {}

    public static String toBase64(ItemStack item) {
        if (item == null || item.getType().isAir()) {
            throw new IllegalArgumentException("Cannot serialize null or air ItemStack");
        }
        return Base64.getEncoder().encodeToString(item.serializeAsBytes());
    }

    public static ItemStack fromBase64(String base64) {
        if (base64 == null || base64.isBlank()) return null;
        try {
            byte[] raw = Base64.getDecoder().decode(base64);
            return ItemStack.deserializeBytes(raw);
        } catch (Throwable t) {
            return null;
        }
    }
}
