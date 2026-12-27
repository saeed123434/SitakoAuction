package com.sitakoauction.model;

import org.bukkit.Material;

public enum AuctionCategory {
    ALL("All Items", Material.NETHER_STAR, "<gradient:#00FF5A:#FFD700>✦ ALL ITEMS</gradient>"),
    WEAPONS_TOOLS("Weapons & Tools", Material.NETHERITE_SWORD, "<red>⚔ WEAPONS & TOOLS</red>"),
    ARMOR("Armor", Material.NETHERITE_CHESTPLATE, "<aqua>🛡 ARMOR</aqua>"),
    SPAWNERS("Spawners", Material.SPAWNER, "<light_purple>☠ SPAWNERS</light_purple>"),
    CUSTOM_SLIMEFUN("Slimefun & Custom", Material.ENCHANTED_GOLDEN_APPLE, "<gold>✦ SLIMEFUN & CUSTOM</gold>"),
    BLOCKS_ORES("Blocks & Ores", Material.DIAMOND_ORE, "<green>⬛ BLOCKS & ORES</green>"),
    BOOKS_POTIONS("Books & Potions", Material.ENCHANTED_BOOK, "<yellow>📖 BOOKS & POTIONS</yellow>"),
    MISC("Misc & Utility", Material.SHULKER_BOX, "<gray>📦 MISC & UTILITY</gray>");

    private final String label;
    private final Material icon;
    private final String styledTitle;

    AuctionCategory(String label, Material icon, String styledTitle) {
        this.label = label;
        this.icon = icon;
        this.styledTitle = styledTitle;
    }

    public String getLabel() { return label; }
    public Material getIcon() { return icon; }
    public String getStyledTitle() { return styledTitle; }

    public static AuctionCategory fromString(String s) {
        if (s == null) return MISC;
        try {
            return valueOf(s.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return MISC;
        }
    }
}
