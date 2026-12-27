package com.sitakoauction;

import com.sitakoauction.database.AuctionDatabase;
import com.sitakoauction.model.AuctionCategory;
import com.sitakoauction.model.AuctionListing;
import com.sitakoauction.model.AuctionMode;
import com.sitakoauction.model.ClaimItem;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class AuctionDatabaseConcurrencyTest {

    @Test
    void concurrentBuyNowAllowsExactlyOneWinnerZeroDupes(@TempDir Path tmp) throws Exception {
        AuctionDatabase db = new AuctionDatabase(new File(tmp.toFile(), "auctions.db"), null);
        db.init();
        try {
            long now = System.currentTimeMillis();
            UUID seller = UUID.randomUUID();
            long id = db.createListing(seller, "SellerOne", AuctionMode.BIN, AuctionCategory.SPAWNERS,
                    "BASE64_ITEM_DATA", "Iron Golem Spawner", "SPAWNER", 1,
                    200_000.0, now, now + 86_400_000L);
            assertTrue(id > 0);

            // 10 concurrent buyers clicking Confirm Purchase on the exact same tick!
            var pool = Executors.newFixedThreadPool(10);
            AtomicInteger wins = new AtomicInteger(0);
            List<Callable<Boolean>> tasks = new ArrayList<>();
            for (int i = 0; i < 10; i++) {
                final int idx = i;
                tasks.add(() -> {
                    AuctionListing won = db.claimBuyNowAtomic(id, UUID.randomUUID(), "Buyer" + idx, now + 50);
                    if (won != null) {
                        wins.incrementAndGet();
                        return true;
                    }
                    return false;
                });
            }
            List<Future<Boolean>> futures = pool.invokeAll(tasks);
            for (Future<Boolean> f : futures) f.get();
            pool.shutdownNow();

            assertEquals(1, wins.get(), "Exactly ONE buyer must win an atomic BIN purchase (zero dupes!)");
            assertEquals("SOLD", db.getListingById(id).status());
        } finally {
            db.close();
        }
    }

    @Test
    void bidAuctionEnforcesMinimumOutbidsExtendsAntiSnipeAndSettlesToWinner(@TempDir Path tmp) throws Exception {
        AuctionDatabase db = new AuctionDatabase(new File(tmp.toFile(), "auctions.db"), null);
        db.init();
        try {
            long now = 1_000_000L;
            long expires = now + 20_000L; // 20s left -> inside 30s anti-snipe window!
            UUID seller = UUID.randomUUID();
            UUID bidder1 = UUID.randomUUID();
            UUID bidder2 = UUID.randomUUID();

            long id = db.createListing(seller, "Seller", AuctionMode.BID, AuctionCategory.WEAPONS_TOOLS,
                    "BASE64_SWORD", "Sitako Titan Blade", "NETHERITE_SWORD", 1,
                    10_000.0, now, expires);

            // Seller cannot bid on own item
            var selfBid = db.placeBidAtomic(id, seller, "Seller", 12_000.0, 10_000.0, 30_000L, now + 1000);
            assertFalse(selfBid.success());

            // Bidder 1 places opening bid -> triggers anti-snipe extension to now + 30s!
            var b1 = db.placeBidAtomic(id, bidder1, "Ali", 10_000.0, 10_000.0, 30_000L, now + 5_000L);
            assertTrue(b1.success());
            assertTrue(b1.antiSnipeExtended());
            assertEquals(now + 35_000L, b1.updated().expiresAt());
            assertNull(b1.previousBidderUuid());

            // Bidder 1 cannot bid twice in a row
            var dup = db.placeBidAtomic(id, bidder1, "Ali", 15_000.0, 11_000.0, 30_000L, now + 6_000L);
            assertFalse(dup.success());

            // Self-cancel blocked once bids exist!
            assertNull(db.cancelListingAtomic(id, false, "Cancelled", now + 7_000L));

            // Bidder 2 outbids Bidder 1 -> returns Bidder 1's exact refund amount
            var b2 = db.placeBidAtomic(id, bidder2, "Reza", 12_000.0, 10_500.0, 30_000L, now + 8_000L);
            assertTrue(b2.success());
            assertEquals(bidder1, b2.previousBidderUuid());
            assertEquals(10_000.0, b2.previousBidAmount());
            assertEquals(2, b2.updated().bidCount());

            // Settle after expiry -> item goes into Bidder 2's Claim Box!
            var settled = db.settleExpiredListings(now + 100_000L);
            assertEquals(1, settled.size());
            assertTrue(settled.get(0).soldToWinner());
            assertEquals("SOLD", db.getListingById(id).status());

            List<ClaimItem> winnerClaims = db.getClaimItems(bidder2);
            assertEquals(1, winnerClaims.size());
            assertEquals("Sitako Titan Blade", winnerClaims.get(0).itemNamePlain());

            // Concurrent claim clicks -> strictly 1 succeeds!
            long claimId = winnerClaims.get(0).id();
            assertNotNull(db.takeClaimItemAtomic(claimId, bidder2));
            assertNull(db.takeClaimItemAtomic(claimId, bidder2), "Second claim click MUST return null (zero dupes!)");

            // Safe wallet money deposit & atomic collect
            db.addClaimMoney(seller, "Seller", 11_760.0, now + 100_000L);
            assertEquals(11_760.0, db.getClaimMoney(seller), 0.001);
            assertEquals(11_760.0, db.takeAllClaimMoneyAtomic(seller), 0.001);
            assertEquals(0.0, db.takeAllClaimMoneyAtomic(seller), 0.001);
        } finally {
            db.close();
        }
    }
}
