package com.sitakoauction.command;

import com.sitakoauction.SitakoAuctionPlugin;
import com.sitakoauction.model.AuctionCategory;
import com.sitakoauction.model.AuctionMode;
import com.sitakoauction.model.FilterMode;
import com.sitakoauction.model.SellDraft;
import com.sitakoauction.model.SortMode;
import com.sitakoauction.util.TextUtil;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Full {@code /ah} command + tab completer supporting both intuitive GUIs and power-user shortcuts:
 * {@code /ah}, {@code /ah sell [price] [bin|bid] [duration]}, {@code /ah browse}, {@code /ah search <query>},
 * {@code /ah claim}, {@code /ah my}, {@code /ah bids}, {@code /ah history}, {@code /ah admin}, {@code /ah reload}.
 */
public class AuctionCommand implements CommandExecutor, TabCompleter {

    private final SitakoAuctionPlugin plugin;

    public AuctionCommand(SitakoAuctionPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length >= 1 && args[0].equalsIgnoreCase("reload")) {
            if (!sender.hasPermission("sitakoauction.admin")) {
                sender.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>✖ No permission.</red>"));
                return true;
            }
            plugin.reloadConfig();
            plugin.getAuctionManager().reloadBlacklist();
            sender.sendMessage(TextUtil.mm(plugin.getPrefix() + "<green>✔ Reloaded SitakoAuction configuration.</green>"));
            return true;
        }

        if (!(sender instanceof Player player)) {
            sender.sendMessage("Players only (use /ah reload from console).");
            return true;
        }

        if (!player.hasPermission("sitakoauction.use")) {
            player.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>✖ You don't have permission to use the Auction House.</red>"));
            return true;
        }

