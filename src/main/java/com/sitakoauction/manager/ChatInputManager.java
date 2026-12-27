package com.sitakoauction.manager;

import com.sitakoauction.SitakoAuctionPlugin;
import com.sitakoauction.util.TextUtil;
import io.papermc.paper.event.player.AsyncChatEvent;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

/**
 * Clean chat input catcher for typing custom sell prices, custom bid amounts, or search queries.
 * Typing {@code cancel} aborts safely; prompts auto-expire after 60 seconds.
 */
public class ChatInputManager implements Listener {

    private record PendingPrompt(Consumer<String> onInput, Runnable onCancel, long expiresAt) {}

    private final SitakoAuctionPlugin plugin;
    private final Map<UUID, PendingPrompt> prompts = new ConcurrentHashMap<>();

    public ChatInputManager(SitakoAuctionPlugin plugin) {
        this.plugin = plugin;
    }

    public void prompt(Player player, String promptMessageMm, Consumer<String> onInput, Runnable onCancel) {
        player.closeInventory();
        prompts.put(player.getUniqueId(), new PendingPrompt(onInput, onCancel, System.currentTimeMillis() + 60_000L));
        player.sendMessage(TextUtil.mm("<dark_gray>━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━</dark_gray>"));
        player.sendMessage(TextUtil.mm(plugin.getPrefix() + promptMessageMm));
        player.sendMessage(TextUtil.mm("<gray>Type <red>cancel</red> to go back. (Expires in 60s)</gray>"));
        player.sendMessage(TextUtil.mm("<dark_gray>━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━</dark_gray>"));
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f, 1.4f);
    }

    public void clear(UUID uuid) {
        prompts.remove(uuid);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        PendingPrompt pending = prompts.remove(player.getUniqueId());
        if (pending == null) return;
        if (System.currentTimeMillis() > pending.expiresAt()) {
            return;
        }
        event.setCancelled(true);
        String text = TextUtil.plain(event.message()).trim();

        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) return;
            if (text.equalsIgnoreCase("cancel") || text.equalsIgnoreCase("exit") || text.equalsIgnoreCase("back")) {
                player.sendMessage(TextUtil.mm(plugin.getPrefix() + "<yellow>Cancelled.</yellow>"));
                if (pending.onCancel() != null) pending.onCancel().run();
                return;
            }
            pending.onInput().accept(text);
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        prompts.remove(event.getPlayer().getUniqueId());
    }
}
