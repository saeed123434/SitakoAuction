package com.sitakoauction.database;

import com.sitakoauction.model.AuctionBid;
import com.sitakoauction.model.AuctionCategory;
import com.sitakoauction.model.AuctionHistoryEntry;
import com.sitakoauction.model.AuctionListing;
import com.sitakoauction.model.AuctionMode;
import com.sitakoauction.model.ClaimItem;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Thread-safe SQLite WAL database with strict atomic {@code WHERE status='ACTIVE'} guards
 * so concurrent buyers, bidders, cancellations, and expiry sweeps can NEVER dupe items or money.
 */
public class AuctionDatabase {

    private final File dbFile;
    private final Logger logger;
    private Connection connection;

    public AuctionDatabase(File dbFile, Logger logger) {
        this.dbFile = dbFile;
        this.logger = logger;
    }

    public synchronized void init() throws SQLException {
        if (dbFile.getParentFile() != null && !dbFile.getParentFile().exists()) {
            dbFile.getParentFile().mkdirs();
        }
        try {
            Class.forName("org.sqlite.JDBC");
        } catch (ClassNotFoundException ignored) {}

        connection = DriverManager.getConnection("jdbc:sqlite:" + dbFile.getAbsolutePath());
        try (Statement st = connection.createStatement()) {
            st.execute("PRAGMA journal_mode=WAL;");
            st.execute("PRAGMA synchronous=NORMAL;");
            st.execute("PRAGMA foreign_keys=ON;");
            st.execute("PRAGMA busy_timeout=5000;");

            st.execute("""
                CREATE TABLE IF NOT EXISTS auctions (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    seller_uuid TEXT NOT NULL,
                    seller_name TEXT NOT NULL,
                    mode TEXT NOT NULL,
                    category TEXT NOT NULL,
                    item_b64 TEXT NOT NULL,
                    item_name TEXT NOT NULL,
                    material TEXT NOT NULL,
                    amount INTEGER NOT NULL,
                    start_price REAL NOT NULL,
                    current_price REAL NOT NULL,
                    top_bidder_uuid TEXT,
                    top_bidder_name TEXT,
                    bid_count INTEGER NOT NULL DEFAULT 0,
                    created_at INTEGER NOT NULL,
                    expires_at INTEGER NOT NULL,
                    status TEXT NOT NULL DEFAULT 'ACTIVE'
                )
            """);
            st.execute("CREATE INDEX IF NOT EXISTS idx_auctions_status ON auctions(status, expires_at);");
            st.execute("CREATE INDEX IF NOT EXISTS idx_auctions_seller ON auctions(seller_uuid, status);");

            st.execute("""
                CREATE TABLE IF NOT EXISTS auction_bids (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    auction_id INTEGER NOT NULL,
                    bidder_uuid TEXT NOT NULL,
                    bidder_name TEXT NOT NULL,
                    amount REAL NOT NULL,
                    created_at INTEGER NOT NULL
                )
            """);
            st.execute("CREATE INDEX IF NOT EXISTS idx_bids_auction ON auction_bids(auction_id, amount DESC);");
            st.execute("CREATE INDEX IF NOT EXISTS idx_bids_bidder ON auction_bids(bidder_uuid, created_at DESC);");

            st.execute("""
                CREATE TABLE IF NOT EXISTS claim_items (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    owner_uuid TEXT NOT NULL,
                    owner_name TEXT NOT NULL,
                    reason TEXT NOT NULL,
                    item_b64 TEXT NOT NULL,
                    item_name TEXT NOT NULL,
                    amount INTEGER NOT NULL,
                    created_at INTEGER NOT NULL
                )
            """);
            st.execute("CREATE INDEX IF NOT EXISTS idx_claims_owner ON claim_items(owner_uuid, created_at DESC);");

            st.execute("""
                CREATE TABLE IF NOT EXISTS claim_money (
                    owner_uuid TEXT PRIMARY KEY,
                    owner_name TEXT NOT NULL,
                    balance REAL NOT NULL DEFAULT 0.0,
                    updated_at INTEGER NOT NULL
                )
            """);

            st.execute("""
                CREATE TABLE IF NOT EXISTS auction_history (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    auction_id INTEGER NOT NULL,
                    event_type TEXT NOT NULL,
                    seller_uuid TEXT NOT NULL,
                    seller_name TEXT NOT NULL,
                    buyer_uuid TEXT,
                    buyer_name TEXT,
                    item_name TEXT NOT NULL,
                    amount INTEGER NOT NULL,
                    price REAL NOT NULL,
                    tax_paid REAL NOT NULL DEFAULT 0.0,
                    created_at INTEGER NOT NULL
                )
            """);
            st.execute("CREATE INDEX IF NOT EXISTS idx_history_created ON auction_history(created_at DESC);");
            st.execute("CREATE INDEX IF NOT EXISTS idx_history_seller ON auction_history(seller_uuid, created_at DESC);");
            st.execute("CREATE INDEX IF NOT EXISTS idx_history_buyer ON auction_history(buyer_uuid, created_at DESC);");
        }
    }