        if (args.length == 0) {
            plugin.getGuiManager().openBrowse(player, AuctionCategory.ALL, FilterMode.ALL, SortMode.NEWEST, null, 0);
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "hub", "menu" -> plugin.getGuiManager().openHub(player);
            case "sell", "list", "create" -> handleSell(player, args);
            case "browse", "buy", "market", "open" ->
                    plugin.getGuiManager().openBrowse(player, AuctionCategory.ALL, FilterMode.ALL, SortMode.NEWEST, null, 0);
            case "claim", "expired", "collect", "box" -> plugin.getGuiManager().openClaimBox(player);
            case "my", "listings", "selling" -> plugin.getGuiManager().openMyListings(player);
            case "bids", "bidding" -> plugin.getGuiManager().openMyBids(player);
            case "history", "trades" -> plugin.getGuiManager().openHistory(player, false);
            case "search", "find" -> {
                if (args.length < 2) {
                    plugin.getChatInputManager().prompt(player,
                            "<yellow>Type an item name, material, or seller to search:</yellow>",
                            q -> plugin.getGuiManager().openBrowse(player, AuctionCategory.ALL, FilterMode.ALL, SortMode.NEWEST, q, 0),
                            () -> plugin.getGuiManager().openBrowse(player, AuctionCategory.ALL, FilterMode.ALL, SortMode.NEWEST, null, 0));
                } else {
                    String q = String.join(" ", Arrays.copyOfRange(args, 1, args.length));
                    plugin.getGuiManager().openBrowse(player, AuctionCategory.ALL, FilterMode.ALL, SortMode.NEWEST, q, 0);
                }
            }
            case "admin", "logs" -> {
                if (!player.hasPermission("sitakoauction.admin")) {
                    player.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>✖ No permission.</red>"));
                    return true;
                }
                plugin.getGuiManager().openHistory(player, true);
            }
            case "cancel" -> {
                if (args.length < 2) {
                    plugin.getGuiManager().openMyListings(player);
                    return true;
                }
                try {
                    long id = Long.parseLong(args[1]);
                    plugin.getAuctionManager().cancelListing(player, id, player.hasPermission("sitakoauction.admin"));
                } catch (NumberFormatException e) {
                    player.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>✖ Usage: /ah cancel <id></red>"));
                }
            }
            case "help" -> sendHelp(player);
            default -> {
                // If user typed `/ah <price>` directly? Open search or show help cleanly
                plugin.getGuiManager().openBrowse(player, AuctionCategory.ALL, FilterMode.ALL, SortMode.NEWEST,
                        String.join(" ", args), 0);
            }
        }
        return true;
    }

    private void handleSell(Player player, String[] args) {
        if (!player.hasPermission("sitakoauction.sell")) {
            player.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>✖ You don't have permission to sell items.</red>"));
            return;
        }
        // Always refresh held item into draft cleanly on `/ah sell`
        int heldSlot = player.getInventory().getHeldItemSlot();
        ItemStack held = player.getInventory().getItem(heldSlot);
        SellDraft draft = plugin.getAuctionManager().getOrCreateDraft(player);
        if (held != null && !held.getType().isAir()) {
            draft.setSourceSlot(heldSlot);
            draft.setPreviewSnapshot(held);
        } else {
            draft.setSourceSlot(-1);
            draft.setPreviewSnapshot(null);
        }

        // `/ah sell` -> open visual Sell GUI right away!
        if (args.length == 1) {
            plugin.getGuiManager().openSellGui(player, draft);
            return;
        }

        // `/ah sell <price> [bin|bid] [duration]` -> prefill draft & open Sell GUI confirmation!
        double price = TextUtil.parsePrice(args[1]);
        double minP = plugin.getAuctionManager().getMinPrice();
        double maxP = plugin.getAuctionManager().getMaxPrice();
        if (price < minP || price > maxP) {
            player.sendMessage(TextUtil.mm(plugin.getPrefix() + "<red>✖ Invalid price! Examples: <yellow>/ah sell 5000</yellow>, <yellow>/ah sell 50k</yellow>, <yellow>/ah sell 1.5m bid 24h</yellow>.</red>"));
            return;
        }
        draft.setPrice(price);
        draft.setMode(AuctionMode.BIN);
        draft.setDurationHours(plugin.getConfig().getInt("durations.default-hours", 24));

        for (int i = 2; i < args.length; i++) {
            String tok = args[i].toLowerCase(Locale.ROOT);
            if (tok.equals("bid") || tok.equals("auction")) {
                draft.setMode(AuctionMode.BID);
            } else if (tok.equals("bin") || tok.equals("buynow")) {
                draft.setMode(AuctionMode.BIN);
            } else {
                int hrs = TextUtil.parseDurationHours(tok);
                if (hrs > 0) {
                    int maxDur = plugin.getConfig().getInt("limits.max-duration-hours", 72);
                    draft.setDurationHours(Math.min(maxDur, hrs));
                }
            }
        }
        plugin.getGuiManager().openSellGui(player, draft);
    }

    private void sendHelp(Player p) {
        p.sendMessage(TextUtil.mm("<dark_gray>━━━━━━━━━━ <gradient:#00FF5A:#FFD700><bold>SitakoAuction Help</bold></gradient> ━━━━━━━━━━</dark_gray>"));
        p.sendMessage(TextUtil.mm("<green>/ah</green> <gray>— Open the Auction House Hub</gray>"));
        p.sendMessage(TextUtil.mm("<green>/ah sell</green> <yellow>[price] [bin|bid] [24h]</yellow> <gray>— Open visual Sell GUI</gray>"));
        p.sendMessage(TextUtil.mm("<green>/ah browse</green> <gray>— Browse active listings</gray>"));
        p.sendMessage(TextUtil.mm("<green>/ah search</green> <yellow><keyword></yellow> <gray>— Search listings</gray>"));
        p.sendMessage(TextUtil.mm("<green>/ah claim</green> <gray>— Collect won auctions, expired items & wallet</gray>"));
        p.sendMessage(TextUtil.mm("<green>/ah my</green> <gray>— View or cancel your active listings</gray>"));
        p.sendMessage(TextUtil.mm("<green>/ah bids</green> <gray>— Track your active bid auctions</gray>"));
        p.sendMessage(TextUtil.mm("<green>/ah history</green> <gray>— View your trade history</gray>"));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            List<String> subs = new ArrayList<>(List.of("sell", "browse", "search", "claim", "expired", "my", "bids", "history", "help"));
            if (sender.hasPermission("sitakoauction.admin")) {
                subs.add("admin");
                subs.add("reload");
                subs.add("cancel");
            }
            String pref = args[0].toLowerCase(Locale.ROOT);
            for (String s : subs) if (s.startsWith(pref)) out.add(s);
        } else if (args.length == 2 && args[0].equalsIgnoreCase("sell")) {
            out.addAll(List.of("1000", "5k", "25k", "100k", "1m"));
        } else if (args.length == 3 && args[0].equalsIgnoreCase("sell")) {
            out.addAll(List.of("bin", "bid"));
        } else if (args.length == 4 && args[0].equalsIgnoreCase("sell")) {
            out.addAll(List.of("6h", "12h", "24h", "48h", "72h"));
        }
        return out;
    }
}
