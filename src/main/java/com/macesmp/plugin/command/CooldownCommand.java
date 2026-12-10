package com.macesmp.plugin.command;

import com.macesmp.plugin.MaceSMPPlugin;
import com.macesmp.plugin.PlayerData;
import com.macesmp.plugin.Txt;
import com.macesmp.plugin.ability.MaceAbility;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class CooldownCommand implements CommandExecutor, TabCompleter {
    private final MaceSMPPlugin plugin;

    public CooldownCommand(MaceSMPPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (args.length >= 1 && args[0].equalsIgnoreCase("reset")) {
            if (!sender.hasPermission("macesmp.admin")) {
                sender.sendMessage(Txt.c(plugin.getConfig().getString("messages.no-permission", "&cNo permission.")));
                return true;
            }
            Player t = args.length >= 2 ? Bukkit.getPlayerExact(args[1]) : (sender instanceof Player sp ? sp : null);
            if (t == null) {
                plugin.msg(sender, "&cPlayer not online.");
                return true;
            }
            plugin.abilities().resetCooldowns(t);
            plugin.msg(sender, "Reset cooldowns of " + t.getName() + ".");
            return true;
        }
        if (!(sender instanceof Player p)) {
            sender.sendMessage(Txt.c(plugin.getConfig().getString("messages.player-only", "&cPlayers only.")));
            return true;
        }
        if (!p.hasPermission("macesmp.use")) {
            plugin.msg(p, plugin.getConfig().getString("messages.no-permission", "&cNo permission."));
            return true;
        }
        PlayerData pd = plugin.pd(p);
        MaceAbility ability = plugin.abilities().of(p);
        if (pd.ability() == null) {
            plugin.msg(p, "&7You do not carry a Mace. Bloodlust: &4T" + pd.tier());
            return true;
        }
        plugin.msg(p, pd.ability().color() + "&l" + pd.ability().display() + " &8[&4T" + pd.tier() + "&8]");
        String ult;
        if (plugin.abilities().isUltActive(p)) {
            ult = "&aACTIVE &f" + (plugin.abilities().ultActiveRemainingMs(p) + 999) / 1000 + "s";
        } else if (plugin.abilities().ultRemainingMs(p) > 0) {
            ult = "&c" + (plugin.abilities().ultRemainingMs(p) + 999) / 1000 + "s";
        } else {
            ult = "&aReady";
        }
        p.sendMessage(Txt.c("&7 Ultimate: " + ult));
        long passive = plugin.abilities().passiveRemainingMs(p);
        p.sendMessage(Txt.c("&7 Passive cooldown: " + (passive > 0 ? "&c" + (passive + 999) / 1000 + "s" : "&aReady")));
        String extra = ability == null ? null : ability.statusText(p);
        if (extra != null) p.sendMessage(Txt.c("&7 " + extra));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (!sender.hasPermission("macesmp.admin")) return out;
        if (args.length == 1 && "reset".startsWith(args[0].toLowerCase(Locale.ROOT))) out.add("reset");
        if (args.length == 2 && args[0].equalsIgnoreCase("reset")) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.getName().toLowerCase(Locale.ROOT).startsWith(args[1].toLowerCase(Locale.ROOT))) out.add(p.getName());
            }
        }
        return out;
    }
}
