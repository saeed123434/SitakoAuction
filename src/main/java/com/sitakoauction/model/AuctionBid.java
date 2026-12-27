package com.sitakoauction.model;

import java.util.UUID;

public record AuctionBid(
        long id,
        long auctionId,
        UUID bidderUuid,
        String bidderName,
        double amount,
        long createdAt
) {}
