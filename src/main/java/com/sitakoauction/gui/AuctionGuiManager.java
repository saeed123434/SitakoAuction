package com.sitakoauction.gui;

import com.sitakoauction.SitakoAuctionPlugin;
import com.sitakoauction.model.AuctionBid;
import com.sitakoauction.model.AuctionCategory;
import com.sitakoauction.model.AuctionHistoryEntry;
import com.sitakoauction.model.AuctionListing;
import com.sitakoauction.model.AuctionMode;
import com.sitakoauction.model.ClaimItem;
import com.sitakoauction.model.FilterMode;
import com.sitakoauction.model.SellDraft;
import com.sitakoauction.model.SortMode;
import com.sitakoauction.util.ItemSerializer;
import com.sitakoauction.util.TextUtil;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.ShulkerBox;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.ItemMeta;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Builds every SitakoAuction menu with crisp Green/Gold styling, textured Player Heads,
 * live balances/timers, Shulker inspection, and zero-clutter controls.
 */
public class AuctionGuiManager {

    // Verified Minecraft-Heads Base64 textures (with automatic Material fallback if offline)
    private static final String HEAD_BROWSE = "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvZDVjNmRjMmJiZjUxYzM2Y2ZjNzcxNDU4NWE2YTU2ODNlZjJiMTRkNDdkOGZmNzE0NjU0YTg5M2Y1ZGE2MjIifX19";
    private static final String HEAD_SELL = "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvZDA0NzE5YjNiOTdkMTk1YTIwNTcxOGI2ZWUyMWY1Yzk1Y2FmYTE2N2U3YWJjYTg4YTIxNDg1YzM1NjI5YiJ9fX0=";
    private static final String HEAD_CLAIM = "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvNmM3ODk0NzFkZjZmNmM1MzE4YTBiYTRiZmY0YjU5OTBiNTQzMTQ3ZTliYzkzMmVmYjI3ZGM0OTRiYWE4In19fQ==";
    private static final String HEAD_BIDS = "eyJ0ZXh0dXJlcyI6eyJTS0lOIjp7InVybCI6Imh0dHA6Ly90ZXh0dXJlcy5taW5lY3JhZnQubmV0L3RleHR1cmUvZjJmM2EyZGZjZTBjM2RhYjdlZTEwZGIzODVlNTIyOWYxYTM5NTM0YThiYTI2NDYxNzhlMzdjNGQ5YjMifX19";

    private static final DateTimeFormatter TIME_FMT =
            DateTimeFormatter.ofPattern("MM/dd HH:mm").withZone(ZoneId.systemDefault());

    private final SitakoAuctionPlugin plugin;

    public AuctionGuiManager(SitakoAuctionPlugin plugin) {
        this.plugin = plugin;
    }

    // -------------------------------------------------------------------------
    // 1. HUB MENU (/ah — 27 slots)
    // -------------------------------------------------------------------------