    public synchronized void close() {
        if (connection != null) {
            try {
                connection.close();
            } catch (SQLException e) {
                logErr("Failed closing AuctionDatabase", e);
            }
            connection = null;
        }
    }

    // -------------------------------------------------------------------------
    // Listings CRUD & Atomic State Transitions
    // -------------------------------------------------------------------------

    public synchronized long createListing(
            UUID sellerUuid, String sellerName, AuctionMode mode, AuctionCategory category,
            String itemBase64, String itemName, String material, int amount,
            double startPrice, long createdAt, long expiresAt
    ) {
        String sql = """
            INSERT INTO auctions (seller_uuid, seller_name, mode, category, item_b64, item_name, material, amount,
                start_price, current_price, bid_count, created_at, expires_at, status)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, ?, ?, 'ACTIVE')
        """;
        try (PreparedStatement ps = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, sellerUuid.toString());
            ps.setString(2, sellerName);
            ps.setString(3, mode.name());
            ps.setString(4, category.name());
            ps.setString(5, itemBase64);
            ps.setString(6, itemName);
            ps.setString(7, material);
            ps.setInt(8, amount);
            ps.setDouble(9, startPrice);
            ps.setDouble(10, startPrice);
            ps.setLong(11, createdAt);
            ps.setLong(12, expiresAt);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                if (keys.next()) return keys.getLong(1);
            }
        } catch (SQLException e) {
            logErr("Failed inserting auction listing", e);
        }
        return -1L;
    }

    public synchronized AuctionListing getListingById(long id) {
        try (PreparedStatement ps = connection.prepareStatement("SELECT * FROM auctions WHERE id = ?")) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return mapListing(rs);
            }
        } catch (SQLException e) {
            logErr("Failed loading listing " + id, e);
        }
        return null;
    }

    public synchronized List<AuctionListing> getActiveListings() {
        List<AuctionListing> list = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT * FROM auctions WHERE status = 'ACTIVE' ORDER BY created_at DESC")) {
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) list.add(mapListing(rs));
            }
        } catch (SQLException e) {
            logErr("Failed loading active listings", e);
        }
        return list;
    }

    public synchronized List<AuctionListing> getPlayerActiveListings(UUID sellerUuid) {
        List<AuctionListing> list = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT * FROM auctions WHERE seller_uuid = ? AND status = 'ACTIVE' ORDER BY created_at DESC")) {
            ps.setString(1, sellerUuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) list.add(mapListing(rs));
            }
        } catch (SQLException e) {
            logErr("Failed loading seller active listings", e);
        }
        return list;
    }

    public synchronized int countPlayerActiveListings(UUID sellerUuid) {
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT COUNT(*) FROM auctions WHERE seller_uuid = ? AND status = 'ACTIVE'")) {
            ps.setString(1, sellerUuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getInt(1);
            }
        } catch (SQLException e) {
            logErr("Failed counting seller active listings", e);
        }
        return 0;
    }

    /**
     * Atomically transitions a BIN listing from {@code ACTIVE} to {@code SOLD}.
     * Returns the locked {@link AuctionListing} ONLY for the single winning buyer; returns {@code null}
     * if already sold, cancelled, expired, or not BIN.
     */
    public synchronized AuctionListing claimBuyNowAtomic(long auctionId, UUID buyerUuid, String buyerName, long nowMs) {
        try {
            connection.setAutoCommit(false);
            AuctionListing current = getListingById(auctionId);
            if (current == null || !current.isActive() || current.mode() != AuctionMode.BIN || current.isExpiredNow(nowMs)) {
                connection.rollback();
                return null;
            }
            if (current.sellerUuid().equals(buyerUuid)) {
                connection.rollback();
                return null;
            }
            try (PreparedStatement ps = connection.prepareStatement(
                    "UPDATE auctions SET status = 'SOLD', top_bidder_uuid = ?, top_bidder_name = ? WHERE id = ? AND status = 'ACTIVE'")) {
                ps.setString(1, buyerUuid.toString());
                ps.setString(2, buyerName);
                ps.setLong(3, auctionId);
                int updated = ps.executeUpdate();
                if (updated != 1) {
                    connection.rollback();
                    return null;
                }
            }
            connection.commit();
            return current;
        } catch (SQLException e) {
            safeRollback();
            logErr("Failed atomic BIN purchase for auction " + auctionId, e);
            return null;
        } finally {
            safeAutoCommitTrue();
        }
    }

    public record BidResult(boolean success, String failReason, AuctionListing updated, UUID previousBidderUuid,
                            String previousBidderName, double previousBidAmount, boolean antiSnipeExtended) {}

    /**
     * Atomically validates and records a bid on an active BID auction, applying anti-snipe extension when needed.
     */
    public synchronized BidResult placeBidAtomic(
            long auctionId, UUID bidderUuid, String bidderName, double bidAmount,
            double minRequiredBid, long antiSnipeMs, long nowMs
    ) {
        try {
            connection.setAutoCommit(false);
            AuctionListing current = getListingById(auctionId);
            if (current == null || !current.isActive()) {
                connection.rollback();
                return new BidResult(false, "This auction is no longer active.", null, null, null, 0, false);
            }
            if (current.mode() != AuctionMode.BID) {
                connection.rollback();
                return new BidResult(false, "This listing is Buy-It-Now, not a bid auction.", null, null, null, 0, false);
            }
            if (current.isExpiredNow(nowMs)) {
                connection.rollback();
                return new BidResult(false, "This auction has already ended.", null, null, null, 0, false);
            }
            if (current.sellerUuid().equals(bidderUuid)) {
                connection.rollback();
                return new BidResult(false, "You cannot bid on your own auction.", null, null, null, 0, false);
            }
            if (current.topBidderUuid() != null && current.topBidderUuid().equals(bidderUuid)) {
                connection.rollback();
                return new BidResult(false, "You are already the highest bidder!", null, null, null, 0, false);
            }
            if (bidAmount + 0.0001 < minRequiredBid) {
                connection.rollback();
                return new BidResult(false, "Bid is too low.", null, null, null, 0, false);
            }

            UUID prevUuid = current.topBidderUuid();
            String prevName = current.topBidderName();
            double prevAmount = current.bidCount() > 0 ? current.currentPrice() : 0.0;

            long newExpiresAt = current.expiresAt();
            boolean extended = false;
            if (antiSnipeMs > 0 && (current.expiresAt() - nowMs) < antiSnipeMs) {
                newExpiresAt = nowMs + antiSnipeMs;
                extended = true;
            }

            try (PreparedStatement ps = connection.prepareStatement(
                    "UPDATE auctions SET current_price = ?, top_bidder_uuid = ?, top_bidder_name = ?, " +
                    "bid_count = bid_count + 1, expires_at = ? WHERE id = ? AND status = 'ACTIVE'")) {
                ps.setDouble(1, bidAmount);
                ps.setString(2, bidderUuid.toString());
                ps.setString(3, bidderName);
                ps.setLong(4, newExpiresAt);
                ps.setLong(5, auctionId);
                if (ps.executeUpdate() != 1) {
                    connection.rollback();
                    return new BidResult(false, "Auction state changed; please retry.", null, null, null, 0, false);
                }
            }

            try (PreparedStatement ps = connection.prepareStatement(
                    "INSERT INTO auction_bids (auction_id, bidder_uuid, bidder_name, amount, created_at) VALUES (?, ?, ?, ?, ?)")) {
                ps.setLong(1, auctionId);
                ps.setString(2, bidderUuid.toString());
                ps.setString(3, bidderName);
                ps.setDouble(4, bidAmount);
                ps.setLong(5, nowMs);
                ps.executeUpdate();
            }

            AuctionListing updated = getListingById(auctionId);
            connection.commit();
            return new BidResult(true, null, updated, prevUuid, prevName, prevAmount, extended);
        } catch (SQLException e) {
            safeRollback();
            logErr("Failed atomic bid on auction " + auctionId, e);
            return new BidResult(false, "Database error placing bid.", null, null, null, 0, false);
        } finally {
            safeAutoCommitTrue();
        }
    }

    /**
     * Atomically cancels an active listing and places its item into {@code claim_items} for the seller.
     * When {@code allowWithBids} is false (player self-cancel), cancels are rejected if any bids exist.
     */
    public synchronized AuctionListing cancelListingAtomic(long auctionId, boolean allowWithBids, String claimReason, long nowMs) {
        try {
            connection.setAutoCommit(false);
            AuctionListing current = getListingById(auctionId);
            if (current == null || !current.isActive()) {
                connection.rollback();
                return null;
            }
            if (!allowWithBids && current.bidCount() > 0) {
                connection.rollback();
                return null;
            }
            try (PreparedStatement ps = connection.prepareStatement(
                    "UPDATE auctions SET status = 'CANCELLED' WHERE id = ? AND status = 'ACTIVE'")) {
                ps.setLong(1, auctionId);
                if (ps.executeUpdate() != 1) {
                    connection.rollback();
                    return null;
                }
            }
            insertClaimItemInTx(current.sellerUuid(), current.sellerName(), claimReason,
                    current.itemBase64(), current.itemNamePlain(), current.amount(), nowMs);
            connection.commit();
            return current;
        } catch (SQLException e) {
            safeRollback();
            logErr("Failed cancelling auction " + auctionId, e);
            return null;
        } finally {
            safeAutoCommitTrue();
        }
    }

    public record SettledExpiry(AuctionListing listing, boolean soldToWinner) {}

    /**
     * Atomically settles all expired {@code ACTIVE} listings in one sweep:
     * <ul>
     *   <li>BID auction with top bidder -> {@code SOLD}, item added to winner's Claim Box</li>
     *   <li>BIN or BID with 0 bids -> {@code EXPIRED}, item returned to seller's Claim Box</li>
     * </ul>
     */
    public synchronized List<SettledExpiry> settleExpiredListings(long nowMs) {
        List<SettledExpiry> settled = new ArrayList<>();
        List<AuctionListing> due = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT * FROM auctions WHERE status = 'ACTIVE' AND expires_at <= ? ORDER BY expires_at ASC LIMIT 100")) {
            ps.setLong(1, nowMs);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) due.add(mapListing(rs));
            }
        } catch (SQLException e) {
            logErr("Failed querying expired listings", e);
            return settled;
        }

        for (AuctionListing a : due) {
            try {
                connection.setAutoCommit(false);
                boolean hasWinner = a.mode() == AuctionMode.BID && a.bidCount() > 0 && a.topBidderUuid() != null;
                String newStatus = hasWinner ? "SOLD" : "EXPIRED";
                try (PreparedStatement ps = connection.prepareStatement(
                        "UPDATE auctions SET status = ? WHERE id = ? AND status = 'ACTIVE'")) {
                    ps.setString(1, newStatus);
                    ps.setLong(2, a.id());
                    if (ps.executeUpdate() != 1) {
                        connection.rollback();
                        continue;
                    }
                }
                if (hasWinner) {
                    insertClaimItemInTx(a.topBidderUuid(), a.topBidderName(),
                            "Won Auction (#" + a.id() + ")", a.itemBase64(), a.itemNamePlain(), a.amount(), nowMs);
                } else {
                    insertClaimItemInTx(a.sellerUuid(), a.sellerName(),
                            "Expired Listing (#" + a.id() + ")", a.itemBase64(), a.itemNamePlain(), a.amount(), nowMs);
                }
                connection.commit();
                settled.add(new SettledExpiry(a, hasWinner));
            } catch (SQLException e) {
                safeRollback();
                logErr("Failed settling expired auction " + a.id(), e);
            } finally {
                safeAutoCommitTrue();
            }
        }
        return settled;
    }

    // -------------------------------------------------------------------------
    // Claim Box (Items & Safe Money Wallet)
    // -------------------------------------------------------------------------

    private void insertClaimItemInTx(UUID ownerUuid, String ownerName, String reason,
                                     String itemB64, String itemName, int amount, long nowMs) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(
                "INSERT INTO claim_items (owner_uuid, owner_name, reason, item_b64, item_name, amount, created_at) VALUES (?, ?, ?, ?, ?, ?, ?)")) {
            ps.setString(1, ownerUuid.toString());
            ps.setString(2, ownerName);
            ps.setString(3, reason);
            ps.setString(4, itemB64);
            ps.setString(5, itemName);
            ps.setInt(6, amount);
            ps.setLong(7, nowMs);
            ps.executeUpdate();
        }
    }

    public synchronized void addClaimItem(UUID ownerUuid, String ownerName, String reason,
                                          String itemB64, String itemName, int amount, long nowMs) {
        try {
            insertClaimItemInTx(ownerUuid, ownerName, reason, itemB64, itemName, amount, nowMs);
        } catch (SQLException e) {
            logErr("Failed inserting claim item for " + ownerName, e);
        }
    }

    public synchronized List<ClaimItem> getClaimItems(UUID ownerUuid) {
        List<ClaimItem> list = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT * FROM claim_items WHERE owner_uuid = ? ORDER BY created_at DESC")) {
            ps.setString(1, ownerUuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new ClaimItem(
                            rs.getLong("id"),
                            UUID.fromString(rs.getString("owner_uuid")),
                            rs.getString("owner_name"),
                            rs.getString("reason"),
                            rs.getString("item_b64"),
                            rs.getString("item_name"),
                            rs.getInt("amount"),
                            rs.getLong("created_at")
                    ));
                }
            }
        } catch (SQLException e) {
            logErr("Failed reading claim items", e);
        }
        return list;
    }

    public synchronized int countClaimItems(UUID ownerUuid) {
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT COUNT(*) FROM claim_items WHERE owner_uuid = ?")) {
            ps.setString(1, ownerUuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getInt(1);
            }
        } catch (SQLException e) {
            logErr("Failed counting claim items", e);
        }
        return 0;
    }

    /**
     * Atomically removes and returns a claim item so two rapid clicks can never double-claim.
     */
    public synchronized ClaimItem takeClaimItemAtomic(long claimId, UUID ownerUuid) {
        try {
            connection.setAutoCommit(false);
            ClaimItem found = null;
            try (PreparedStatement ps = connection.prepareStatement(
                    "SELECT * FROM claim_items WHERE id = ? AND owner_uuid = ?")) {
                ps.setLong(1, claimId);
                ps.setString(2, ownerUuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        found = new ClaimItem(
                                rs.getLong("id"),
                                UUID.fromString(rs.getString("owner_uuid")),
                                rs.getString("owner_name"),
                                rs.getString("reason"),
                                rs.getString("item_b64"),
                                rs.getString("item_name"),
                                rs.getInt("amount"),
                                rs.getLong("created_at")
                        );
                    }
                }
            }
            if (found == null) {
                connection.rollback();
                return null;
            }
            try (PreparedStatement ps = connection.prepareStatement(
                    "DELETE FROM claim_items WHERE id = ? AND owner_uuid = ?")) {
                ps.setLong(1, claimId);
                ps.setString(2, ownerUuid.toString());
                if (ps.executeUpdate() != 1) {
                    connection.rollback();
                    return null;
                }
            }
            connection.commit();
            return found;
        } catch (SQLException e) {
            safeRollback();
            logErr("Failed taking claim item " + claimId, e);
            return null;
        } finally {
            safeAutoCommitTrue();
        }
    }

    public synchronized void addClaimMoney(UUID ownerUuid, String ownerName, double amount, long nowMs) {
        if (amount <= 0) return;
        String sql = """
            INSERT INTO claim_money (owner_uuid, owner_name, balance, updated_at)
            VALUES (?, ?, ?, ?)
            ON CONFLICT(owner_uuid) DO UPDATE SET
                owner_name = excluded.owner_name,
                balance = claim_money.balance + excluded.balance,
                updated_at = excluded.updated_at
        """;
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, ownerUuid.toString());
            ps.setString(2, ownerName != null ? ownerName : "Unknown");
            ps.setDouble(3, amount);
            ps.setLong(4, nowMs);
            ps.executeUpdate();
        } catch (SQLException e) {
            logErr("Failed adding claim money for " + ownerName, e);
        }
    }

    public synchronized double getClaimMoney(UUID ownerUuid) {
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT balance FROM claim_money WHERE owner_uuid = ?")) {
            ps.setString(1, ownerUuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getDouble(1);
            }
        } catch (SQLException e) {
            logErr("Failed reading claim money", e);
        }
        return 0.0;
    }

    public synchronized double takeAllClaimMoneyAtomic(UUID ownerUuid) {
        try {
            connection.setAutoCommit(false);
            double bal = getClaimMoney(ownerUuid);
            if (bal <= 0.0) {
                connection.rollback();
                return 0.0;
            }
            try (PreparedStatement ps = connection.prepareStatement(
                    "UPDATE claim_money SET balance = 0.0 WHERE owner_uuid = ?")) {
                ps.setString(1, ownerUuid.toString());
                ps.executeUpdate();
            }
            connection.commit();
            return bal;
        } catch (SQLException e) {
            safeRollback();
            logErr("Failed taking claim money", e);
            return 0.0;
        } finally {
            safeAutoCommitTrue();
        }
    }

    // -------------------------------------------------------------------------
    // Bids & History Queries
    // -------------------------------------------------------------------------

    public synchronized List<AuctionBid> getBidsForAuction(long auctionId, int limit) {
        List<AuctionBid> list = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT * FROM auction_bids WHERE auction_id = ? ORDER BY amount DESC LIMIT ?")) {
            ps.setLong(1, auctionId);
            ps.setInt(2, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new AuctionBid(
                            rs.getLong("id"),
                            rs.getLong("auction_id"),
                            UUID.fromString(rs.getString("bidder_uuid")),
                            rs.getString("bidder_name"),
                            rs.getDouble("amount"),
                            rs.getLong("created_at")
                    ));
                }
            }
        } catch (SQLException e) {
            logErr("Failed reading bids for auction " + auctionId, e);
        }
        return list;
    }

    public synchronized List<AuctionListing> getPlayerActiveBidListings(UUID bidderUuid) {
        List<AuctionListing> list = new ArrayList<>();
        String sql = """
            SELECT DISTINCT a.* FROM auctions a
            JOIN auction_bids b ON b.auction_id = a.id
            WHERE b.bidder_uuid = ? AND a.status = 'ACTIVE'
            ORDER BY a.expires_at ASC
        """;
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setString(1, bidderUuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) list.add(mapListing(rs));
            }
        } catch (SQLException e) {
            logErr("Failed reading active bids for player", e);
        }
        return list;
    }

    public synchronized void recordHistory(
            long auctionId, String eventType, UUID sellerUuid, String sellerName,
            UUID buyerUuid, String buyerName, String itemName, int amount,
            double price, double taxPaid, long nowMs
    ) {
        String sql = """
            INSERT INTO auction_history (auction_id, event_type, seller_uuid, seller_name,
                buyer_uuid, buyer_name, item_name, amount, price, tax_paid, created_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
        """;
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            ps.setLong(1, auctionId);
            ps.setString(2, eventType);
            ps.setString(3, sellerUuid.toString());
            ps.setString(4, sellerName);
            ps.setString(5, buyerUuid != null ? buyerUuid.toString() : null);
            ps.setString(6, buyerName);
            ps.setString(7, itemName);
            ps.setInt(8, amount);
            ps.setDouble(9, price);
            ps.setDouble(10, taxPaid);
            ps.setLong(11, nowMs);
            ps.executeUpdate();
        } catch (SQLException e) {
            logErr("Failed recording auction history", e);
        }
    }

    public synchronized List<AuctionHistoryEntry> getPlayerHistory(UUID playerUuid, int limit) {
        List<AuctionHistoryEntry> list = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT * FROM auction_history WHERE seller_uuid = ? OR buyer_uuid = ? ORDER BY created_at DESC LIMIT ?")) {
            String u = playerUuid.toString();
            ps.setString(1, u);
            ps.setString(2, u);
            ps.setInt(3, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) list.add(mapHistory(rs));
            }
        } catch (SQLException e) {
            logErr("Failed reading player history", e);
        }
        return list;
    }

    public synchronized List<AuctionHistoryEntry> getGlobalHistory(int limit) {
        List<AuctionHistoryEntry> list = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT * FROM auction_history ORDER BY created_at DESC LIMIT ?")) {
            ps.setInt(1, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) list.add(mapHistory(rs));
            }
        } catch (SQLException e) {
            logErr("Failed reading global history", e);
        }
        return list;
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private AuctionListing mapListing(ResultSet rs) throws SQLException {
        String topUuidRaw = rs.getString("top_bidder_uuid");
        return new AuctionListing(
                rs.getLong("id"),
                UUID.fromString(rs.getString("seller_uuid")),
                rs.getString("seller_name"),
                AuctionMode.fromString(rs.getString("mode")),
                AuctionCategory.fromString(rs.getString("category")),
                rs.getString("item_b64"),
                rs.getString("item_name"),
                rs.getString("material"),
                rs.getInt("amount"),
                rs.getDouble("start_price"),
                rs.getDouble("current_price"),
                topUuidRaw != null && !topUuidRaw.isBlank() ? UUID.fromString(topUuidRaw) : null,
                rs.getString("top_bidder_name"),
                rs.getInt("bid_count"),
                rs.getLong("created_at"),
                rs.getLong("expires_at"),
                rs.getString("status")
        );
    }

    private AuctionHistoryEntry mapHistory(ResultSet rs) throws SQLException {
        String buyerUuidRaw = rs.getString("buyer_uuid");
        return new AuctionHistoryEntry(
                rs.getLong("id"),
                rs.getLong("auction_id"),
                rs.getString("event_type"),
                UUID.fromString(rs.getString("seller_uuid")),
                rs.getString("seller_name"),
                buyerUuidRaw != null && !buyerUuidRaw.isBlank() ? UUID.fromString(buyerUuidRaw) : null,
                rs.getString("buyer_name"),
                rs.getString("item_name"),
                rs.getInt("amount"),
                rs.getDouble("price"),
                rs.getDouble("tax_paid"),
                rs.getLong("created_at")
        );
    }

    private void safeRollback() {
        try { if (connection != null) connection.rollback(); } catch (SQLException ignored) {}
    }

    private void safeAutoCommitTrue() {
        try { if (connection != null) connection.setAutoCommit(true); } catch (SQLException ignored) {}
    }

    private void logErr(String msg, Exception e) {
        if (logger != null) logger.log(Level.WARNING, msg, e);
    }
}
