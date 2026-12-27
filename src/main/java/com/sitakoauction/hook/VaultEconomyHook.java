package com.sitakoauction.hook;

import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.RegisteredServiceProvider;

import java.util.UUID;

/**
 * Lazy-reloading Vault Economy hook compatible with SitakoEssentials and any Vault provider.
 */
public class VaultEconomyHook {

    private Economy economy;

    public boolean hook() {
        if (Bukkit.getPluginManager().getPlugin("Vault") == null) return false;
        RegisteredServiceProvider<Economy> rsp = Bukkit.getServicesManager().getRegistration(Economy.class);
        if (rsp == null) return false;
        economy = rsp.getProvider();
        return economy != null;
    }

    public Economy getEconomy() {
        if (economy == null) hook();
        return economy;
    }

    public boolean isReady() {
        return getEconomy() != null;
    }

    public double getBalance(OfflinePlayer player) {
        Economy eco = getEconomy();
        if (eco == null || player == null) return 0.0;
        return eco.getBalance(player);
    }

    public boolean has(OfflinePlayer player, double amount) {
        if (amount <= 0.0) return true;
        Economy eco = getEconomy();
        if (eco == null || player == null) return false;
        return eco.has(player, amount);
    }

    public boolean withdraw(OfflinePlayer player, double amount) {
        if (amount <= 0.0) return true;
        Economy eco = getEconomy();
        if (eco == null || player == null) return false;
        EconomyResponse r = eco.withdrawPlayer(player, amount);
        return r != null && r.transactionSuccess();
    }

    public boolean deposit(UUID uuid, double amount) {
        if (amount <= 0.0) return true;
        Economy eco = getEconomy();
        if (eco == null || uuid == null) return false;
        OfflinePlayer target = Bukkit.getOfflinePlayer(uuid);
        EconomyResponse r = eco.depositPlayer(target, amount);
        return r != null && r.transactionSuccess();
    }
}