    public void openHub(Player player) {
        AuctionMenuHolder holder = new AuctionMenuHolder(AuctionMenuHolder.Screen.HUB);
        Inventory inv = Bukkit.createInventory(holder, 27, TextUtil.mm("<gradient:#00FF5A:#FFD700><bold>✦ ᴀᴜᴄᴛɪᴏɴ ʜᴏᴜꜱᴇ ✦</bold></gradient>"));
        holder.setInventory(inv);

        fillBorder(inv, 27, Material.BLACK_STAINED_GLASS_PANE, Material.GRAY_STAINED_GLASS_PANE);

        int totalActive = plugin.getDatabase().getActiveListings().size();
        int myActive = plugin.getDatabase().countPlayerActiveListings(player.getUniqueId());
        int maxAllowed = plugin.getAuctionManager().getMaxListings(player);
        int claimItems = plugin.getDatabase().countClaimItems(player.getUniqueId());
        double claimMoney = plugin.getDatabase().getClaimMoney(player.getUniqueId());
        int myBids = plugin.getDatabase().getPlayerActiveBidListings(player.getUniqueId()).size();
        double bal = plugin.getEconomy().getBalance(player);

        // Slot 10: Browse Auctions
        inv.setItem(10, TextUtil.customHead(HEAD_BROWSE, Material.CHEST,
                "<gradient:#00FF5A:#FFD700><bold>✦ Browse Auctions</bold></gradient>",
                List.of(
                        "<gray>Explore items listed by players!</gray>",
                        "",
                        "<gray>• Live Listings: <green><bold>" + totalActive + "</bold></green></gray>",
                        "<gray>• Categories, Sort, Search & Shulker Preview</gray>",
                        "",
                        "<yellow>▸ Click to browse the market!</yellow>"
                )));

        // Slot 12: Sell an Item (/ah sell)
        String limitText = maxAllowed == Integer.MAX_VALUE ? "Unlimited" : String.valueOf(maxAllowed);
        inv.setItem(12, TextUtil.customHead(HEAD_SELL, Material.EMERALD,
                "<green><bold>💰 Sell an Item</bold></green>",
                List.of(
                        "<gray>Open the easy visual Sell GUI!</gray>",
                        "",
                        "<gray>• Supports <green>Buy-It-Now</green> & <gold>Bid Auctions</gold></gray>",
                        "<gray>• Your Slots: <yellow>" + myActive + " / " + limitText + "</yellow></gray>",
                        "<gray>• Quick Tip: <white>/ah sell <price></white></gray>",
                        "",
                        "<yellow>▸ Click to open Sell GUI!</yellow>"
                )));

        // Slot 14: My Listings & Claim Box
        boolean hasClaims = claimItems > 0 || claimMoney > 0.0;
        inv.setItem(14, TextUtil.customHead(HEAD_CLAIM, hasClaims ? Material.ENDER_CHEST : Material.BARREL,
                (hasClaims ? "<gold><bold>★ My Listings & Claims</bold></gold>" : "<aqua><bold>📦 My Listings & Claims</bold></aqua>"),
                List.of(
                        "<gray>Manage your active listings & collect</gray>",
                        "<gray>won auctions, expired items & earnings.</gray>",
                        "",
                        "<gray>• Active Listings: <yellow>" + myActive + "</yellow></gray>",
                        "<gray>• Unclaimed Items: " + (claimItems > 0 ? "<green><bold>" + claimItems + " READY!</bold></green>" : "<gray>0</gray>") + "</gray>",
                        "<gray>• Pending Wallet: " + (claimMoney > 0 ? "<gold><bold>" + TextUtil.formatMoney(claimMoney) + "</bold></gold>" : "<gray>$0</gray>") + "</gray>",
                        "",
                        "<yellow>▸ Left-Click: <white>Claim Box</white></yellow>",
                        "<aqua>▸ Right-Click: <white>My Active Listings</white></aqua>"
                )));

        // Slot 16: My Bids & History
        inv.setItem(16, TextUtil.customHead(HEAD_BIDS, Material.BOOK,
                "<light_purple><bold>🔨 My Bids & History</bold></light_purple>",
                List.of(
                        "<gray>Track auctions you're bidding on</gray>",
                        "<gray>and review your past trades.</gray>",
                        "",
                        "<gray>• Active Bid Auctions: <gold>" + myBids + "</gold></gray>",
                        "",
                        "<yellow>▸ Left-Click: <white>My Active Bids</white></yellow>",
                        "<aqua>▸ Right-Click: <white>Trade History</white></aqua>"
                )));

        // Bottom bar info
        inv.setItem(22, TextUtil.button(Material.GOLD_INGOT,
                "<gold><bold>✦ Your Balance: <green>" + TextUtil.formatMoney(bal) + "</green></bold></gold>",
                List.of(
                        "<gray>Listing Fee: <yellow>" + plugin.getConfig().getDouble("economy.listing-fee-percent", 1.0) + "%</yellow></gray>",
                        "<gray>Sales Tax: <yellow>" + plugin.getConfig().getDouble("economy.sales-tax-percent", 2.0) + "%</yellow></gray>"
                )));

        if (player.hasPermission("sitakoauction.admin")) {
            inv.setItem(26, TextUtil.button(Material.COMMAND_BLOCK,
                    "<red><bold>⚙ Admin Auction Logs</bold></red>",
                    List.of("<gray>View global trades & manage listings.</gray>", "<yellow>▸ Click to open</yellow>")));
        }

        player.openInventory(inv);
    }

    // -------------------------------------------------------------------------
    // 2. AUCTION BROWSER (54 slots — 36 items + Category Row + Control Row)
    // -------------------------------------------------------------------------

