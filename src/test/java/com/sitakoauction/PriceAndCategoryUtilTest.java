package com.sitakoauction;

import com.sitakoauction.model.AuctionCategory;
import com.sitakoauction.util.CategoryDetector;
import com.sitakoauction.util.TextUtil;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PriceAndCategoryUtilTest {

    @Test
    void parsesFriendlyPricesAndRejectsInvalidOnes() {
        assertEquals(5000.0, TextUtil.parsePrice("5000"), 0.001);
        assertEquals(50_000.0, TextUtil.parsePrice("50k"), 0.001);
        assertEquals(1_500_000.0, TextUtil.parsePrice("1.5M"), 0.001);
        assertEquals(25_000.0, TextUtil.parsePrice("$25,000"), 0.001);
        assertEquals(2_000_000_000.0, TextUtil.parsePrice("2b"), 0.001);

        assertEquals(-1.0, TextUtil.parsePrice("0"));
        assertEquals(-1.0, TextUtil.parsePrice("-500"));
        assertEquals(-1.0, TextUtil.parsePrice("abc"));
        assertEquals(-1.0, TextUtil.parsePrice("NaN"));
    }

    @Test
    void parsesDurationHoursCleanly() {
        assertEquals(6, TextUtil.parseDurationHours("6h"));
        assertEquals(24, TextUtil.parseDurationHours("24"));
        assertEquals(48, TextUtil.parseDurationHours("2d"));
        assertEquals(-1, TextUtil.parseDurationHours("0h"));
        assertEquals(-1, TextUtil.parseDurationHours("xyz"));
    }

    @Test
    void autoCategorizesVanillaItemsAccurately() {
        assertEquals(AuctionCategory.SPAWNERS, CategoryDetector.detectByMaterialName("SPAWNER", true));
        assertEquals(AuctionCategory.WEAPONS_TOOLS, CategoryDetector.detectByMaterialName("NETHERITE_SWORD", false));
        assertEquals(AuctionCategory.ARMOR, CategoryDetector.detectByMaterialName("DIAMOND_CHESTPLATE", false));
        assertEquals(AuctionCategory.BOOKS_POTIONS, CategoryDetector.detectByMaterialName("ENCHANTED_BOOK", false));
        assertEquals(AuctionCategory.BLOCKS_ORES, CategoryDetector.detectByMaterialName("DIAMOND_ORE", true));
        assertEquals(AuctionCategory.MISC, CategoryDetector.detectByMaterialName("SHULKER_BOX", true));
    }
}
