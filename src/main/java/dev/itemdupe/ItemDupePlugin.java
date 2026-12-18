package dev.itemdupe;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class ItemDupePlugin extends JavaPlugin implements TabExecutor {

    private final Map<UUID, Long> lastUse = new HashMap<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        for (String name : List.of("dupe", "dupeall")) {
            PluginCommand cmd = getCommand(name);
            if (cmd != null) {
                cmd.setExecutor(this);
                cmd.setTabCompleter(this);
            }
        }
    }

    /** Only players listed in config.yml (by UUID or username) are allowed. Permissions and op status are ignored. */
    private boolean isAllowed(Player p) {
        String uuid = p.getUniqueId().toString();
        for (String entry : getConfig().getStringList("allowed-players")) {
            String e = entry.trim();
            if (e.equalsIgnoreCase(uuid) || e.equalsIgnoreCase(p.getName())) {
                return true;
            }
        }
        return false;
    }

    private static void msg(CommandSender to, String text, NamedTextColor color) {
        to.sendMessage(Component.text(text, color));
    }

    /** Returns remaining cooldown in ms, 0 if ready; records usage as a side effect when ready. */
    private long checkAndStampCooldown(Player player) {
        int cooldown = getConfig().getInt("cooldown-seconds", 0);
        if (cooldown <= 0) return 0;
        long now = System.currentTimeMillis();
        long last = lastUse.getOrDefault(player.getUniqueId(), 0L);
        long waitMs = last + cooldown * 1000L - now;
        if (waitMs > 0) return waitMs;
        lastUse.put(player.getUniqueId(), now);
        return 0;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String name = command.getName().toLowerCase();

        if (name.equals("dupe") && args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            if (sender instanceof ConsoleCommandSender) {
                reloadConfig();
                msg(sender, "ItemDupe config reloaded.", NamedTextColor.GREEN);
            } else {
                msg(sender, "You don't have permission to use /dupe.", NamedTextColor.RED);
            }
            return true;
        }

        if (!(sender instanceof Player player) || !isAllowed(player)) {
            msg(sender, "You don't have permission to use /" + name + ".", NamedTextColor.RED);
            return true;
        }

        return name.equals("dupeall") ? handleDupeAll(player) : handleDupe(player, args);
    }

    private boolean handleDupe(Player player, String[] args) {
        int max = Math.max(1, getConfig().getInt("max-amount", 5));
        int amount = 1;
        if (args.length > 0) {
            try {
                amount = Integer.parseInt(args[0]);
            } catch (NumberFormatException e) {
                msg(player, "Usage: /dupe [amount]", NamedTextColor.RED);
                return true;
            }
        }
        if (amount < 1 || amount > max) {
            msg(player, "Amount must be between 1 and " + max + ".", NamedTextColor.RED);
            return true;
        }

        ItemStack held = player.getInventory().getItemInMainHand();
        if (held.getType() == Material.AIR) {
            msg(player, "Hold the item you want to duplicate in your main hand.", NamedTextColor.RED);
            return true;
        }

        long wait = checkAndStampCooldown(player);
        if (wait > 0) {
            msg(player, "Wait " + ((wait + 999) / 1000) + "s before using /dupe again.", NamedTextColor.RED);
            return true;
        }

        boolean dropped = false;
        for (int i = 0; i < amount; i++) {
            Map<Integer, ItemStack> leftover = player.getInventory().addItem(held.clone());
            for (ItemStack extra : leftover.values()) {
                player.getWorld().dropItemNaturally(player.getLocation(), extra);
                dropped = true;
            }
        }

        msg(player, "Duplicated your item x" + amount + (dropped ? " (inventory full, extras dropped)." : "."),
                NamedTextColor.GREEN);
        return true;
    }

    private boolean handleDupeAll(Player player) {
        long wait = checkAndStampCooldown(player);
        if (wait > 0) {
            msg(player, "Wait " + ((wait + 999) / 1000) + "s before using /dupeall again.", NamedTextColor.RED);
            return true;
        }

        PlayerInventory inv = player.getInventory();
        java.util.List<ItemStack> originals = new java.util.ArrayList<>();
        for (ItemStack item : inv.getStorageContents()) {
            if (item != null && item.getType() != Material.AIR) originals.add(item.clone());
        }
        for (ItemStack item : inv.getArmorContents()) {
            if (item != null && item.getType() != Material.AIR) originals.add(item.clone());
        }
        ItemStack offhand = inv.getItemInOffHand();
        if (offhand.getType() != Material.AIR) originals.add(offhand.clone());

        if (originals.isEmpty()) {
            msg(player, "Your inventory is empty, nothing to duplicate.", NamedTextColor.RED);
            return true;
        }

        boolean dropped = false;
        for (ItemStack item : originals) {
            Map<Integer, ItemStack> leftover = inv.addItem(item);
            for (ItemStack extra : leftover.values()) {
                player.getWorld().dropItemNaturally(player.getLocation(), extra);
                dropped = true;
            }
        }

        msg(player, "Duplicated your entire inventory (" + originals.size() + " stacks)"
                        + (dropped ? ", some extras dropped (inventory full)." : "."),
                NamedTextColor.GREEN);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return List.of();
    }
}
