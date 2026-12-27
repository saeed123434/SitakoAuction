package com.sitakoauction;

import com.sitakoauction.command.AuctionCommand;
import com.sitakoauction.database.AuctionDatabase;
import com.sitakoauction.gui.AuctionGuiManager;
import com.sitakoauction.gui.GuiListener;
import com.sitakoauction.hook.VaultEconomyHook;
import com.sitakoauction.manager.AuctionManager;
import com.sitakoauction.manager.ChatInputManager;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.util.logging.Level;

public class SitakoAuctionPlugin extends JavaPlugin {

    private AuctionDatabase database;
    private VaultEconomyHook economy;
    private AuctionManager auctionManager;
    private ChatInputManager chatInputManager;
    private AuctionGuiManager guiManager;
    private BukkitTask sweeperTask;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        economy = new VaultEconomyHook();
        if (!economy.hook()) {
            getLogger().warning("Vault Economy not hooked yet — will lazy-hook when players interact.");
        }

        database = new AuctionDatabase(new File(getDataFolder(), "auctions.db"), getLogger());
        try {
            database.init();
        } catch (Exception e) {
            getLogger().log(Level.SEVERE, "Failed to initialize SQLite auctions.db! Disabling SitakoAuction.", e);
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }

        auctionManager = new AuctionManager(this);
        chatInputManager = new ChatInputManager(this);
        guiManager = new AuctionGuiManager(this);

        Bukkit.getPluginManager().registerEvents(chatInputManager, this);
        Bukkit.getPluginManager().registerEvents(new GuiListener(this), this);

        AuctionCommand cmd = new AuctionCommand(this);
        PluginCommand ah = getCommand("ah");
        if (ah != null) {
            ah.setExecutor(cmd);
            ah.setTabCompleter(cmd);
        }

        // Sweep expired listings & finalize ended bid auctions every 5 seconds (100 ticks)
        sweeperTask = Bukkit.getScheduler().runTaskTimer(this, () -> auctionManager.sweepExpired(), 100L, 100L);
        getLogger().info("SitakoAuction v" + getDescription().getVersion() + " enabled (SQLite WAL + Vault + Zero-Dupe GUIs).");
    }

    @Override
    public void onDisable() {
        if (sweeperTask != null) {
            sweeperTask.cancel();
            sweeperTask = null;
        }
        if (database != null) {
            database.close();
        }
    }

    public String getPrefix() {
        return getConfig().getString("prefix", "<dark_gray>[<gradient:#00FF5A:#FFD700><bold>SitakoAH</bold></gradient><dark_gray>]</dark_gray> ");
    }

    public AuctionDatabase getDatabase() { return database; }
    public VaultEconomyHook getEconomy() { return economy; }
    public AuctionManager getAuctionManager() { return auctionManager; }
    public ChatInputManager getChatInputManager() { return chatInputManager; }
    public AuctionGuiManager getGuiManager() { return guiManager; }
}
