package com.macesmp.plugin.command;

import com.macesmp.plugin.AbilityType;
import com.macesmp.plugin.MaceSMPPlugin;
import com.macesmp.plugin.PlayerData;
import com.macesmp.plugin.gui.MaceGui;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class MaceCommand implements CommandExecutor, TabCompleter {
    private static final List<String> SUBS = List.of("gui", "help", "setability", "settier", "give", "reload");
    private static final List<String> ADMIN_SUBS = List.of("setability", "settier", "give", "reload");

    private final MaceSMPPlugin plugin;
    private final MaceGui gui;

    public MaceCommand(MaceSMPPlugin plugin, MaceGui gui) {
        this.plugin = plugin;
        this.gui = gui;
    }

    private boolean admin(CommandSender s) {
        if (s.hasPermission("macesmp.admin")) return true;
        s.sendMessage(com.macesmp.plugin.Txt.c(plugin.getConfig().getString("messages.no-permission", "&cNo permission.")));
        return false;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        String sub = args.length == 0 ? "help" : args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "gui" -> {
                if (!(sender instanceof Player p)) {
                    sender.sendMessage(com.macesmp.plugin.Txt.c(plugin.getConfig().getString("messages.player-only", "&cPlayers only.")));
                    return true;
                }
                if (!p.hasPermission("macesmp.use")) {
                    plugin.msg(p, plugin.getConfig().getString("messages.no-permission", "&cNo permission."));
                    return true;
                }
                gui.open(p);
            }
            case "setability" -> {
                if (!admin(sender)) return true;
                if (args.length < 3) {
                    plugin.msg(sender, "Usage: /macesmp setability <player> <ability>");
                    return true;
                }
                Player t = Bukkit.getPlayerExact(args[1]);
                AbilityType type = AbilityType.parse(args[2]);
                if (t == null) { plugin.msg(sender, "&cPlayer not online."); return true; }
                if (type == null) { plugin.msg(sender, "&cUnknown ability. Use: " + abilityNames() + ", time, domain"); return true; }
                plugin.setAbility(t, type);
                plugin.msg(sender, "Set " + t.getName() + "'s ability to " + type.color() + type.display() + "&7.");
                plugin.msg(t, "Your ability is now " + type.color() + type.display() + "&7.");
            }
            case "settier" -> {
                if (!admin(sender)) return true;
                if (args.length < 3) {
                    plugin.msg(sender, "Usage: /macesmp settier <player> <" + plugin.minTier() + "-" + plugin.maxTier() + ">");
                    return true;
                }
                Player t = Bukkit.getPlayerExact(args[1]);
                if (t == null) { plugin.msg(sender, "&cPlayer not online."); return true; }
                int tier;
                try {
                    tier = Integer.parseInt(args[2].replace("+", ""));
                } catch (NumberFormatException ex) {
                    plugin.msg(sender, "&cTier must be a number.");
                    return true;
                }
                if (tier < plugin.minTier() || tier > plugin.maxTier()) {
                    plugin.msg(sender, "&cTier must be between " + plugin.minTier() + " and " + plugin.maxTier() + ".");
                    return true;
                }
                plugin.setTier(t, tier);
                plugin.msg(sender, "Set " + t.getName() + "'s tier to &e+" + tier + "&7.");
                plugin.msg(t, "Your tier is now &e+" + tier + "&7.");
            }
            case "give" -> {
                if (!admin(sender)) return true;
                if (args.length < 3) {
                    plugin.msg(sender, "Usage: /macesmp give <player> <mace|reroll|upgrade> [amount]");
                    return true;
                }
                Player t = Bukkit.getPlayerExact(args[1]);
                if (t == null) { plugin.msg(sender, "&cPlayer not online."); return true; }
                int amount = 1;
                if (args.length >= 4) {
                    try {
                        amount = Math.max(1, Math.min(64, Integer.parseInt(args[3])));
                    } catch (NumberFormatException ex) {
                        plugin.msg(sender, "&cAmount must be a number.");
                        return true;
                    }
                }
                giveItem(sender, t, args[2].toLowerCase(Locale.ROOT), amount);
            }
            case "reload" -> {
                if (!admin(sender)) return true;
                plugin.reload();
                plugin.msg(sender, "Configuration and recipes reloaded.");
            }
            default -> help(sender);
        }
        return true;
    }

    private void giveItem(CommandSender sender, Player t, String what, int amount) {
        ItemStack item;
        switch (what) {
            case "mace" -> {
                PlayerData pd = plugin.pd(t);
                if (plugin.items().hasMace(t)) {
                    plugin.msg(sender, "&c" + t.getName() + " already has a Soulbound Mace.");
                    return;
                }
                plugin.items().ensureMace(t, pd);
                plugin.msg(sender, "Gave a Soulbound Mace to " + t.getName() + ".");
                return;
            }
            case "reroll" -> item = plugin.items().createReroll(amount);
            case "upgrade" -> item = plugin.items().createUpgrade(amount);
            default -> {
                plugin.msg(sender, "&cUnknown item. Use mace, reroll or upgrade.");
                return;
            }
        }
        for (ItemStack rest : t.getInventory().addItem(item).values()) {
            t.getWorld().dropItemNaturally(t.getLocation(), rest);
        }
        plugin.msg(sender, "Gave " + amount + "x " + what + " to " + t.getName() + ".");
    }

    private String abilityNames() {
        List<String> n = new ArrayList<>();
        for (AbilityType t : AbilityType.values()) n.add(t.name().toLowerCase(Locale.ROOT));
        return String.join(", ", n);
    }

    private void help(CommandSender s) {
        plugin.msg(s, "&6MaceSMP &7commands:");
        s.sendMessage(com.macesmp.plugin.Txt.c("&e/macesmp gui &7- open the menu"));
        s.sendMessage(com.macesmp.plugin.Txt.c("&e/trust <add|remove|list> [player] &7- manage trusted players"));
        s.sendMessage(com.macesmp.plugin.Txt.c("&e/cooldown &7- show your cooldowns"));
        if (s.hasPermission("macesmp.admin")) {
            s.sendMessage(com.macesmp.plugin.Txt.c("&c/macesmp setability <player> <ability>"));
            s.sendMessage(com.macesmp.plugin.Txt.c("&c/macesmp settier <player> <tier>"));
            s.sendMessage(com.macesmp.plugin.Txt.c("&c/macesmp give <player> <mace|reroll|upgrade> [amount]"));
            s.sendMessage(com.macesmp.plugin.Txt.c("&c/macesmp reload"));
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            for (String s : SUBS) {
                if (ADMIN_SUBS.contains(s) && !sender.hasPermission("macesmp.admin")) continue;
                if (s.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(s);
            }
            return out;
        }
        if (!sender.hasPermission("macesmp.admin")) return out;
        String sub = args[0].toLowerCase(Locale.ROOT);
        if (args.length == 2 && (sub.equals("setability") || sub.equals("settier") || sub.equals("give"))) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getName().toLowerCase(Locale.ROOT).startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(p.getName());
            }
        } else if (args.length == 3) {
            String cur = args[2].toLowerCase(Locale.ROOT);
            List<String> options = new ArrayList<>();
            if (sub.equals("setability")) {
                for (AbilityType t : AbilityType.values()) options.add(t.name().toLowerCase(Locale.ROOT));
                options.addAll(List.of("sovereign", "time", "cursed_domain", "domain"));
            } else if (sub.equals("settier")) {
                for (int i = plugin.minTier(); i <= plugin.maxTier(); i++) options.add(String.valueOf(i));
            } else if (sub.equals("give")) {
                options.addAll(List.of("mace", "reroll", "upgrade"));
            }
            for (String o : options) if (o.startsWith(cur)) out.add(o);
        }
        return out;
    }
}
