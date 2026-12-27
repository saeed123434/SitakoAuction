package com.sitakoauction.model;

public enum AuctionMode {
    BIN("Buy-It-Now", "<green>⚡ BUY-IT-NOW</green>"),
    BID("Bid Auction", "<gold>🔨 BID AUCTION</gold>");

    private final String label;
    private final String badge;

    AuctionMode(String label, String badge) {
        this.label = label;
        this.badge = badge;
    }

    public String getLabel() { return label; }
    public String getBadge() { return badge; }

    public static AuctionMode fromString(String s) {
        if (s == null) return BIN;
        return switch (s.trim().toLowerCase()) {
            case "bid", "auction", "bidding" -> BID;
            default -> BIN;
        };
    }
}
