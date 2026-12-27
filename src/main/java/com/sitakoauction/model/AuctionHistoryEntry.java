package com.sitakoauction.model;

import java.util.UUID;

public record AuctionHistoryEntry(
        long id,
        long auctionId,
        String eventType,
        UUID sellerUuid,
        String sellerName,
        UUID buyerUuid,
        String buyerName,
        String itemNamePlain,
        int amount,
        double price,
        double taxPaid,
        long createdAt
) {}
