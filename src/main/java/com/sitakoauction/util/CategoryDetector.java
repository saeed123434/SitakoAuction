package com.sitakoauction.util;

import com.sitakoauction.model.AuctionCategory;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;

import java.util.Locale;

/**
 * Auto-classifies any vanilla, Slimefun4, SitakoItems, SitakoSpecialItems, or SitakoGenPawners item
 * into the right Auction House category tab.
 */
public final class CategoryDetector {

    private CategoryDetector() {}

    public static AuctionCategory detect(ItemStack item) {
        if (item == null || item.getType().isAir()) return AuctionCategory.MISC;
        Material mat = item.getType();
        String name = mat.name();

        if (mat == Material.SPAWNER || name.endsWith("_SPAWN_EGG")) {
            return AuctionCategory.SPAWNERS;
        }

        // Detect Slimefun / SitakoItems / SitakoSpecialItems / custom PDC plugins
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            PersistentDataContainer pdc = meta.getPersistentDataContainer();
            for (NamespacedKey key : pdc.getKeys()) {
                String ns = key.getNamespace().toLowerCase(Locale.ROOT);
                String k = key.getKey().toLowerCase(Locale.ROOT);
                if (ns.contains("slimefun") || k.contains("slimefun")
                        || ns.contains("sitakoitems") || ns.contains("sitakospecial")
                        || ns.contains("sitakogenpawners") || k.contains("spawner_type")) {
                    if (k.contains("spawner")) return AuctionCategory.SPAWNERS;
                    return AuctionCategory.CUSTOM_SLIMEFUN;
                }
            }
        }

        return detectByMaterialName(name, mat.isBlock());
    }

    /**
     * Pure unit-testable classifier by Material name + block flag.
     */
    public static AuctionCategory detectByMaterialName(String matName, boolean isBlock) {
        if (matName == null) return AuctionCategory.MISC;
        String n = matName.toUpperCase(Locale.ROOT);
        if (n.equals("SPAWNER") || n.endsWith("_SPAWN_EGG")) return AuctionCategory.SPAWNERS;
        if (n.endsWith("_SWORD") || n.endsWith("_AXE") || n.endsWith("_PICKAXE") || n.endsWith("_SHOVEL")
                || n.endsWith("_HOE") || n.equals("BOW") || n.equals("CROSSBOW") || n.equals("TRIDENT")
                || n.equals("SHIELD") || n.equals("FISHING_ROD") || n.equals("SHEARS")) {
            return AuctionCategory.WEAPONS_TOOLS;
        }
        if (n.endsWith("_HELMET") || n.endsWith("_CHESTPLATE") || n.endsWith("_LEGGINGS")
                || n.endsWith("_BOOTS") || n.equals("ELYTRA") || n.equals("TURTLE_HELMET")) {
            return AuctionCategory.ARMOR;
        }
        if (n.equals("ENCHANTED_BOOK") || n.contains("POTION") || n.equals("EXPERIENCE_BOTTLE")
                || n.equals("TIPPED_ARROW") || n.equals("TOTEM_OF_UNDYING") || n.equals("GOLDEN_APPLE")
                || n.equals("ENCHANTED_GOLDEN_APPLE")) {
            return AuctionCategory.BOOKS_POTIONS;
        }
        if (n.endsWith("_SHULKER_BOX") || n.equals("SHULKER_BOX") || n.equals("BEACON")
                || n.equals("NETHER_STAR") || n.equals("ELYTRA") || n.equals("SADDLE")
                || n.equals("NAME_TAG") || n.equals("ENDER_CHEST")) {
            return AuctionCategory.MISC;
        }
        if (n.endsWith("_ORE") || n.endsWith("_INGOT") || n.endsWith("_BLOCK") || n.equals("DIAMOND")
                || n.equals("EMERALD") || n.equals("ANCIENT_DEBRIS") || n.equals("NETHERITE_SCRAP")
                || n.equals("COAL") || n.equals("QUARTZ") || n.equals("AMETHYST_SHARD") || isBlock) {
            return AuctionCategory.BLOCKS_ORES;
        }
        return AuctionCategory.MISC;
    }
}
