package com.sitakoauction.manager;

import com.sitakoauction.SitakoAuctionPlugin;
import com.sitakoauction.database.AuctionDatabase;
import com.sitakoauction.model.AuctionCategory;
import com.sitakoauction.model.AuctionListing;
import com.sitakoauction.model.AuctionMode;
import com.sitakoauction.model.ClaimItem;
import com.sitakoauction.model.FilterMode;
import com.sitakoauction.model.SellDraft;
import com.sitakoauction.model.SortMode;
import com.sitakoauction.util.CategoryDetector;
import com.sitakoauction.util.ItemSerializer;
import com.sitakoauction.util.TextUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.permissions.PermissionAttachmentInfo;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * Core zero-dupe Auction House engine coordinating atomic SQLite state transitions,
 * Vault payouts/refunds, rank listing limits, anti-snipe extensions, and expiry settlement.
 */
public class AuctionManager {

    private final SitakoAuctionPlugin plugin;
    private final Map<UUID, SellDraft> drafts = new ConcurrentHashMap<>();
    private final Set<Material> blacklistedMaterials = new HashSet<>();

    public AuctionManager(SitakoAuctionPlugin plugin) {
        this.plugin = plugin;
        reloadBlacklist();
    }

    public void reloadBlacklist() {
        blacklistedMaterials.clear();
        for (String name : plugin.getConfig().getStringList("blacklisted-materials")) {
            Material m = Material.matchMaterial(name);
            if (m != null) blacklistedMaterials.add(m);
        }
    }

    public SellDraft getOrCreateDraft(Player player) {
        return drafts.computeIfAbsent(player.getUniqueId(), u -> {
            int heldSlot = player.getInventory().getHeldItemSlot();
            ItemStack held = player.getInventory().getItem(heldSlot);
            if (held == null || held.getType().isAir()) {
                heldSlot = -1;
                held = null;
            }
            return new SellDraft(
                    heldSlot,
                    held,
                    AuctionMode.BIN,
                    plugin.getConfig().getDouble("economy.default-sell-price", 5000.0),
                    plugin.getConfig().getInt("durations.default-hours", 24)
            );
        });
    }

    public void clearDraft(UUID uuid) {
        drafts.remove(uuid);
    }

    public double getMinPrice() { return plugin.getConfig().getDouble("economy.min-price", 10.0); }
    public double getMaxPrice() { return plugin.getConfig().getDouble("economy.max-price", 1_000_000_000.0); }

    public double computeListingFee(double price) {
        double pct = plugin.getConfig().getDouble("economy.listing-fee-percent", 1.0);
        if (pct <= 0.0) return 0.0;
        double minFee = plugin.getConfig().getDouble("economy.min-listing-fee", 5.0);
        return Math.round(Math.max(minFee, price * (pct / 100.0)) * 100.0) / 100.0;
    }

    public double computeSalesTax(double salePrice) {
        double pct = plugin.getConfig().getDouble("economy.sales-tax-percent", 2.0);
        if (pct <= 0.0) return 0.0;
        return Math.round((salePrice * (pct / 100.0)) * 100.0) / 100.0;
    }

    public double computeMinNextBid(AuctionListing listing) {
        if (listing.bidCount() <= 0) return listing.startPrice();
        double pct = plugin.getConfig().getDouble("economy.min-bid-increment-percent", 5.0);
        double flat = plugin.getConfig().getDouble("economy.min-bid-increment-flat", 100.0);
        double step = Math.max(flat, listing.currentPrice() * (pct / 100.0));
        return Math.ceil(listing.currentPrice() + step);
    }

    public List<Integer> getDurationPresets() {
        List<Integer> list = plugin.getConfig().getIntegerList("durations.presets-hours");
        return list.isEmpty() ? List.of(1, 6, 12, 24, 48, 72) : list;
    }

    public int getMaxListings(Player player) {
        if (player.hasPermission("sitakoauction.limit.unlimited") || player.isOp()) {
            return Integer.MAX_VALUE;
        }
        int best = plugin.getConfig().getInt("limits.default-max-listings", 5);
        for (PermissionAttachmentInfo info : player.getEffectivePermissions()) {
            if (!info.getValue()) continue;
            String perm = info.getPermission().toLowerCase(Locale.ROOT);
            if (perm.startsWith("sitakoauction.limit.")) {
                String tail = perm.substring("sitakoauction.limit.".length());
                if (tail.equals("unlimited") || tail.equals("*")) return Integer.MAX_VALUE;
                try {
                    int n = Integer.parseInt(tail);
                    if (n > best) best = n;
                } catch (NumberFormatException ignored) {}
            }
        }
        return best;
    }

