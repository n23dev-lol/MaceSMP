package com.macesmp.plugin.command;

import com.macesmp.plugin.AbilityType;
import com.macesmp.plugin.MaceRegistry;
import com.macesmp.plugin.MaceSMPPlugin;
import com.macesmp.plugin.Txt;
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
    private static final List<String> ADMIN_SUBS = List.of("forge", "holders", "status", "give", "settier", "pack", "reload");

    private final MaceSMPPlugin plugin;
    private final MaceGui gui;

    public MaceCommand(MaceSMPPlugin plugin, MaceGui gui) {
        this.plugin = plugin;
        this.gui = gui;
    }

    private boolean admin(CommandSender s) {
        if (s.hasPermission("macesmp.admin")) return true;
        s.sendMessage(Txt.c(plugin.getConfig().getString("messages.no-permission", "&cNo permission.")));
        return false;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        String sub = args.length == 0 ? "help" : args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "forge" -> forge(sender, args);
            case "holders" -> {
                if (!admin(sender)) return true;
                if (!(sender instanceof Player p)) {
                    status(sender);
                    return true;
                }
                gui.open(p);
            }
            case "status" -> {
                if (!admin(sender)) return true;
                status(sender);
            }
            case "give" -> {
                if (!admin(sender)) return true;
                if (args.length < 3) {
                    plugin.msg(sender, "Usage: /macesmp give <player> <ability>");
                    return true;
                }
                Player t = Bukkit.getPlayerExact(args[1]);
                AbilityType type = AbilityType.parse(args[2]);
                if (t == null) { plugin.msg(sender, "&cPlayer not online."); return true; }
                if (type == null) { plugin.msg(sender, "&cUnknown ability. Use: " + abilityNames()); return true; }
                if (plugin.maces().exists(type)) {
                    plugin.msg(sender, "&cA " + type.display() + " Mace already exists (see /macesmp status).");
                    return true;
                }
                plugin.syncMace(t);
                if (plugin.maces().holdsAny(t)) {
                    plugin.msg(sender, "&c" + t.getName() + " already carries a Mace.");
                    return true;
                }
                ItemStack mace = plugin.maces().issue(type, t);
                for (ItemStack rest : t.getInventory().addItem(mace).values()) {
                    plugin.maces().dropAt(rest, t.getLocation());
                }
                plugin.later(() -> plugin.syncMace(t));
                plugin.msg(sender, "Gave the " + type.display() + " Mace to " + t.getName() + ".");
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
                    tier = Integer.parseInt(args[2].replace("T", "").replace("t", "").replace("+", ""));
                } catch (NumberFormatException ex) {
                    plugin.msg(sender, "&cTier must be a number.");
                    return true;
                }
                if (tier < plugin.minTier() || tier > plugin.maxTier()) {
                    plugin.msg(sender, "&cTier must be between " + plugin.minTier() + " and " + plugin.maxTier() + ".");
                    return true;
                }
                plugin.setTier(t, tier);
                plugin.msg(sender, "Set " + t.getName() + "'s Bloodlust to &4T" + tier + "&7.");
                plugin.msg(t, "Your Bloodlust is now &4T" + tier + "&7.");
            }
            case "pack" -> {
                if (!admin(sender)) return true;
                plugin.msg(sender, "Pack url: &f" + plugin.getConfig().getString("resource-pack.url", "(none)"));
                plugin.msg(sender, "Custom models: &f" + plugin.getConfig().getBoolean("resource-pack.custom-models", true)
                        + "&7, send on join: &f" + plugin.getConfig().getBoolean("resource-pack.send-on-join", true));
                if (sender instanceof Player p) {
                    plugin.sendPack(p);
                    plugin.msg(sender, "Pack sent to you again. Failures are reported here and in the console.");
                }
            }
            case "reload" -> {
                if (!admin(sender)) return true;
                plugin.reload();
                plugin.msg(sender, "Configuration reloaded.");
            }
            default -> help(sender);
        }
        return true;
    }

    private void forge(CommandSender sender, String[] args) {
        if (!admin(sender)) return;
        if (!(sender instanceof Player p)) {
            plugin.msg(sender, "&cOnly players can place a forge.");
            return;
        }
        if (args.length < 2) {
            plugin.msg(sender, "Usage: /macesmp forge <ability>  |  /macesmp forge remove <ability>");
            return;
        }
        if (args[1].equalsIgnoreCase("remove")) {
            AbilityType t = args.length >= 3 ? AbilityType.parse(args[2]) : null;
            if (t == null) { plugin.msg(sender, "&cUsage: /macesmp forge remove <ability>"); return; }
            plugin.msg(sender, plugin.forges().removeForge(t, true)
                    ? "Removed the " + t.display() + " forge." : "&cThere is no " + t.display() + " forge.");
            return;
        }
        AbilityType type = AbilityType.parse(args[1]);
        if (type == null) {
            plugin.msg(sender, "&cUnknown ability. Use: " + abilityNames());
            return;
        }
        String err = plugin.forges().spawn(p, type);
        if (err != null) {
            plugin.msg(sender, "&c" + err);
            return;
        }
        plugin.msg(sender, "Placed the " + type.color() + type.display() + "&7 forge in front of you.");
    }

    private void status(CommandSender s) {
        plugin.msg(s, "&6Maces in the world: &e" + plugin.maces().countExisting() + "&6/" + AbilityType.values().length);
        for (AbilityType t : AbilityType.values()) {
            s.sendMessage(Txt.c(t.color() + "&l" + t.display()));
            for (String line : gui.describe(t)) s.sendMessage(Txt.c("  " + line));
        }
    }

    private String abilityNames() {
        List<String> n = new ArrayList<>();
        for (AbilityType t : AbilityType.values()) n.add(t.name().toLowerCase(Locale.ROOT));
        return String.join(", ", n);
    }

    private void help(CommandSender s) {
        plugin.msg(s, "&6MaceSMP &7commands:");
        s.sendMessage(Txt.c("&e/trust <add|remove|list> [player] &7- manage trusted players"));
        s.sendMessage(Txt.c("&e/cooldown &7- show your cooldowns"));
        if (s.hasPermission("macesmp.admin")) {
            s.sendMessage(Txt.c("&c/macesmp forge <ability> &7- place a single-use forge (or: forge remove <ability>)"));
            s.sendMessage(Txt.c("&c/macesmp holders &7- GUI of all 12 maces, holders and last online"));
            s.sendMessage(Txt.c("&c/macesmp status &7- same overview in chat"));
            s.sendMessage(Txt.c("&c/macesmp give <player> <ability> &7- issue a mace that does not exist yet"));
            s.sendMessage(Txt.c("&c/macesmp settier <player> <1-5> &7- set Bloodlust"));
            s.sendMessage(Txt.c("&c/macesmp pack &7- resend the texture pack to yourself and show its settings"));
            s.sendMessage(Txt.c("&c/macesmp reload"));
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (!sender.hasPermission("macesmp.admin")) return out;
        if (args.length == 1) {
            for (String s : ADMIN_SUBS) if (s.startsWith(args[0].toLowerCase(Locale.ROOT))) out.add(s);
            return out;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        String cur = args[args.length - 1].toLowerCase(Locale.ROOT);
        List<String> options = new ArrayList<>();
        if (args.length == 2 && (sub.equals("give") || sub.equals("settier"))) {
            for (Player p : Bukkit.getOnlinePlayers()) options.add(p.getName());
        } else if (args.length == 2 && sub.equals("forge")) {
            options.add("remove");
            for (AbilityType t : AbilityType.values()) options.add(t.name().toLowerCase(Locale.ROOT));
        } else if (args.length == 3 && sub.equals("forge") && args[1].equalsIgnoreCase("remove")) {
            for (AbilityType t : AbilityType.values()) options.add(t.name().toLowerCase(Locale.ROOT));
        } else if (args.length == 3 && sub.equals("give")) {
            for (AbilityType t : AbilityType.values()) options.add(t.name().toLowerCase(Locale.ROOT));
        } else if (args.length == 3 && sub.equals("settier")) {
            for (int i = plugin.minTier(); i <= plugin.maxTier(); i++) options.add(String.valueOf(i));
        }
        for (String o : options) if (o.toLowerCase(Locale.ROOT).startsWith(cur)) out.add(o);
        return out;
    }
}