    public void openBrowse(Player player, AuctionCategory category, FilterMode filter, SortMode sort, String search, int page) {
        AuctionMenuHolder holder = new AuctionMenuHolder(AuctionMenuHolder.Screen.BROWSE);
        holder.setCategory(category);
        holder.setFilterMode(filter);
        holder.setSortMode(sort);
        holder.setSearchQuery(search);

        List<AuctionListing> listings = plugin.getAuctionManager().queryBrowseListings(category, filter, sort, search);
        int perPage = 36;
        int totalPages = Math.max(1, (int) Math.ceil(listings.size() / (double) perPage));
        int safePage = Math.max(0, Math.min(page, totalPages - 1));
        holder.setPage(safePage);

        String title = "<gradient:#00FF5A:#FFD700><bold>✦ ᴀʜ ʙʀᴏᴡꜱᴇ</bold></gradient> <dark_gray>(" + (safePage + 1) + "/" + totalPages + ")</dark_gray>";
        if (search != null && !search.isBlank()) {
            title += " <aqua>[" + TextUtil.escape(search) + "]</aqua>";
        }

        Inventory inv = Bukkit.createInventory(holder, 54, TextUtil.mm(title));
        holder.setInventory(inv);

        long now = System.currentTimeMillis();
        int start = safePage * perPage;
        for (int i = 0; i < perPage; i++) {
            int idx = start + i;
            if (idx >= listings.size()) break;
            AuctionListing a = listings.get(idx);
            inv.setItem(i, renderListingCard(a, player, now));
            holder.getSlotToId().put(i, a.id());
        }

        if (listings.isEmpty()) {
            inv.setItem(13, TextUtil.button(Material.PAPER,
                    "<yellow><bold>No Listings Found</bold></yellow>",
                    List.of(
                            "<gray>No active auctions match your filters.</gray>",
                            "<gray>Click <green>Sell an Item</green> below to list yours!</gray>"
                    )));
        }

        // Row 5 (slots 36-43): 8 Categories + slot 44 Glass
        AuctionCategory[] cats = AuctionCategory.values();
        for (int i = 0; i < cats.length && i < 8; i++) {
            AuctionCategory c = cats[i];
            boolean selected = c == category;
            inv.setItem(36 + i, TextUtil.button(
                    selected ? Material.LIME_STAINED_GLASS_PANE : c.getIcon(),
                    (selected ? "<green><bold>✔ " : "<gray>") + c.getLabel() + (selected ? "</bold></green>" : "</gray>"),
                    List.of(selected ? "<green>Currently selected</green>" : "<yellow>▸ Click to filter</yellow>")
            ));
        }
        inv.setItem(44, TextUtil.glass(Material.BLACK_STAINED_GLASS_PANE));

        // Row 6 (slots 45-53): Navigation & Controls
        inv.setItem(45, TextUtil.button(Material.ARROW, "<yellow>◀ Back to Hub</yellow>", List.of("<gray>Return to /ah main menu</gray>")));
        inv.setItem(46, safePage > 0
                ? TextUtil.button(Material.SPECTRAL_ARROW, "<green>◀ Previous Page</green>", List.of("<gray>Page " + safePage + "</gray>"))
                : TextUtil.glass(Material.GRAY_STAINED_GLASS_PANE));

        inv.setItem(47, TextUtil.button(Material.HOPPER,
                "<gold><bold>⇅ Sort: <yellow>" + sort.getLabel() + "</yellow></bold></gold>",
                List.of("<gray>Click to cycle sort order:</gray>",
                        "<dark_gray>• Newest / Lowest / Highest / Ending / Bids</dark_gray>")));

        inv.setItem(48, TextUtil.button(Material.COMPARATOR,
                "<aqua><bold>⚡ Type: <white>" + filter.getLabel() + "</white></bold></aqua>",
                List.of("<gray>Click to switch:</gray>", "<gray>All → Buy-It-Now → Bid Auctions</gray>")));

        inv.setItem(49, TextUtil.button(Material.EMERALD,
                "<green><bold>＋ Sell an Item</bold></green>",
                List.of("<gray>Open the interactive Sell GUI!</gray>", "<yellow>▸ Click to list an item</yellow>")));

        inv.setItem(50, TextUtil.button(Material.OAK_SIGN,
                "<yellow><bold>🔍 Search" + (search != null && !search.isBlank() ? ": <white>" + TextUtil.escape(search) + "</white>" : "") + "</bold></yellow>",
                List.of(
                        "<yellow>▸ Left-Click: <white>Type keyword in chat</white></yellow>",
                        "<red>▸ Right-Click: <white>Clear search filter</white></red>"
                )));

        int claims = plugin.getDatabase().countClaimItems(player.getUniqueId());
        inv.setItem(51, TextUtil.button(claims > 0 ? Material.ENDER_CHEST : Material.CHEST,
                "<gold><bold>📦 Claim Box" + (claims > 0 ? " <green>(" + claims + ")</green>" : "") + "</bold></gold>",
                List.of("<gray>Collect won or expired items.</gray>", "<yellow>▸ Click to open</yellow>")));

        inv.setItem(52, safePage + 1 < totalPages
                ? TextUtil.button(Material.SPECTRAL_ARROW, "<green>Next Page ▶</green>", List.of("<gray>Page " + (safePage + 2) + "</gray>"))
                : TextUtil.glass(Material.GRAY_STAINED_GLASS_PANE));

        inv.setItem(53, TextUtil.button(Material.SUNFLOWER, "<green>↻ Refresh</green>", List.of("<gray>Reload latest listings</gray>")));

        player.openInventory(inv);
    }

    // -------------------------------------------------------------------------
    // 3. INTERACTIVE SELL GUI (/ah sell — 45 slots, Zero-Loss Inventory Reference!)
    // -------------------------------------------------------------------------

