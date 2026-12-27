package com.sitakoauction.gui;

import com.sitakoauction.model.AuctionCategory;
import com.sitakoauction.model.FilterMode;
import com.sitakoauction.model.SortMode;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

import java.util.HashMap;
import java.util.Map;

/**
 * Strongly-typed InventoryHolder attached to every SitakoAuction GUI so clicks can NEVER leak
 * or allow item stealing / hotbar-swap dupes.
 */
public class AuctionMenuHolder implements InventoryHolder {

    public enum Screen {
        HUB,
        BROWSE,
        SELL,
        INSPECT,
        SHULKER_PREVIEW,
        MY_LISTINGS,
        CLAIM_BOX,
        MY_BIDS,
        HISTORY,
        ADMIN_LOGS
    }

    private final Screen screen;
    private Inventory inventory;

    // Browse state
    private AuctionCategory category = AuctionCategory.ALL;
    private FilterMode filterMode = FilterMode.ALL;
    private SortMode sortMode = SortMode.NEWEST;
    private String searchQuery;
    private int page = 0;

    // Inspect / Shulker / Action state
    private long targetAuctionId = -1L;
    private final Map<Integer, Long> slotToId = new HashMap<>();

    public AuctionMenuHolder(Screen screen) {
        this.screen = screen;
    }

    @Override
    public Inventory getInventory() { return inventory; }
    public void setInventory(Inventory inventory) { this.inventory = inventory; }

    public Screen getScreen() { return screen; }
    public AuctionCategory getCategory() { return category; }
    public void setCategory(AuctionCategory category) { this.category = category; }
    public FilterMode getFilterMode() { return filterMode; }
    public void setFilterMode(FilterMode filterMode) { this.filterMode = filterMode; }
    public SortMode getSortMode() { return sortMode; }
    public void setSortMode(SortMode sortMode) { this.sortMode = sortMode; }
    public String getSearchQuery() { return searchQuery; }
    public void setSearchQuery(String searchQuery) { this.searchQuery = searchQuery; }
    public int getPage() { return page; }
    public void setPage(int page) { this.page = Math.max(0, page); }
    public long getTargetAuctionId() { return targetAuctionId; }
    public void setTargetAuctionId(long targetAuctionId) { this.targetAuctionId = targetAuctionId; }
    public Map<Integer, Long> getSlotToId() { return slotToId; }
}
