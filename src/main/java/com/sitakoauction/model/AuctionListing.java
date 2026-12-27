package com.sitakoauction.model;

import java.util.UUID;

public record AuctionListing(
        long id,
        UUID sellerUuid,
        String sellerName,
        AuctionMode mode,
        AuctionCategory category,
        String itemBase64,
        String itemNamePlain,
        String materialName,
        int amount,
        double startPrice,
        double currentPrice,
        UUID topBidderUuid,
        String topBidderName,
        int bidCount,
        long createdAt,
        long expiresAt,
        String status
) {
    public boolean isActive() {
        return "ACTIVE".equalsIgnoreCase(status);
    }

    public boolean isExpiredNow(long nowMs) {
        return nowMs >= expiresAt;
    }

    public double effectiveDisplayPrice() {
        return (mode == AuctionMode.BID && bidCount > 0) ? currentPrice : startPrice;
    }
}