    public void openSellGui(Player player, SellDraft draft) {
        AuctionMenuHolder holder = new AuctionMenuHolder(AuctionMenuHolder.Screen.SELL);
        Inventory inv = Bukkit.createInventory(holder, 45,
                TextUtil.mm("<gradient:#00FF5A:#FFD700><bold>✦ ꜱᴇʟʟ ɪᴛᴇᴍ ɢᴜɪ ✦</bold></gradient>"));
        holder.setInventory(inv);

        fillBorder(inv, 45, Material.BLACK_STAINED_GLASS_PANE, Material.GRAY_STAINED_GLASS_PANE);

        // Slot 13: Preview of selected item (item NEVER leaves player's inventory until Confirm!)
        if (draft.getPreviewSnapshot() != null && !draft.getPreviewSnapshot().getType().isAir()) {
            ItemStack preview = draft.getPreviewSnapshot().clone();
            ItemMeta meta = preview.getItemMeta();
            if (meta != null) {
                List<Component> lore = meta.lore() != null ? new ArrayList<>(meta.lore()) : new ArrayList<>();
                lore.add(Component.empty());
                lore.add(TextUtil.gui("<dark_gray>━━━━━━━━━━━━━━━━━━━━━━</dark_gray>"));
                lore.add(TextUtil.gui("<green>✔ Selected for Listing</green>"));
                lore.add(TextUtil.gui("<gray>Click any other item in your</gray>"));
                lore.add(TextUtil.gui("<gray>inventory below to swap it!</gray>"));
                meta.lore(lore);
                preview.setItemMeta(meta);
            }
            inv.setItem(13, preview);
        } else {
            inv.setItem(13, TextUtil.button(Material.LIGHT_GRAY_STAINED_GLASS_PANE,
                    "<yellow><bold>⬇ Click Any Item In Your Inventory ⬇</bold></yellow>",
                    List.of(
                            "<gray>Your item stays safely in your</gray>",
                            "<gray>inventory until you click <green>Confirm</green>!</gray>"
                    )));
        }

        // Slot 10: Mode Toggle (Buy-It-Now vs Bid Auction)
        boolean isBin = draft.getMode() == AuctionMode.BIN;
        inv.setItem(10, TextUtil.button(isBin ? Material.EMERALD_BLOCK : Material.GOLD_BLOCK,
                "<bold>Mode: " + draft.getMode().getBadge() + "</bold>",
                List.of(
                        isBin ? "<gray>Players buy immediately at your fixed price.</gray>"
                              : "<gray>Players bid against each other until time ends!</gray>",
                        "",
                        "<yellow>▸ Click to switch to " + (isBin ? "<gold>Bid Auction</gold>" : "<green>Buy-It-Now</green>") + "</yellow>"
                )));

        // Slot 16: Duration Selector
        inv.setItem(16, TextUtil.button(Material.CLOCK,
                "<aqua><bold>⏱ Duration: <yellow>" + draft.getDurationHours() + " Hours</yellow></bold></aqua>",
                List.of(
                        "<gray>How long your item stays listed.</gray>",
                        "<gray>Presets: <white>" + plugin.getAuctionManager().getDurationPresets() + "h</white></gray>",
                        "",
                        "<yellow>▸ Click to cycle duration</yellow>"
                )));

        // Row 3 (slots 19..25): Easy Price Controls (Quick +/- buttons + Type Custom Price in center!)
        inv.setItem(19, TextUtil.button(Material.RED_STAINED_GLASS_PANE, "<red><bold>- $10,000</bold></red>",
                List.of("<gray>Decrease price by $10K</gray>")));
        inv.setItem(20, TextUtil.button(Material.ORANGE_STAINED_GLASS_PANE, "<red><bold>- $1,000</bold></red>",
                List.of("<gray>Decrease price by $1K</gray>")));

        double fee = plugin.getAuctionManager().computeListingFee(draft.getPrice());
        double tax = plugin.getAuctionManager().computeSalesTax(draft.getPrice());
        inv.setItem(22, TextUtil.button(Material.NAME_TAG,
                "<gold><bold>💵 Price: <green>" + TextUtil.formatMoney(draft.getPrice()) + "</green></bold></gold>",
                List.of(
                        "<gray>Listing Fee: <yellow>" + TextUtil.formatMoney(fee) + "</yellow></gray>",
                        "<gray>Est. Payout after Tax: <green>" + TextUtil.formatMoney(Math.max(0, draft.getPrice() - tax)) + "</green></gray>",
                        "",
                        "<yellow>▸ Click to type exact price in chat!</yellow>",
                        "<gray>(Supports <white>5000</white>, <white>50k</white>, <white>1.5m</white>)</gray>"
                )));

        inv.setItem(24, TextUtil.button(Material.LIME_STAINED_GLASS_PANE, "<green><bold>+ $1,000</bold></green>",
                List.of("<gray>Increase price by $1K</gray>")));
        inv.setItem(25, TextUtil.button(Material.GREEN_STAINED_GLASS_PANE, "<green><bold>+ $10,000</bold></green>",
                List.of("<gray>Increase price by $10K</gray>", "<gray>Shift-Click: <green>+ $100,000</green></gray>")));

        // Row 4/5: Cancel & Confirm & List
        inv.setItem(36, TextUtil.button(Material.RED_DYE, "<red><bold>✖ Cancel & Back</bold></red>",
                List.of("<gray>Return to Auction Hub</gray>")));

        boolean ready = draft.getSourceSlot() >= 0 && draft.getPreviewSnapshot() != null;
        inv.setItem(40, TextUtil.button(ready ? Material.LIME_DYE : Material.GRAY_DYE,
                ready ? "<green><bold>✔ CONFIRM & LIST ITEM</bold></green>" : "<gray><bold>Select an Item First</bold></gray>",
                List.of(
                        "<gray>Item: <white>" + (ready ? draft.getPreviewSnapshot().getAmount() + "x " + TextUtil.escape(TextUtil.extractItemPlainName(draft.getPreviewSnapshot())) : "None") + "</white></gray>",
                        "<gray>Mode: " + draft.getMode().getBadge() + "</gray>",
                        "<gray>Price: <yellow>" + TextUtil.formatMoney(draft.getPrice()) + "</yellow></gray>",
                        "<gray>Duration: <aqua>" + draft.getDurationHours() + "h</aqua></gray>",
                        "<gray>Upfront Fee: <gold>" + TextUtil.formatMoney(fee) + "</gold></gray>",
                        "",
                        ready ? "<green>▸ Click to publish on /ah!</green>" : "<red>Click an item in your inventory first.</red>"
                )));

        inv.setItem(44, TextUtil.button(Material.CHEST, "<yellow>Browse Market ▶</yellow>",
                List.of("<gray>Jump to Auction Browser</gray>")));

        player.openInventory(inv);
    }