    // -------------------------------------------------------------------------
    // Create Listing (Zero-Loss Verification from Inventory Slot)
    // -------------------------------------------------------------------------

    public boolean createListingFromDraft(Player seller, SellDraft draft) {
        if (!seller.hasPermission("sitakoauction.sell")) {
            seller.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>✖ You don't have permission to sell items.</red>"));
            return false;
        }
        if (!plugin.getEconomy().isReady()) {
            seller.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>✖ Economy is not ready. Contact an admin.</red>"));
            return false;
        }
        if (draft == null || draft.getSourceSlot() < 0 || draft.getPreviewSnapshot() == null) {
            seller.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>✖ Click any item in your inventory first to select it!</red>"));
            return false;
        }

        // Re-validate exact item still exists in player's inventory slot
        ItemStack liveItem = seller.getInventory().getItem(draft.getSourceSlot());
        if (liveItem == null || liveItem.getType().isAir() || !liveItem.isSimilar(draft.getPreviewSnapshot())
                || liveItem.getAmount() < draft.getPreviewSnapshot().getAmount()) {
            seller.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>✖ That item moved or changed in your inventory! Please select it again.</red>"));
            return false;
        }

        if (blacklistedMaterials.contains(liveItem.getType())) {
            seller.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>✖ That item cannot be listed on the Auction House.</red>"));
            return false;
        }

        double price = draft.getPrice();
        if (price < getMinPrice() || price > getMaxPrice()) {
            seller.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>✖ Price must be between <yellow>"
                    + TextUtil.formatMoney(getMinPrice()) + "</yellow> and <yellow>" + TextUtil.formatMoney(getMaxPrice()) + "</yellow>.</red>"));
            return false;
        }

        int maxDur = plugin.getConfig().getInt("limits.max-duration-hours", 72);
        int hours = Math.max(1, Math.min(maxDur, draft.getDurationHours()));

        int currentActive = plugin.getDatabase().countPlayerActiveListings(seller.getUniqueId());
        int maxAllowed = getMaxListings(seller);
        if (currentActive >= maxAllowed) {
            seller.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>✖ Listing limit reached (<yellow>"
                    + currentActive + "/" + maxAllowed + "</yellow>). Cancel an item or rank up for more slots!</red>"));
            return false;
        }

        double fee = computeListingFee(price);
        if (fee > 0 && !plugin.getEconomy().has(seller, fee)) {
            seller.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>✖ You need <yellow>" + TextUtil.formatMoney(fee)
                    + "</yellow> to cover the listing fee!</red>"));
            return false;
        }

        // Serialize lossless item copy BEFORE removing from inventory
        ItemStack toEscrow = draft.getPreviewSnapshot().clone();
        String b64 = ItemSerializer.toBase64(toEscrow);
        String itemName = TextUtil.extractItemPlainName(toEscrow);
        AuctionCategory category = CategoryDetector.detect(toEscrow);

        // Charge fee first
        if (fee > 0 && !plugin.getEconomy().withdraw(seller, fee)) {
            seller.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>✖ Could not withdraw listing fee.</red>"));
            return false;
        }

        // Atomically remove exact amount from inventory slot
        int remaining = liveItem.getAmount() - toEscrow.getAmount();
        if (remaining <= 0) {
            seller.getInventory().setItem(draft.getSourceSlot(), null);
        } else {
            liveItem.setAmount(remaining);
            seller.getInventory().setItem(draft.getSourceSlot(), liveItem);
        }

        long now = System.currentTimeMillis();
        long expiresAt = now + (hours * 3600_000L);
        long id = plugin.getDatabase().createListing(
                seller.getUniqueId(), seller.getName(), draft.getMode(), category,
                b64, itemName, toEscrow.getType().name(), toEscrow.getAmount(),
                price, now, expiresAt
        );
        if (id <= 0) {
            // Rollback item & fee safely on unexpected DB error
            seller.getInventory().addItem(toEscrow);
            if (fee > 0) plugin.getEconomy().deposit(seller.getUniqueId(), fee);
            seller.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>✖ Database error creating listing. Your item & fee were returned.</red>"));
            return false;
        }

        plugin.getDatabase().recordHistory(id, "LISTED", seller.getUniqueId(), seller.getName(),
                null, null, itemName, toEscrow.getAmount(), price, fee, now);
        drafts.remove(seller.getUniqueId());

        seller.sendMessage(TextUtil.mm(plugin.getPrefix() + "<green>✔ Listed <white>" + toEscrow.getAmount() + "x "
                + TextUtil.escape(itemName) + "</white> as " + draft.getMode().getBadge() + " <green>for <yellow>"
                + TextUtil.formatMoney(price) + "</yellow> <gray>(" + hours + "h | Fee: " + TextUtil.formatMoney(fee) + ")</gray></green>"));
        seller.playSound(seller.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.3f);

        double broadcastThreshold = plugin.getConfig().getDouble("broadcasts.high-value-threshold", 250000.0);
        if (broadcastThreshold > 0 && price >= broadcastThreshold) {
            Bukkit.broadcast(TextUtil.mm(plugin.getPrefix() + "<gold>★ <white>" + seller.getName()
                    + "</white> just listed <yellow>" + toEscrow.getAmount() + "x " + TextUtil.escape(itemName)
                    + "</yellow> for <green>" + TextUtil.formatMoney(price) + "</green>! <gray>(/ah)</gray></gold>"));
        }
        return true;
    }

    // -------------------------------------------------------------------------
    // Buy-It-Now (Atomic Zero-Dupe)
    // -------------------------------------------------------------------------

    public boolean buyNow(Player buyer, long auctionId) {
        if (!buyer.hasPermission("sitakoauction.use")) {
            buyer.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>✖ No permission.</red>"));
            return false;
        }
        AuctionListing preview = plugin.getDatabase().getListingById(auctionId);
        if (preview == null || !preview.isActive() || preview.mode() != AuctionMode.BIN) {
            buyer.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>✖ That item is no longer available!</red>"));
            return false;
        }
        if (preview.sellerUuid().equals(buyer.getUniqueId())) {
            buyer.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>✖ You cannot buy your own listing! Cancel it instead.</red>"));
            return false;
        }
        if (!plugin.getEconomy().has(buyer, preview.startPrice())) {
            buyer.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>✖ Not enough money! Need <yellow>"
                    + TextUtil.formatMoney(preview.startPrice()) + "</yellow>.</red>"));
            buyer.playSound(buyer.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
            return false;
        }

        // 1. Atomic DB lock & claim FIRST (only ONE buyer can ever pass!)
        long now = System.currentTimeMillis();
        AuctionListing won = plugin.getDatabase().claimBuyNowAtomic(auctionId, buyer.getUniqueId(), buyer.getName(), now);
        if (won == null) {
            buyer.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>✖ Too slow! Someone else just bought that item.</red>"));
            buyer.playSound(buyer.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
            return false;
        }

        // 2. Withdraw buyer funds
        if (!plugin.getEconomy().withdraw(buyer, won.startPrice())) {
            // Extremely rare race where balance dropped in the same tick -> return item safely to seller claim box
            plugin.getDatabase().addClaimItem(won.sellerUuid(), won.sellerName(),
                    "Returned (Buyer Payment Failed)", won.itemBase64(), won.itemNamePlain(), won.amount(), now);
            buyer.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>✖ Payment failed! Your balance changed.</red>"));
            return false;
        }

        // 3. Deliver item to buyer (or Claim Box if inventory full — NEVER drops on ground!)
        ItemStack delivered = ItemSerializer.fromBase64(won.itemBase64());
        boolean wentToClaim = false;
        if (delivered != null && hasInventorySpace(buyer, delivered)) {
            buyer.getInventory().addItem(delivered);
        } else {
            plugin.getDatabase().addClaimItem(buyer.getUniqueId(), buyer.getName(),
                    "Purchased (#" + won.id() + ")", won.itemBase64(), won.itemNamePlain(), won.amount(), now);
            wentToClaim = true;
        }

        // 4. Pay seller (minus sales tax; fallback to Claim Money wallet if offline deposit fails)
        double tax = computeSalesTax(won.startPrice());
        double payout = Math.max(0.0, won.startPrice() - tax);
        paySellerSafely(won.sellerUuid(), won.sellerName(), payout, won.itemNamePlain(), won.amount(), buyer.getName(), now);

        // 5. History + feedback
        plugin.getDatabase().recordHistory(won.id(), "SOLD_BIN", won.sellerUuid(), won.sellerName(),
                buyer.getUniqueId(), buyer.getName(), won.itemNamePlain(), won.amount(), won.startPrice(), tax, now);

        buyer.sendMessage(TextUtil.mm(plugin.getPrefix() + "<green>✔ Purchased <white>" + won.amount() + "x "
                + TextUtil.escape(won.itemNamePlain()) + "</white> for <yellow>" + TextUtil.formatMoney(won.startPrice()) + "</yellow>!"
                + (wentToClaim ? " <aqua>(Inventory full → saved to /ah claim)</aqua>" : "") + "</green>"));
        buyer.playSound(buyer.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.5f);
        return true;
    }

    // -------------------------------------------------------------------------
    // Bid Auctions (Atomic + Anti-Snipe + Instant Outbid Refund)
    // -------------------------------------------------------------------------

    public boolean placeBid(Player bidder, long auctionId, double amount) {
        if (!bidder.hasPermission("sitakoauction.bid")) {
            bidder.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>✖ You don't have permission to bid.</red>"));
            return false;
        }
        AuctionListing current = plugin.getDatabase().getListingById(auctionId);
        if (current == null || !current.isActive() || current.mode() != AuctionMode.BID) {
            bidder.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>✖ That bid auction is no longer active.</red>"));
            return false;
        }
        double minNext = computeMinNextBid(current);
        if (amount + 0.0001 < minNext) {
            bidder.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>✖ Minimum bid is <yellow>" + TextUtil.formatMoney(minNext) + "</yellow>!</red>"));
            return false;
        }
        if (!plugin.getEconomy().has(bidder, amount)) {
            bidder.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>✖ You don't have <yellow>" + TextUtil.formatMoney(amount) + "</yellow>!</red>"));
            bidder.playSound(bidder.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
            return false;
        }

        // Withdraw bid escrow first
        if (!plugin.getEconomy().withdraw(bidder, amount)) {
            bidder.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>✖ Could not hold bid funds.</red>"));
            return false;
        }

        long now = System.currentTimeMillis();
        long antiSnipeMs = plugin.getConfig().getLong("durations.anti-snipe-seconds", 30L) * 1000L;
        AuctionDatabase.BidResult res = plugin.getDatabase().placeBidAtomic(
                auctionId, bidder.getUniqueId(), bidder.getName(), amount, minNext, antiSnipeMs, now);

        if (!res.success()) {
            // Refund bidder immediately if atomic DB check failed
            refundSafely(bidder.getUniqueId(), bidder.getName(), amount, now);
            bidder.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>✖ " + TextUtil.escape(res.failReason()) + "</red>"));
            bidder.playSound(bidder.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
            return false;
        }

        // Refund outbid previous top bidder immediately
        if (res.previousBidderUuid() != null && res.previousBidAmount() > 0) {
            refundSafely(res.previousBidderUuid(), res.previousBidderName(), res.previousBidAmount(), now);
            Player prevOnline = Bukkit.getPlayer(res.previousBidderUuid());
            if (prevOnline != null && prevOnline.isOnline()) {
                prevOnline.sendMessage(TextUtil.mm(plugin.getPrefix() + "<yellow>⚠ You were outbid on <white>"
                        + TextUtil.escape(current.itemNamePlain()) + "</white> by <gold>" + bidder.getName()
                        + "</gold> (<green>" + TextUtil.formatMoney(amount) + "</green>)! Your <yellow>"
                        + TextUtil.formatMoney(res.previousBidAmount()) + "</yellow> was refunded.</yellow>"));
                prevOnline.playSound(prevOnline.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.9f, 0.9f);
            }
        }

        bidder.sendMessage(TextUtil.mm(plugin.getPrefix() + "<green>✔ Placed bid of <yellow>" + TextUtil.formatMoney(amount)
                + "</yellow> on <white>" + TextUtil.escape(current.itemNamePlain()) + "</white>!"
                + (res.antiSnipeExtended() ? " <aqua>(Anti-Snipe: Timer extended!)</aqua>" : "") + "</green>"));
        bidder.playSound(bidder.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.5f);

        Player sellerOnline = Bukkit.getPlayer(current.sellerUuid());
        if (sellerOnline != null && sellerOnline.isOnline()) {
            sellerOnline.sendMessage(TextUtil.mm(plugin.getPrefix() + "<gold>🔨 <white>" + bidder.getName()
                    + "</white> bid <yellow>" + TextUtil.formatMoney(amount) + "</yellow> on your <white>"
                    + TextUtil.escape(current.itemNamePlain()) + "</white>!</gold>"));
        }
        return true;
    }

    // -------------------------------------------------------------------------
    // Cancel Listing (Self or Admin Force-Cancel)
    // -------------------------------------------------------------------------

    public boolean cancelListing(Player actor, long auctionId, boolean adminForce) {
        AuctionListing current = plugin.getDatabase().getListingById(auctionId);
        if (current == null || !current.isActive()) {
            actor.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>✖ That listing is no longer active.</red>"));
            return false;
        }
        if (!adminForce && !current.sellerUuid().equals(actor.getUniqueId())) {
            actor.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>✖ That is not your listing.</red>"));
            return false;
        }
        if (!adminForce && current.bidCount() > 0) {
            actor.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>✖ You cannot cancel an auction that already has bids!</red>"));
            return false;
        }

        long now = System.currentTimeMillis();
        String reason = adminForce ? "Cancelled by Staff (" + actor.getName() + ")" : "Cancelled by You";
        AuctionListing cancelled = plugin.getDatabase().cancelListingAtomic(auctionId, adminForce, reason, now);
        if (cancelled == null) {
            actor.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>✖ Could not cancel listing (already sold or has bids).</red>"));
            return false;
        }

        // If admin force-cancelled a bid auction that had a top bidder, refund top bidder safely!
        if (adminForce && cancelled.bidCount() > 0 && cancelled.topBidderUuid() != null) {
            refundSafely(cancelled.topBidderUuid(), cancelled.topBidderName(), cancelled.currentPrice(), now);
            Player top = Bukkit.getPlayer(cancelled.topBidderUuid());
            if (top != null && top.isOnline()) {
                top.sendMessage(TextUtil.mm(plugin.getPrefix() + "<yellow>⚠ Auction #" + cancelled.id()
                        + " (<white>" + TextUtil.escape(cancelled.itemNamePlain()) + "</white>) was cancelled by staff. Your bid of <green>"
                        + TextUtil.formatMoney(cancelled.currentPrice()) + "</green> was refunded.</yellow>"));
            }
        }

        plugin.getDatabase().recordHistory(cancelled.id(), adminForce ? "ADMIN_CANCEL" : "CANCELLED",
                cancelled.sellerUuid(), cancelled.sellerName(), actor.getUniqueId(), actor.getName(),
                cancelled.itemNamePlain(), cancelled.amount(), cancelled.effectiveDisplayPrice(), 0.0, now);

        actor.sendMessage(TextUtil.mm(plugin.getPrefix() + "<yellow>✔ Cancelled listing #" + cancelled.id()
                + " (<white>" + TextUtil.escape(cancelled.itemNamePlain()) + "</white>). Item sent to Claim Box (/ah claim).</yellow>"));
        actor.playSound(actor.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.9f, 1.1f);
        return true;
    }

    // -------------------------------------------------------------------------
    // Claim Box (Safe Atomic Pickup)
    // -------------------------------------------------------------------------

    public boolean claimSingleItem(Player player, long claimId) {
        List<ClaimItem> list = plugin.getDatabase().getClaimItems(player.getUniqueId());
        ClaimItem target = list.stream().filter(c -> c.id() == claimId).findFirst().orElse(null);
        if (target == null) return false;
        ItemStack stack = ItemSerializer.fromBase64(target.itemBase64());
        if (stack == null) {
            plugin.getDatabase().takeClaimItemAtomic(claimId, player.getUniqueId());
            return false;
        }
        if (!hasInventorySpace(player, stack)) {
            player.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>✖ Your inventory is full! Free a slot before claiming.</red>"));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
            return false;
        }
        ClaimItem taken = plugin.getDatabase().takeClaimItemAtomic(claimId, player.getUniqueId());
        if (taken == null) return false;
        player.getInventory().addItem(stack);
        player.sendMessage(TextUtil.mm(plugin.getPrefix() + "<green>✔ Claimed <white>" + taken.amount() + "x "
                + TextUtil.escape(taken.itemNamePlain()) + "</white>!</green>"));
        player.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 1.0f, 1.2f);
        return true;
    }

    public int claimAll(Player player) {
        int claimed = 0;
        double money = claimPendingMoney(player);
        for (ClaimItem ci : plugin.getDatabase().getClaimItems(player.getUniqueId())) {
            ItemStack stack = ItemSerializer.fromBase64(ci.itemBase64());
            if (stack == null) continue;
            if (!hasInventorySpace(player, stack)) {
                player.sendMessage(TextUtil.mm(plugin.getPrefix() + "<yellow>⚠ Inventory full — stopped after claiming " + claimed + " item(s).</yellow>"));
                break;
            }
            if (plugin.getDatabase().takeClaimItemAtomic(ci.id(), player.getUniqueId()) != null) {
                player.getInventory().addItem(stack);
                claimed++;
            }
        }
        if (claimed > 0) {
            player.sendMessage(TextUtil.mm(plugin.getPrefix() + "<green>✔ Claimed <yellow>" + claimed + "</yellow> item(s) from your Claim Box!</green>"));
            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.8f, 1.4f);
        } else if (money <= 0.0) {
            player.sendMessage(TextUtil.mm(plugin.getPrefix() + "<gray>Nothing left to claim.</gray>"));
        }
        return claimed;
    }

    public double claimPendingMoney(Player player) {
        double bal = plugin.getDatabase().takeAllClaimMoneyAtomic(player.getUniqueId());
        if (bal <= 0.0) return 0.0;
        if (!plugin.getEconomy().deposit(player.getUniqueId(), bal)) {
            plugin.getDatabase().addClaimMoney(player.getUniqueId(), player.getName(), bal, System.currentTimeMillis());
            player.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>✖ Economy deposit failed; money kept safe in Claim Box.</red>"));
            return 0.0;
        }
        player.sendMessage(TextUtil.mm(plugin.getPrefix() + "<green>✔ Collected <yellow>" + TextUtil.formatMoney(bal)
                + "</yellow> from your Auction Wallet!</green>"));
        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.4f);
        return bal;
    }

    // -------------------------------------------------------------------------
    // Expiry Sweeper (Runs every 5 seconds)
    // -------------------------------------------------------------------------

    public void sweepExpired() {
        long now = System.currentTimeMillis();
        List<AuctionDatabase.SettledExpiry> settled = plugin.getDatabase().settleExpiredListings(now);
        for (AuctionDatabase.SettledExpiry se : settled) {
            AuctionListing a = se.listing();
            if (se.soldToWinner()) {
                double tax = computeSalesTax(a.currentPrice());
                double payout = Math.max(0.0, a.currentPrice() - tax);
                paySellerSafely(a.sellerUuid(), a.sellerName(), payout, a.itemNamePlain(), a.amount(), a.topBidderName(), now);
                plugin.getDatabase().recordHistory(a.id(), "SOLD_BID", a.sellerUuid(), a.sellerName(),
                        a.topBidderUuid(), a.topBidderName(), a.itemNamePlain(), a.amount(), a.currentPrice(), tax, now);

                Player winner = Bukkit.getPlayer(a.topBidderUuid());
                if (winner != null && winner.isOnline()) {
                    winner.sendMessage(TextUtil.mm(plugin.getPrefix() + "<green>★ You WON <white>" + a.amount() + "x "
                            + TextUtil.escape(a.itemNamePlain()) + "</white> for <yellow>" + TextUtil.formatMoney(a.currentPrice())
                            + "</yellow>! Run <aqua>/ah claim</aqua> to collect it.</green>"));
                    winner.playSound(winner.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.4f);
                }
            } else {
                plugin.getDatabase().recordHistory(a.id(), "EXPIRED", a.sellerUuid(), a.sellerName(),
                        null, null, a.itemNamePlain(), a.amount(), a.startPrice(), 0.0, now);
                Player seller = Bukkit.getPlayer(a.sellerUuid());
                if (seller != null && seller.isOnline()) {
                    seller.sendMessage(TextUtil.mm(plugin.getPrefix() + "<yellow>⏰ Your listing <white>"
                            + TextUtil.escape(a.itemNamePlain()) + "</white> expired. Reclaim it anytime via <aqua>/ah claim</aqua>.</yellow>"));
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // Filtering & Sorting for Browser GUI
    // -------------------------------------------------------------------------

    public List<AuctionListing> queryBrowseListings(AuctionCategory category, FilterMode filter, SortMode sort, String search) {
        long now = System.currentTimeMillis();
        String q = (search == null || search.isBlank()) ? null : search.trim().toLowerCase(Locale.ROOT);
        List<AuctionListing> all = plugin.getDatabase().getActiveListings();

        Comparator<AuctionListing> cmp = switch (sort) {
            case NEWEST -> Comparator.comparingLong(AuctionListing::createdAt).reversed();
            case LOWEST_PRICE -> Comparator.comparingDouble(AuctionListing::effectiveDisplayPrice);
            case HIGHEST_PRICE -> Comparator.comparingDouble(AuctionListing::effectiveDisplayPrice).reversed();
            case ENDING_SOON -> Comparator.comparingLong(AuctionListing::expiresAt);
            case MOST_BIDS -> Comparator.comparingInt(AuctionListing::bidCount).reversed()
                    .thenComparingLong(AuctionListing::createdAt).reversed();
        };

        return all.stream()
                .filter(a -> !a.isExpiredNow(now))
                .filter(a -> category == AuctionCategory.ALL || a.category() == category)
                .filter(a -> filter == FilterMode.ALL
                        || (filter == FilterMode.BIN_ONLY && a.mode() == AuctionMode.BIN)
                        || (filter == FilterMode.BID_ONLY && a.mode() == AuctionMode.BID))
                .filter(a -> q == null
                        || a.itemNamePlain().toLowerCase(Locale.ROOT).contains(q)
                        || a.materialName().toLowerCase(Locale.ROOT).contains(q)
                        || a.sellerName().toLowerCase(Locale.ROOT).contains(q))
                .sorted(cmp)
                .collect(Collectors.toList());
    }

    // -------------------------------------------------------------------------
    // Safe Payouts & Inventory Space Check
    // -------------------------------------------------------------------------

    private void paySellerSafely(UUID sellerUuid, String sellerName, double payout,
                                 String itemName, int amount, String buyerName, long nowMs) {
        if (payout <= 0) return;
        boolean deposited = plugin.getEconomy().deposit(sellerUuid, payout);
        if (!deposited) {
            plugin.getDatabase().addClaimMoney(sellerUuid, sellerName, payout, nowMs);
        }
        Player sellerOnline = Bukkit.getPlayer(sellerUuid);
        if (sellerOnline != null && sellerOnline.isOnline()) {
            sellerOnline.sendMessage(TextUtil.mm(plugin.getPrefix() + "<green>💰 <white>" + buyerName
                    + "</white> bought your <yellow>" + amount + "x " + TextUtil.escape(itemName)
                    + "</yellow>! You earned <green><bold>" + TextUtil.formatMoney(payout) + "</bold></green>"
                    + (deposited ? "" : " <aqua>(Saved in /ah claim)</aqua>") + ".</green>"));
            sellerOnline.playSound(sellerOnline.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.4f);
        }
    }

    private void refundSafely(UUID uuid, String name, double amount, long nowMs) {
        if (amount <= 0 || uuid == null) return;
        if (!plugin.getEconomy().deposit(uuid, amount)) {
            plugin.getDatabase().addClaimMoney(uuid, name, amount, nowMs);
        }
    }

    public static boolean hasInventorySpace(Player player, ItemStack item) {
        int needed = item.getAmount();
        int maxStack = item.getMaxStackSize();
        for (ItemStack slot : player.getInventory().getStorageContents()) {
            if (slot == null || slot.getType().isAir()) {
                return true;
            }
            if (slot.isSimilar(item) && slot.getAmount() < maxStack) {
                needed -= (maxStack - slot.getAmount());
                if (needed <= 0) return true;
            }
        }
        return false;
    }
}
