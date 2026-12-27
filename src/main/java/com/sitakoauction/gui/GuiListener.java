package com.sitakoauction.gui;

import com.sitakoauction.SitakoAuctionPlugin;
import com.sitakoauction.model.AuctionCategory;
import com.sitakoauction.model.AuctionListing;
import com.sitakoauction.model.AuctionMode;
import com.sitakoauction.model.FilterMode;
import com.sitakoauction.model.SellDraft;
import com.sitakoauction.model.SortMode;
import com.sitakoauction.util.TextUtil;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.List;

/**
 * Strict anti-dupe GUI click/drag/swap guard & click router for all SitakoAuction screens,
 * plus friendly join reminders when unclaimed items or earnings are waiting.
 */
public class GuiListener implements Listener {

    private final SitakoAuctionPlugin plugin;

    public GuiListener(SitakoAuctionPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof AuctionMenuHolder) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof AuctionMenuHolder holder)) return;

        // ALWAYS cancel first — blocks shift-click, number-key hotbar swap, offhand swap, double-click, drop!
        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player player)) return;
        int rawSlot = event.getRawSlot();
        if (rawSlot < 0) return;

        // Special case: in SELL GUI, clicking a slot in the player's bottom inventory selects that item!
        if (holder.getScreen() == AuctionMenuHolder.Screen.SELL && rawSlot >= top.getSize()) {
            ItemStack clicked = event.getCurrentItem();
            if (clicked == null || clicked.getType().isAir()) return;
            int invSlot = event.getSlot();
            SellDraft draft = plugin.getAuctionManager().getOrCreateDraft(player);
            draft.setSourceSlot(invSlot);
            draft.setPreviewSnapshot(clicked);
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.3f);
            plugin.getGuiManager().openSellGui(player, draft);
            return;
        }

        // Ignore bottom inventory clicks on all other menus
        if (rawSlot >= top.getSize()) return;

        switch (holder.getScreen()) {
            case HUB -> handleHubClick(player, rawSlot, event.isRightClick());
            case BROWSE -> handleBrowseClick(player, holder, rawSlot, event.isRightClick());
            case SELL -> handleSellClick(player, rawSlot, event.isShiftClick());
            case INSPECT -> handleInspectClick(player, holder, rawSlot);
            case SHULKER_PREVIEW -> {
                if (rawSlot == 31) plugin.getGuiManager().openInspect(player, holder.getTargetAuctionId());
            }
            case MY_LISTINGS -> handleMyListingsClick(player, holder, rawSlot);
            case CLAIM_BOX -> handleClaimBoxClick(player, holder, rawSlot);
            case MY_BIDS -> handleMyBidsClick(player, holder, rawSlot);
            case HISTORY, ADMIN_LOGS -> {
                if (rawSlot == 45) plugin.getGuiManager().openHub(player);
            }
        }
    }

    private void handleHubClick(Player player, int slot, boolean rightClick) {
        switch (slot) {
            case 10 -> {
                clickSound(player);
                plugin.getGuiManager().openBrowse(player, AuctionCategory.ALL, FilterMode.ALL, SortMode.NEWEST, null, 0);
            }
            case 12 -> {
                clickSound(player);
                plugin.getGuiManager().openSellGui(player, plugin.getAuctionManager().getOrCreateDraft(player));
            }
            case 14 -> {
                clickSound(player);
                if (rightClick) plugin.getGuiManager().openMyListings(player);
                else plugin.getGuiManager().openClaimBox(player);
            }
            case 16 -> {
                clickSound(player);
                if (rightClick) plugin.getGuiManager().openHistory(player, false);
                else plugin.getGuiManager().openMyBids(player);
            }
            case 26 -> {
                if (player.hasPermission("sitakoauction.admin")) {
                    clickSound(player);
                    plugin.getGuiManager().openHistory(player, true);
                }
            }
        }
    }

    private void handleBrowseClick(Player player, AuctionMenuHolder holder, int slot, boolean rightClick) {
        if (slot < 36) {
            Long id = holder.getSlotToId().get(slot);
            if (id != null) {
                clickSound(player);
                plugin.getGuiManager().openInspect(player, id);
            }
            return;
        }
        if (slot >= 36 && slot <= 43) {
            int idx = slot - 36;
            AuctionCategory[] cats = AuctionCategory.values();
            if (idx < cats.length) {
                clickSound(player);
                plugin.getGuiManager().openBrowse(player, cats[idx], holder.getFilterMode(), holder.getSortMode(), holder.getSearchQuery(), 0);
            }
            return;
        }
        switch (slot) {
            case 45 -> { clickSound(player); plugin.getGuiManager().openHub(player); }
            case 46 -> {
                if (holder.getPage() > 0) {
                    clickSound(player);
                    plugin.getGuiManager().openBrowse(player, holder.getCategory(), holder.getFilterMode(),
                            holder.getSortMode(), holder.getSearchQuery(), holder.getPage() - 1);
                }
            }
            case 47 -> {
                clickSound(player);
                plugin.getGuiManager().openBrowse(player, holder.getCategory(), holder.getFilterMode(),
                        holder.getSortMode().next(), holder.getSearchQuery(), 0);
            }
            case 48 -> {
                clickSound(player);
                plugin.getGuiManager().openBrowse(player, holder.getCategory(), holder.getFilterMode().next(),
                        holder.getSortMode(), holder.getSearchQuery(), 0);
            }
            case 49 -> {
                clickSound(player);
                plugin.getGuiManager().openSellGui(player, plugin.getAuctionManager().getOrCreateDraft(player));
            }
            case 50 -> {
                clickSound(player);
                if (rightClick) {
                    plugin.getGuiManager().openBrowse(player, holder.getCategory(), holder.getFilterMode(),
                            holder.getSortMode(), null, 0);
                } else {
                    plugin.getChatInputManager().prompt(player,
                            "<yellow>Type an item name, material, or seller name to search:</yellow>",
                            input -> plugin.getGuiManager().openBrowse(player, holder.getCategory(),
                                    holder.getFilterMode(), holder.getSortMode(), input, 0),
                            () -> plugin.getGuiManager().openBrowse(player, holder.getCategory(),
                                    holder.getFilterMode(), holder.getSortMode(), holder.getSearchQuery(), holder.getPage()));
                }
            }
            case 51 -> { clickSound(player); plugin.getGuiManager().openClaimBox(player); }
            case 52 -> {
                clickSound(player);
                plugin.getGuiManager().openBrowse(player, holder.getCategory(), holder.getFilterMode(),
                        holder.getSortMode(), holder.getSearchQuery(), holder.getPage() + 1);
            }
            case 53 -> {
                clickSound(player);
                plugin.getGuiManager().openBrowse(player, holder.getCategory(), holder.getFilterMode(),
                        holder.getSortMode(), holder.getSearchQuery(), holder.getPage());
            }
        }
    }

    private void handleSellClick(Player player, int slot, boolean shift) {
        SellDraft draft = plugin.getAuctionManager().getOrCreateDraft(player);
        double minP = plugin.getAuctionManager().getMinPrice();
        double maxP = plugin.getAuctionManager().getMaxPrice();

        switch (slot) {
            case 10 -> {
                draft.setMode(draft.getMode() == AuctionMode.BIN ? AuctionMode.BID : AuctionMode.BIN);
                clickSound(player);
                plugin.getGuiManager().openSellGui(player, draft);
            }
            case 16 -> {
                List<Integer> presets = plugin.getAuctionManager().getDurationPresets();
                int idx = presets.indexOf(draft.getDurationHours());
                draft.setDurationHours(presets.get((idx + 1) % presets.size()));
                clickSound(player);
                plugin.getGuiManager().openSellGui(player, draft);
            }
            case 19 -> {
                draft.setPrice(Math.max(minP, draft.getPrice() - (shift ? 100_000.0 : 10_000.0)));
                clickSound(player);
                plugin.getGuiManager().openSellGui(player, draft);
            }
            case 20 -> {
                draft.setPrice(Math.max(minP, draft.getPrice() - 1_000.0));
                clickSound(player);
                plugin.getGuiManager().openSellGui(player, draft);
            }
            case 22 -> {
                plugin.getChatInputManager().prompt(player,
                        "<gold>Type the price in chat</gold> <gray>(examples: <white>5000</white>, <white>50k</white>, <white>1.5m</white>):</gray>",
                        input -> {
                            double parsed = TextUtil.parsePrice(input);
                            if (parsed < minP || parsed > maxP) {
                                player.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>✖ Invalid price! Must be between "
                                        + TextUtil.formatMoney(minP) + " and " + TextUtil.formatMoney(maxP) + ".</red>"));
                            } else {
                                draft.setPrice(parsed);
                            }
                            plugin.getGuiManager().openSellGui(player, draft);
                        },
                        () -> plugin.getGuiManager().openSellGui(player, draft));
            }
            case 24 -> {
                draft.setPrice(Math.min(maxP, draft.getPrice() + 1_000.0));
                clickSound(player);
                plugin.getGuiManager().openSellGui(player, draft);
            }
            case 25 -> {
                draft.setPrice(Math.min(maxP, draft.getPrice() + (shift ? 100_000.0 : 10_000.0)));
                clickSound(player);
                plugin.getGuiManager().openSellGui(player, draft);
            }
            case 36 -> {
                plugin.getAuctionManager().clearDraft(player.getUniqueId());
                clickSound(player);
                plugin.getGuiManager().openHub(player);
            }
            case 40 -> {
                if (plugin.getAuctionManager().createListingFromDraft(player, draft)) {
                    player.closeInventory();
                } else {
                    plugin.getGuiManager().openSellGui(player, draft);
                }
            }
            case 44 -> {
                clickSound(player);
                plugin.getGuiManager().openBrowse(player, AuctionCategory.ALL, FilterMode.ALL, SortMode.NEWEST, null, 0);
            }
        }
    }

    private void handleInspectClick(Player player, AuctionMenuHolder holder, int slot) {
        long auctionId = holder.getTargetAuctionId();
        AuctionListing a = plugin.getDatabase().getListingById(auctionId);
        if (a == null) {
            plugin.getGuiManager().openBrowse(player, AuctionCategory.ALL, FilterMode.ALL, SortMode.NEWEST, null, 0);
            return;
        }
        boolean isOwner = a.sellerUuid().equals(player.getUniqueId());

        if (slot == 4) {
            clickSound(player);
            plugin.getGuiManager().openShulkerPreview(player, auctionId);
            return;
        }
        if (slot == 18 || (slot == 15 && (a.mode() == AuctionMode.BIN || isOwner))) {
            clickSound(player);
            plugin.getGuiManager().openBrowse(player, AuctionCategory.ALL, FilterMode.ALL, SortMode.NEWEST, null, 0);
            return;
        }
        if (slot == 26 && player.hasPermission("sitakoauction.admin") && !isOwner) {
            plugin.getAuctionManager().cancelListing(player, auctionId, true);
            plugin.getGuiManager().openBrowse(player, AuctionCategory.ALL, FilterMode.ALL, SortMode.NEWEST, null, 0);
            return;
        }
        if (slot == 11) {
            if (isOwner) {
                if (plugin.getAuctionManager().cancelListing(player, auctionId, false)) {
                    plugin.getGuiManager().openClaimBox(player);
                }
            } else if (a.mode() == AuctionMode.BIN) {
                if (plugin.getAuctionManager().buyNow(player, auctionId)) {
                    plugin.getGuiManager().openBrowse(player, AuctionCategory.ALL, FilterMode.ALL, SortMode.NEWEST, null, 0);
                } else {
                    plugin.getGuiManager().openInspect(player, auctionId);
                }
            } else {
                double minNext = plugin.getAuctionManager().computeMinNextBid(a);
                plugin.getAuctionManager().placeBid(player, auctionId, minNext);
                plugin.getGuiManager().openInspect(player, auctionId);
            }
            return;
        }
        if (slot == 15 && a.mode() == AuctionMode.BID && !isOwner) {
            double minNext = plugin.getAuctionManager().computeMinNextBid(a);
            plugin.getChatInputManager().prompt(player,
                    "<gold>Type your bid amount</gold> <gray>(minimum: <yellow>" + TextUtil.formatMoney(minNext) + "</yellow>):</gray>",
                    input -> {
                        double val = TextUtil.parsePrice(input);
                        if (val <= 0) {
                            player.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>✖ Invalid bid amount.</red>"));
                        } else {
                            plugin.getAuctionManager().placeBid(player, auctionId, val);
                        }
                        plugin.getGuiManager().openInspect(player, auctionId);
                    },
                    () -> plugin.getGuiManager().openInspect(player, auctionId));
        }
    }

    private void handleMyListingsClick(Player player, AuctionMenuHolder holder, int slot) {
        if (slot < 45) {
            Long id = holder.getSlotToId().get(slot);
            if (id != null) {
                clickSound(player);
                plugin.getGuiManager().openInspect(player, id);
            }
            return;
        }
        if (slot == 45) { clickSound(player); plugin.getGuiManager().openHub(player); }
        else if (slot == 49) { clickSound(player); plugin.getGuiManager().openSellGui(player, plugin.getAuctionManager().getOrCreateDraft(player)); }
        else if (slot == 53) { clickSound(player); plugin.getGuiManager().openClaimBox(player); }
    }

    private void handleClaimBoxClick(Player player, AuctionMenuHolder holder, int slot) {
        if (slot < 45) {
            Long claimId = holder.getSlotToId().get(slot);
            if (claimId != null) {
                plugin.getAuctionManager().claimSingleItem(player, claimId);
                plugin.getGuiManager().openClaimBox(player);
            }
            return;
        }
        if (slot == 45) { clickSound(player); plugin.getGuiManager().openHub(player); }
        else if (slot == 48) { plugin.getAuctionManager().claimPendingMoney(player); plugin.getGuiManager().openClaimBox(player); }
        else if (slot == 49) { plugin.getAuctionManager().claimAll(player); plugin.getGuiManager().openClaimBox(player); }
        else if (slot == 53) { clickSound(player); plugin.getGuiManager().openMyListings(player); }
    }

    private void handleMyBidsClick(Player player, AuctionMenuHolder holder, int slot) {
        if (slot < 45) {
            Long id = holder.getSlotToId().get(slot);
            if (id != null) {
                clickSound(player);
                plugin.getGuiManager().openInspect(player, id);
            }
            return;
        }
        if (slot == 45) { clickSound(player); plugin.getGuiManager().openHub(player); }
        else if (slot == 53) { clickSound(player); plugin.getGuiManager().openHistory(player, false); }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player p = event.getPlayer();
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!p.isOnline()) return;
            int items = plugin.getDatabase().countClaimItems(p.getUniqueId());
            double money = plugin.getDatabase().getClaimMoney(p.getUniqueId());
            if (items > 0 || money > 0.0) {
                p.sendMessage(TextUtil.mm(plugin.getPrefix() + "<gold>📦 You have "
                        + (items > 0 ? "<green><bold>" + items + " item(s)</bold></green>" : "")
                        + (items > 0 && money > 0 ? " and " : "")
                        + (money > 0 ? "<yellow><bold>" + TextUtil.formatMoney(money) + "</bold></yellow>" : "")
                        + " waiting in <aqua>/ah claim</aqua>!</gold>"));
            }
        }, 60L);
    }

    private void clickSound(Player player) {
        player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
    }
}