    // -------------------------------------------------------------------------
    // 4. INSPECT / BUY / BID CONFIRMATION GUI (27 slots)
    // -------------------------------------------------------------------------

    public void openInspect(Player player, long auctionId) {
        AuctionListing a = plugin.getDatabase().getListingById(auctionId);
        if (a == null || !a.isActive()) {
            player.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>✖ That listing is no longer available.</red>"));
            openBrowse(player, AuctionCategory.ALL, FilterMode.ALL, SortMode.NEWEST, null, 0);
            return;
        }

        AuctionMenuHolder holder = new AuctionMenuHolder(AuctionMenuHolder.Screen.INSPECT);
        holder.setTargetAuctionId(auctionId);

        Inventory inv = Bukkit.createInventory(holder, 27,
                TextUtil.mm(a.mode() == AuctionMode.BIN
                        ? "<green><bold>✦ Confirm Purchase ✦</bold></green>"
                        : "<gold><bold>✦ Inspect & Place Bid ✦</bold></gold>"));
        holder.setInventory(inv);
        fillBorder(inv, 27, Material.BLACK_STAINED_GLASS_PANE, Material.GRAY_STAINED_GLASS_PANE);

        long now = System.currentTimeMillis();
        ItemStack raw = ItemSerializer.fromBase64(a.itemBase64());
        inv.setItem(13, renderListingCard(a, player, now));

        boolean isOwner = a.sellerUuid().equals(player.getUniqueId());
        boolean isShulker = raw != null && raw.getItemMeta() instanceof BlockStateMeta bsm && bsm.getBlockState() instanceof ShulkerBox;

        if (isShulker) {
            inv.setItem(4, TextUtil.button(Material.SHULKER_BOX,
                    "<light_purple><bold>👁 Preview Shulker Contents</bold></light_purple>",
                    List.of("<gray>Inspect every item inside this Shulker</gray>",
                            "<gray>safely before buying or bidding!</gray>",
                            "<yellow>▸ Click to preview</yellow>")));
        }

        if (isOwner) {
            inv.setItem(11, TextUtil.button(Material.BARRIER,
                    "<red><bold>✖ Cancel Your Listing</bold></red>",
                    List.of(
                            a.bidCount() > 0 ? "<red>Cannot cancel: already has bids!</red>"
                                             : "<gray>Cancels listing and sends item to /ah claim.</gray>",
                            a.bidCount() > 0 ? "" : "<yellow>▸ Click to cancel</yellow>"
                    )));
        } else if (a.mode() == AuctionMode.BIN) {
            double bal = plugin.getEconomy().getBalance(player);
            boolean canAfford = bal >= a.startPrice();
            inv.setItem(11, TextUtil.button(canAfford ? Material.LIME_DYE : Material.RED_DYE,
                    canAfford ? "<green><bold>✔ CONFIRM BUY NOW</bold></green>" : "<red><bold>✖ Not Enough Money</bold></red>",
                    List.of(
                            "<gray>Price: <yellow>" + TextUtil.formatMoney(a.startPrice()) + "</yellow></gray>",
                            "<gray>Your Balance: <white>" + TextUtil.formatMoney(bal) + "</white></gray>",
                            canAfford ? "<gray>After Purchase: <green>" + TextUtil.formatMoney(bal - a.startPrice()) + "</green></gray>"
                                      : "<red>Missing: " + TextUtil.formatMoney(a.startPrice() - bal) + "</red>",
                            "",
                            canAfford ? "<green>▸ Click to purchase immediately!</green>" : "<red>Insufficient funds.</red>"
                    )));
        } else {
            // BID AUCTION
            double minNext = plugin.getAuctionManager().computeMinNextBid(a);
            double bal = plugin.getEconomy().getBalance(player);
            boolean canBid = bal >= minNext;
            inv.setItem(11, TextUtil.button(canBid ? Material.GOLD_INGOT : Material.RED_DYE,
                    "<gold><bold>🔨 Quick Bid: <yellow>" + TextUtil.formatMoney(minNext) + "</yellow></bold></gold>",
                    List.of(
                            "<gray>Current Bid: <yellow>" + TextUtil.formatMoney(a.effectiveDisplayPrice()) + "</yellow></gray>",
                            "<gray>Top Bidder: <aqua>" + (a.topBidderName() != null ? a.topBidderName() : "None yet") + "</aqua></gray>",
                            "<gray>Total Bids: <white>" + a.bidCount() + "</white></gray>",
                            "",
                            canBid ? "<green>▸ Click to place minimum bid!</green>" : "<red>Need " + TextUtil.formatMoney(minNext) + "</red>"
                    )));

            inv.setItem(15, TextUtil.button(Material.NAME_TAG,
                    "<yellow><bold>✎ Custom Bid Amount</bold></yellow>",
                    List.of(
                            "<gray>Enter a custom bid >= <yellow>" + TextUtil.formatMoney(minNext) + "</yellow></gray>",
                            "<yellow>▸ Click to type bid in chat</yellow>"
                    )));

            // Show last 5 bids in slot 22
            List<AuctionBid> recent = plugin.getDatabase().getBidsForAuction(a.id(), 5);
            List<String> bidLore = new ArrayList<>();
            if (recent.isEmpty()) {
                bidLore.add("<gray>No bids placed yet. Be the first!</gray>");
            } else {
                int rank = 1;
                for (AuctionBid b : recent) {
                    bidLore.add("<gold>#" + rank++ + "</gold> <white>" + b.bidderName() + "</white> <gray>-</gray> <green>"
                            + TextUtil.formatMoney(b.amount()) + "</green>");
                }
            }
            inv.setItem(22, TextUtil.button(Material.WRITABLE_BOOK, "<aqua><bold>📜 Bid History</bold></aqua>", bidLore));
        }

        if (a.mode() == AuctionMode.BIN || isOwner) {
            inv.setItem(15, TextUtil.button(Material.RED_DYE, "<red><bold>◀ Go Back</bold></red>",
                    List.of("<gray>Return to Auction Browser</gray>")));
        }

        inv.setItem(18, TextUtil.button(Material.ARROW, "<yellow>◀ Back to Browse</yellow>", List.of("<gray>Return to listings</gray>")));

        if (player.hasPermission("sitakoauction.admin") && !isOwner) {
            inv.setItem(26, TextUtil.button(Material.TNT,
                    "<red><bold>⚠ Staff Force-Cancel</bold></red>",
                    List.of("<gray>Cancels listing, returns item to seller</gray>",
                            "<gray>and refunds any top bidder.</gray>",
                            "<red>▸ Click to force-cancel</red>")));
        }

        player.openInventory(inv);
    }

