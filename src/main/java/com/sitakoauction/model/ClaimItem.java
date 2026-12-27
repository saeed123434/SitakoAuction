package com.sitakoauction.model;

import java.util.UUID;

public record ClaimItem(
        long id,
        UUID ownerUuid,
        String ownerName,
        String reason,
        String itemBase64,
        String itemNamePlain,
        int amount,
        long createdAt
) {}
