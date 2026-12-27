package com.sitakoauction.util;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public final class TextUtil {

    public static final MiniMessage MM = MiniMessage.miniMessage();
    public static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();
    private static final DecimalFormat MONEY_FMT = new DecimalFormat("#,##0.##", DecimalFormatSymbols.getInstance(Locale.US));

    private TextUtil() {}

    public static Component mm(String input) {
        if (input == null || input.isEmpty()) return Component.empty();
        return MM.deserialize(input);
    }

    public static Component gui(String input) {
        return mm(input).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    public static String plain(Component c) {
        return c == null ? "" : PLAIN.serialize(c);
    }

    public static String escape(String raw) {
        if (raw == null) return "";
        return raw.replace("<", "\\<").replace(">", "\\>");
    }

    public static String formatMoney(double amount) {
        if (Double.isNaN(amount) || Double.isInfinite(amount)) return "$0";
        return "$" + MONEY_FMT.format(Math.max(0.0, amount));
    }

    public static String formatCompactMoney(double amount) {
        if (amount >= 1_000_000_000.0) return "$" + MONEY_FMT.format(amount / 1_000_000_000.0) + "B";
        if (amount >= 1_000_000.0) return "$" + MONEY_FMT.format(amount / 1_000_000.0) + "M";
        if (amount >= 10_000.0) return "$" + MONEY_FMT.format(amount / 1_000.0) + "K";
        return formatMoney(amount);
    }

    /**
     * Parses user-friendly prices such as {@code 5000}, {@code 50k}, {@code 1.5m}, {@code $25,000}, {@code 2b}.
     * Returns {@code -1.0} if invalid or non-positive.
     */
    public static double parsePrice(String raw) {
        if (raw == null) return -1.0;
        String clean = raw.trim().toLowerCase(Locale.ROOT)
                .replace("$", "")
                .replace(",", "")
                .replace("_", "")
                .replace(" ", "");
        if (clean.isEmpty()) return -1.0;

        double mult = 1.0;
        if (clean.endsWith("k")) {
            mult = 1_000.0;
            clean = clean.substring(0, clean.length() - 1);
        } else if (clean.endsWith("m")) {
            mult = 1_000_000.0;
            clean = clean.substring(0, clean.length() - 1);
        } else if (clean.endsWith("b")) {
            mult = 1_000_000_000.0;
            clean = clean.substring(0, clean.length() - 1);
        }
        if (clean.isEmpty()) return -1.0;
        try {
            double val = Double.parseDouble(clean) * mult;
            if (Double.isNaN(val) || Double.isInfinite(val) || val <= 0.0) return -1.0;
            return Math.round(val * 100.0) / 100.0;
        } catch (NumberFormatException e) {
            return -1.0;
        }
    }

    /**
     * Parses duration tokens like {@code 1h}, {@code 12h}, {@code 2d} into whole hours, or {@code -1} if invalid.
     */
    public static int parseDurationHours(String raw) {
        if (raw == null) return -1;
        String clean = raw.trim().toLowerCase(Locale.ROOT);
        if (clean.isEmpty()) return -1;
        try {
            if (clean.endsWith("d")) {
                int days = Integer.parseInt(clean.substring(0, clean.length() - 1));
                return days > 0 ? days * 24 : -1;
            }
            if (clean.endsWith("h")) {
                int hrs = Integer.parseInt(clean.substring(0, clean.length() - 1));
                return hrs > 0 ? hrs : -1;
            }
            int hrs = Integer.parseInt(clean);
            return hrs > 0 ? hrs : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    public static String formatDurationRemaining(long expiresAtMs, long nowMs) {
        long diffSec = (expiresAtMs - nowMs) / 1000L;
        if (diffSec <= 0) return "Expired";
        long days = diffSec / 86400L;
        long hours = (diffSec % 86400L) / 3600L;
        long mins = (diffSec % 3600L) / 60L;
        long secs = diffSec % 60L;
        if (days > 0) return days + "d " + hours + "h";
        if (hours > 0) return hours + "h " + mins + "m";
        if (mins > 0) return mins + "m " + secs + "s";
        return secs + "s";
    }

    public static String prettyMaterialName(Material mat) {
        if (mat == null) return "Item";
        String[] parts = mat.name().toLowerCase(Locale.ROOT).split("_");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            if (parts[i].isEmpty()) continue;
            if (i > 0) sb.append(' ');
            sb.append(Character.toUpperCase(parts[i].charAt(0))).append(parts[i].substring(1));
        }
        return sb.toString();
    }

    public static String extractItemPlainName(ItemStack item) {
        if (item == null || item.getType().isAir()) return "Air";
        ItemMeta meta = item.getItemMeta();
        if (meta != null && meta.hasDisplayName() && meta.displayName() != null) {
            String p = plain(meta.displayName()).trim();
            if (!p.isEmpty()) return p;
        }
        return prettyMaterialName(item.getType());
    }

    public static ItemStack button(Material material, String nameMm, List<String> loreMm) {
        ItemStack stack = new ItemStack(material);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(gui(nameMm));
            if (loreMm != null && !loreMm.isEmpty()) {
                List<Component> lore = new ArrayList<>(loreMm.size());
                for (String l : loreMm) lore.add(gui(l));
                meta.lore(lore);
            }
            meta.addItemFlags(ItemFlag.HIDE_ATTRIBUTES, ItemFlag.HIDE_ENCHANTS, ItemFlag.HIDE_POTION_EFFECTS);
            stack.setItemMeta(meta);
        }
        return stack;
    }

    public static ItemStack glass(Material pane) {
        ItemStack stack = new ItemStack(pane);
        ItemMeta meta = stack.getItemMeta();
        if (meta != null) {
            meta.displayName(Component.text(" "));
            stack.setItemMeta(meta);
        }
        return stack;
    }

    /**
     * Builds a custom Base64 textured Player Head (Paper 1.20.1 PlayerProfile API) with safe fallback.
     */
    public static ItemStack customHead(String base64Texture, Material fallback, String nameMm, List<String> loreMm) {
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        ItemMeta rawMeta = head.getItemMeta();
        if (rawMeta instanceof SkullMeta skull && base64Texture != null && !base64Texture.isBlank()) {
            try {
                PlayerProfile profile = Bukkit.createProfile(UUID.nameUUIDFromBytes(base64Texture.getBytes()));
                profile.setProperty(new ProfileProperty("textures", base64Texture));
                skull.setPlayerProfile(profile);
                skull.displayName(gui(nameMm));
                if (loreMm != null && !loreMm.isEmpty()) {
                    List<Component> lore = new ArrayList<>(loreMm.size());
                    for (String l : loreMm) lore.add(gui(l));
                    skull.lore(lore);
                }
                head.setItemMeta(skull);
                return head;
            } catch (Throwable ignored) {
                // Fall back to clean icon material
            }
        }
        return button(fallback, nameMm, loreMm);
    }
}