    // -------------------------------------------------------------------------
    // 5. SHULKER ANTI-SCAM PREVIEW GUI (36 slots: 27 contents + Back bar)
    // -------------------------------------------------------------------------

    public void openShulkerPreview(Player player, long auctionId) {
        AuctionListing a = plugin.getDatabase().getListingById(auctionId);
        if (a == null) {
            openHub(player);
            return;
        }
        ItemStack raw = ItemSerializer.fromBase64(a.itemBase64());
        if (raw == null || !(raw.getItemMeta() instanceof BlockStateMeta bsm) || !(bsm.getBlockState() instanceof ShulkerBox box)) {
            openInspect(player, auctionId);
            return;
        }

        AuctionMenuHolder holder = new AuctionMenuHolder(AuctionMenuHolder.Screen.SHULKER_PREVIEW);
        holder.setTargetAuctionId(auctionId);
        Inventory inv = Bukkit.createInventory(holder, 36,
                TextUtil.mm("<light_purple><bold>👁 Shulker Preview</bold></light_purple> <dark_gray>(Read-Only)</dark_gray>"));
        holder.setInventory(inv);

        ItemStack[] contents = box.getInventory().getContents();
        for (int i = 0; i < Math.min(27, contents.length); i++) {
            if (contents[i] != null && !contents[i].getType().isAir()) {
                inv.setItem(i, contents[i].clone());
            }
        }
        for (int i = 27; i < 36; i++) inv.setItem(i, TextUtil.glass(Material.BLACK_STAINED_GLASS_PANE));
        inv.setItem(31, TextUtil.button(Material.ARROW, "<yellow><bold>◀ Back to Inspect</bold></yellow>",
                List.of("<gray>Return to buy/bid screen</gray>")));

        player.openInventory(inv);
    }

    // -------------------------------------------------------------------------
    // 6. MY ACTIVE LISTINGS (54 slots)
    // -------------------------------------------------------------------------

    public void openMyListings(Player player) {
        AuctionMenuHolder holder = new AuctionMenuHolder(AuctionMenuHolder.Screen.MY_LISTINGS);
        Inventory inv = Bukkit.createInventory(holder, 54,
                TextUtil.mm("<aqua><bold>✦ ᴍʏ ᴀᴄᴛɪᴠᴇ ʟɪꜱᴛɪɴɢꜱ ✦</bold></aqua>"));
        holder.setInventory(inv);

        List<AuctionListing> mine = plugin.getDatabase().getPlayerActiveListings(player.getUniqueId());
        long now = System.currentTimeMillis();
        for (int i = 0; i < Math.min(45, mine.size()); i++) {
            AuctionListing a = mine.get(i);
            inv.setItem(i, renderListingCard(a, player, now));
            holder.getSlotToId().put(i, a.id());
        }
        if (mine.isEmpty()) {
            inv.setItem(22, TextUtil.button(Material.PAPER, "<yellow>No Active Listings</yellow>",
                    List.of("<gray>Click <green>Sell an Item</green> to list something!</gray>")));
        }

        for (int i = 45; i < 54; i++) inv.setItem(i, TextUtil.glass(Material.BLACK_STAINED_GLASS_PANE));
        inv.setItem(45, TextUtil.button(Material.ARROW, "<yellow>◀ Back to Hub</yellow>", List.of()));
        inv.setItem(49, TextUtil.button(Material.EMERALD, "<green><bold>＋ Sell New Item</bold></green>", List.of()));
        inv.setItem(53, TextUtil.button(Material.ENDER_CHEST, "<gold>📦 Open Claim Box ▶</gold>", List.of()));
        player.openInventory(inv);
    }

    // -------------------------------------------------------------------------
    // 7. CLAIM BOX / EXPIRED / WON ITEMS (54 slots)
    // -------------------------------------------------------------------------

