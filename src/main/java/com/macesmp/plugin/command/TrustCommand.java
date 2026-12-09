package com.macesmp.plugin.command;

import com.macesmp.plugin.MaceSMPPlugin;
import com.macesmp.plugin.PlayerData;
import com.macesmp.plugin.Txt;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** /trust <add|remove|list> [player], /trust <player>, /untrust <player>. */
public class TrustCommand implements CommandExecutor, TabCompleter {
    private final MaceSMPPlugin plugin;

    public TrustCommand(MaceSMPPlugin plugin) {
        this.plugin = plugin;
    }

    private OfflinePlayer lookup(String name) {
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) return online;
        return Bukkit.getOfflinePlayerIfCached(name);
    }

    private String nameOf(UUID id) {
        PlayerData pd = plugin.data().get(id);
        if (pd != null) return pd.name();
        OfflinePlayer op = Bukkit.getOfflinePlayer(id);
        return op.getName() != null ? op.getName() : id.toString();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage(Txt.c(plugin.getConfig().getString("messages.player-only", "&cPlayers only.")));
            return true;
        }
        if (!p.hasPermission("macesmp.trust")) {
            plugin.msg(p, plugin.getConfig().getString("messages.no-permission", "&cNo permission."));
            return true;
        }
        PlayerData pd = plugin.pd(p);
        String action;
        String target = null;
        if (label.equalsIgnoreCase("untrust")) {
            action = "remove";
            if (args.length >= 1) target = args[0];
        } else if (args.length == 0) {
            action = "list";
        } else {
            String first = args[0].toLowerCase(Locale.ROOT);
            if (first.equals("add") || first.equals("remove") || first.equals("list")) {
                action = first;
                if (args.length >= 2) target = args[1];
            } else {
                action = "add";
                target = args[0];
            }
        }

        switch (action) {
            case "list" -> {
                if (pd.trusted().isEmpty()) {
                    plugin.msg(p, "You do not trust anyone.");
                } else {
                    List<String> names = new ArrayList<>();
                    for (UUID u : pd.trusted()) names.add(nameOf(u));
                    plugin.msg(p, "Trusted (" + names.size() + "): &f" + String.join("&7, &f", names));
                }
            }
            case "add" -> {
                if (target == null) { plugin.msg(p, "Usage: /trust add <player>"); return true; }
                OfflinePlayer t = lookup(target);
                if (t == null) { plugin.msg(p, plugin.getConfig().getString("messages.unknown-player", "&cUnknown player.")); return true; }
                if (t.getUniqueId().equals(p.getUniqueId())) { plugin.msg(p, "&cYou are always trusted by yourself."); return true; }
                if (!pd.trusted().add(t.getUniqueId())) { plugin.msg(p, "&e" + target + " is already trusted."); return true; }
                plugin.data().save();
                plugin.msg(p, "&a" + (t.getName() == null ? target : t.getName()) + " &7is now trusted. Your abilities will not affect them.");
                if (t instanceof Player tp) plugin.msg(tp, "&a" + p.getName() + " &7now trusts you.");
            }
            case "remove" -> {
                if (target == null) { plugin.msg(p, "Usage: /trust remove <player>"); return true; }
                OfflinePlayer t = lookup(target);
                UUID id = null;
                if (t != null) {
                    id = t.getUniqueId();
                } else {
                    for (UUID u : pd.trusted()) {
                        if (nameOf(u).equalsIgnoreCase(target)) id = u;
                    }
                }
                if (id == null || !pd.trusted().remove(id)) { plugin.msg(p, "&c" + target + " is not on your trusted list."); return true; }
                plugin.data().save();
                plugin.msg(p, "&c" + target + " &7is no longer trusted.");
            }
            default -> plugin.msg(p, "Usage: /trust <add|remove|list> [player]");
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (!(sender instanceof Player p)) return out;
        boolean untrust = alias.equalsIgnoreCase("untrust");
        String cur = args.length == 0 ? "" : args[args.length - 1].toLowerCase(Locale.ROOT);
        if (!untrust && args.length == 1) {
            for (String s : List.of("add", "remove", "list")) if (s.startsWith(cur)) out.add(s);
        }
        boolean wantsNames = untrust ? args.length == 1 : args.length == 2;
        if (wantsNames) {
            boolean removing = untrust || args[0].equalsIgnoreCase("remove");
            if (removing) {
                PlayerData pd = plugin.data().get(p.getUniqueId());
                if (pd != null) for (UUID u : pd.trusted()) {
                    String n = nameOf(u);
                    if (n.toLowerCase(Locale.ROOT).startsWith(cur)) out.add(n);
                }
            } else if (args[0].equalsIgnoreCase("add")) {
                for (Player o : Bukkit.getOnlinePlayers()) {
                    if (!o.equals(p) && o.getName().toLowerCase(Locale.ROOT).startsWith(cur)) out.add(o.getName());
                }
            }
        }
        return out;
    }
}
