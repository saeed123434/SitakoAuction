package com.sitakoauction.model;

import org.bukkit.inventory.ItemStack;

/**
 * In-memory draft for the interactive {@code /ah sell} GUI.
 * Keeps a reference to the player's inventory slot and a snapshot of the item,
 * NEVER removing the real item from the player until atomic listing confirmation!
 */
public class SellDraft {
    private int sourceSlot;
    private ItemStack previewSnapshot;
    private AuctionMode mode;
    private double price;
    private int durationHours;

    public SellDraft(int sourceSlot, ItemStack previewSnapshot, AuctionMode mode, double price, int durationHours) {
        this.sourceSlot = sourceSlot;
        this.previewSnapshot = previewSnapshot != null ? previewSnapshot.clone() : null;
        this.mode = mode != null ? mode : AuctionMode.BIN;
        this.price = price;
        this.durationHours = durationHours;
    }

    public int getSourceSlot() { return sourceSlot; }
    public void setSourceSlot(int sourceSlot) { this.sourceSlot = sourceSlot; }
    public ItemStack getPreviewSnapshot() { return previewSnapshot; }
    public void setPreviewSnapshot(ItemStack previewSnapshot) {
        this.previewSnapshot = previewSnapshot != null ? previewSnapshot.clone() : null;
    }
    public AuctionMode getMode() { return mode; }
    public void setMode(AuctionMode mode) { this.mode = mode; }
    public double getPrice() { return price; }
    public void setPrice(double price) { this.price = price; }
    public int getDurationHours() { return durationHours; }
    public void setDurationHours(int durationHours) { this.durationHours = durationHours; }
}