    public void openClaimBox(Player player) {
        AuctionMenuHolder holder = new AuctionMenuHolder(AuctionMenuHolder.Screen.CLAIM_BOX);
        Inventory inv = Bukkit.createInventory(holder, 54,
                TextUtil.mm("<gold><bold>✦ ᴄʟᴀɪᴍ ʙᴏx & ᴇxᴘɪʀᴇᴅ ✦</bold></gold>"));
        holder.setInventory(inv);

        List<ClaimItem> claims = plugin.getDatabase().getClaimItems(player.getUniqueId());
        double pendingMoney = plugin.getDatabase().getClaimMoney(player.getUniqueId());

        for (int i = 0; i < Math.min(45, claims.size()); i++) {
            ClaimItem ci = claims.get(i);
            ItemStack item = ItemSerializer.fromBase64(ci.itemBase64());
            if (item == null) item = new ItemStack(Material.BARRIER);
            ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                List<Component> lore = meta.lore() != null ? new ArrayList<>(meta.lore()) : new ArrayList<>();
                lore.add(Component.empty());
                lore.add(TextUtil.gui("<dark_gray>━━━━━━━━━━━━━━━━━━━━━━</dark_gray>"));
                lore.add(TextUtil.gui("<gray>Status: <yellow>" + TextUtil.escape(ci.reason()) + "</yellow></gray>"));
                lore.add(TextUtil.gui("<green>▸ Click to collect into inventory!</green>"));
                meta.lore(lore);
                item.setItemMeta(meta);
            }
            inv.setItem(i, item);
            holder.getSlotToId().put(i, ci.id());
        }

        if (claims.isEmpty() && pendingMoney <= 0.0) {
            inv.setItem(22, TextUtil.button(Material.LIME_STAINED_GLASS_PANE,
                    "<green><bold>✔ Claim Box Empty!</bold></green>",
                    List.of("<gray>Won auctions, expired items, and</gray>", "<gray>pending payouts appear here safely.</gray>")));
        }

        for (int i = 45; i < 54; i++) inv.setItem(i, TextUtil.glass(Material.BLACK_STAINED_GLASS_PANE));
        inv.setItem(45, TextUtil.button(Material.ARROW, "<yellow>◀ Back to Hub</yellow>", List.of()));
        if (pendingMoney > 0.0) {
            inv.setItem(48, TextUtil.button(Material.GOLD_BLOCK,
                    "<gold><bold>💰 Collect Wallet: <green>" + TextUtil.formatMoney(pendingMoney) + "</green></bold></gold>",
                    List.of("<yellow>▸ Click to deposit to your balance!</yellow>")));
        }
        inv.setItem(49, TextUtil.button(Material.HOPPER_MINECART,
                "<green><bold>✔ Claim All Items & Money</bold></green>",
                List.of("<gray>Collects everything that fits in your inventory.</gray>")));
        inv.setItem(53, TextUtil.button(Material.CHEST, "<aqua>My Active Listings ▶</aqua>", List.of()));
        player.openInventory(inv);
    }

    // -------------------------------------------------------------------------
    // 8. MY ACTIVE BIDS (54 slots)
    // -------------------------------------------------------------------------

    public void openMyBids(Player player) {
        AuctionMenuHolder holder = new AuctionMenuHolder(AuctionMenuHolder.Screen.MY_BIDS);
        Inventory inv = Bukkit.createInventory(holder, 54,
                TextUtil.mm("<light_purple><bold>✦ ᴍʏ ᴀᴄᴛɪᴠᴇ ʙɪᴅꜱ ✦</bold></light_purple>"));
        holder.setInventory(inv);

        List<AuctionListing> bids = plugin.getDatabase().getPlayerActiveBidListings(player.getUniqueId());
        long now = System.currentTimeMillis();
        for (int i = 0; i < Math.min(45, bids.size()); i++) {
            AuctionListing a = bids.get(i);
            inv.setItem(i, renderListingCard(a, player, now));
            holder.getSlotToId().put(i, a.id());
        }
        if (bids.isEmpty()) {
            inv.setItem(22, TextUtil.button(Material.PAPER, "<yellow>No Active Bids</yellow>",
                    List.of("<gray>Bid auctions you participate in show up here!</gray>")));
        }
        for (int i = 45; i < 54; i++) inv.setItem(i, TextUtil.glass(Material.BLACK_STAINED_GLASS_PANE));
        inv.setItem(45, TextUtil.button(Material.ARROW, "<yellow>◀ Back to Hub</yellow>", List.of()));
        inv.setItem(53, TextUtil.button(Material.BOOK, "<aqua>Trade History ▶</aqua>", List.of()));
        player.openInventory(inv);
    }

    // -------------------------------------------------------------------------
    // 9. TRADE HISTORY & ADMIN GLOBAL LOGS (54 slots)
    // -------------------------------------------------------------------------

    public void openHistory(Player player, boolean adminGlobal) {
        AuctionMenuHolder holder = new AuctionMenuHolder(
                adminGlobal ? AuctionMenuHolder.Screen.ADMIN_LOGS : AuctionMenuHolder.Screen.HISTORY);
        Inventory inv = Bukkit.createInventory(holder, 54,
                TextUtil.mm(adminGlobal
                        ? "<red><bold>⚙ ɢʟᴏʙᴀʟ ᴀᴜᴄᴛɪᴏɴ ʟᴏɢꜱ ⚙</bold></red>"
                        : "<gold><bold>✦ ᴍʏ ᴛʀᴀᴅᴇ ʜɪꜱᴛᴏʀʏ ✦</bold></gold>"));
        holder.setInventory(inv);

        List<AuctionHistoryEntry> entries = adminGlobal
                ? plugin.getDatabase().getGlobalHistory(45)
                : plugin.getDatabase().getPlayerHistory(player.getUniqueId(), 45);

        for (int i = 0; i < Math.min(45, entries.size()); i++) {
            AuctionHistoryEntry e = entries.get(i);
            Material icon = switch (e.eventType()) {
                case "SOLD_BIN", "SOLD_BID" -> Material.EMERALD;
                case "LISTED" -> Material.PAPER;
                case "EXPIRED" -> Material.CLOCK;
                default -> Material.BARRIER;
            };
            inv.setItem(i, TextUtil.button(icon,
                    "<yellow>#" + e.auctionId() + " <white>" + e.amount() + "x " + TextUtil.escape(e.itemNamePlain()) + "</white></yellow>",
                    List.of(
                            "<gray>Event: <aqua>" + e.eventType() + "</aqua></gray>",
                            "<gray>Seller: <white>" + e.sellerName() + "</white></gray>",
                            e.buyerName() != null ? "<gray>Buyer/Actor: <green>" + e.buyerName() + "</green></gray>" : "<gray>Buyer: <dark_gray>-</dark_gray></gray>",
                            "<gray>Price: <gold>" + TextUtil.formatMoney(e.price()) + "</gold> <dark_gray>(Fee/Tax: " + TextUtil.formatMoney(e.taxPaid()) + ")</dark_gray></gray>",
                            "<gray>Time: <white>" + TIME_FMT.format(Instant.ofEpochMilli(e.createdAt())) + "</white></gray>"
                    )));
        }

        for (int i = 45; i < 54; i++) inv.setItem(i, TextUtil.glass(Material.BLACK_STAINED_GLASS_PANE));
        inv.setItem(45, TextUtil.button(Material.ARROW, "<yellow>◀ Back to Hub</yellow>", List.of()));
        player.openInventory(inv);
    }

    // -------------------------------------------------------------------------
    // Listing Card Renderer (Preserves Original Custom Lore + Adds Clean Footer)
    // -------------------------------------------------------------------------

    private ItemStack renderListingCard(AuctionListing a, Player viewer, long now) {
        ItemStack stack = ItemSerializer.fromBase64(a.itemBase64());
        if (stack == null || stack.getType().isAir()) {
            stack = new ItemStack(Material.BARRIER);
        }
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            List<Component> lore = meta.lore() != null ? new ArrayList<>(meta.lore()) : new ArrayList<>();
            lore.add(Component.empty());
            lore.add(TextUtil.gui("<dark_gray>━━━━━━━━━━━━━━━━━━━━━━━━</dark_gray>"));
            lore.add(TextUtil.gui("<gray>Mode: " + a.mode().getBadge() + "</gray>"));
            lore.add(TextUtil.gui("<gray>Seller: <white>" + TextUtil.escape(a.sellerName()) + "</white></gray>"));
            if (a.mode() == AuctionMode.BIN) {
                lore.add(TextUtil.gui("<gray>Buy Now: <green><bold>" + TextUtil.formatMoney(a.startPrice()) + "</bold></green></gray>"));
            } else {
                lore.add(TextUtil.gui("<gray>" + (a.bidCount() > 0 ? "Top Bid: " : "Starting Bid: ")
                        + "<gold><bold>" + TextUtil.formatMoney(a.effectiveDisplayPrice()) + "</bold></gold> <dark_gray>(" + a.bidCount() + " bids)</dark_gray></gray>"));
                if (a.topBidderName() != null) {
                    boolean isLeading = viewer.getUniqueId().equals(a.topBidderUuid());
                    lore.add(TextUtil.gui("<gray>Top Bidder: " + (isLeading ? "<green><bold>YOU (Winning!)</bold></green>" : "<aqua>" + TextUtil.escape(a.topBidderName()) + "</aqua>") + "</gray>"));
                }
            }
            lore.add(TextUtil.gui("<gray>Ends In: <yellow>⏱ " + TextUtil.formatDurationRemaining(a.expiresAt(), now) + "</yellow></gray>"));
            lore.add(Component.empty());
            if (a.sellerUuid().equals(viewer.getUniqueId())) {
                lore.add(TextUtil.gui("<aqua>▸ Click to inspect or cancel</aqua>"));
            } else {
                lore.add(TextUtil.gui(a.mode() == AuctionMode.BIN
                        ? "<green>▸ Click to inspect & buy!</green>"
                        : "<gold>▸ Click to inspect & bid!</gold>"));
            }
            meta.lore(lore);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    private void fillBorder(Inventory inv, int size, Material borderMat, Material innerMat) {
        ItemStack border = TextUtil.glass(borderMat);
        ItemStack inner = TextUtil.glass(innerMat);
        int rows = size / 9;
        for (int i = 0; i < size; i++) {
            int r = i / 9;
            int c = i % 9;
            boolean isEdge = r == 0 || r == rows - 1 || c == 0 || c == 8;
            inv.setItem(i, isEdge ? border : inner);
        }
    }
}
