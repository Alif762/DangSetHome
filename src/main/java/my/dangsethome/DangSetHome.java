package my.dangsethome;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.permissions.Permission;
import org.bukkit.permissions.PermissionDefault;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class DangSetHome extends JavaPlugin implements CommandExecutor, TabCompleter {

    private HomeData data;
    private HomeGui gui;

    @Override
    public void onEnable() {
        getConfig().addDefault("prefix", "&8[&fDang&aCraft&bSMP&8] ");
        getConfig().addDefault("default-limit", 1);
        getConfig().options().copyDefaults(true);
        saveConfig();

        registerPermissions();

        getDataFolder().mkdirs();
        data = new HomeData(getDataFolder(), getLogger());
        data.load();

        gui = new HomeGui(this, data);
        Bukkit.getPluginManager().registerEvents(gui, this);

        if (getCommand("dhome") != null) {
            getCommand("dhome").setExecutor(this);
            getCommand("dhome").setTabCompleter(this);
        }
    }

    // dhome.limit.1 to dhome.limit.50 (and dhome.limit.* for all of them)
    private void registerPermissions() {
        Map<String, Boolean> children = new LinkedHashMap<>();
        for (int i = 1; i <= HomeData.MAX_SLOTS; i++) {
            String node = "dhome.limit." + i;
            children.put(node, true);
            if (Bukkit.getPluginManager().getPermission(node) == null) {
                Bukkit.getPluginManager().addPermission(new Permission(node, PermissionDefault.FALSE));
            }
        }
        if (Bukkit.getPluginManager().getPermission("dhome.limit.*") == null) {
            Bukkit.getPluginManager().addPermission(new Permission("dhome.limit.*",
                    "Unlock all home slots", PermissionDefault.OP, children));
        }
    }

    // ---------- Helpers ----------
    public String color(String s) {
        return ChatColor.translateAlternateColorCodes('&', s);
    }

    public String prefix() {
        return color(getConfig().getString("prefix", "&8[&fDang&aCraft&bSMP&8] "));
    }

    public void say(Player p, String msg) {
        p.sendMessage(prefix() + color(msg));
    }

    // The highest dhome.limit.N the player has
    public int limitOf(Player p) {
        for (int i = HomeData.MAX_SLOTS; i >= 1; i--) {
            if (p.hasPermission("dhome.limit." + i)) return i;
        }
        int def = getConfig().getInt("default-limit", 1);
        return Math.max(0, Math.min(HomeData.MAX_SLOTS, def));
    }

    public void teleport(Player p, HomeData.Home h) {
        Location l = h.toLocation();
        if (l == null) {
            say(p, "&cThat home's world no longer exists.");
            return;
        }
        p.teleport(l);
        say(p, "&aTeleported to &f" + color(h.name) + "&a.");
        p.playSound(p.getLocation(), "entity.enderman.teleport", 0.6f, 1f);
    }

    // ---------- Commands ----------
    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        if (a.length > 0 && a[0].equalsIgnoreCase("reload")) {
            if (!s.hasPermission("dhome.admin")) {
                s.sendMessage(prefix() + color("&cYou don't have permission."));
                return true;
            }
            reloadConfig();
            s.sendMessage(prefix() + color("&aConfig reloaded."));
            return true;
        }

        if (!(s instanceof Player p)) {
            s.sendMessage("Only players can use this command.");
            return true;
        }
        if (!p.hasPermission("dhome.use")) {
            say(p, "&cYou don't have permission.");
            return true;
        }

        if (a.length == 0) {
            gui.openMain(p);
            return true;
        }
        quickTeleport(p, String.join(" ", a));
        return true;
    }

    private void quickTeleport(Player p, String query) {
        int slot = 0;
        try {
            int n = Integer.parseInt(query.trim());
            if (n >= 1 && n <= HomeData.MAX_SLOTS) slot = n;
        } catch (NumberFormatException ignored) {
        }
        if (slot == 0) slot = data.findByName(p.getUniqueId(), query);

        HomeData.Home h = slot > 0 ? data.get(p.getUniqueId(), slot) : null;
        if (h == null) {
            say(p, "&cYou don't have a home called &f" + query + "&c. Use &f/dhome &cto see your homes.");
            return;
        }
        if (slot > limitOf(p)) {
            say(p, "&cThat slot is locked. You need &fdhome.limit." + slot + "&c.");
            return;
        }
        teleport(p, h);
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command c, String l, String[] a) {
        List<String> out = new ArrayList<>();
        if (a.length == 1) {
            if (s instanceof Player p) out.addAll(data.names(p.getUniqueId()));
            if (s.hasPermission("dhome.admin")) out.add("reload");
        }
        List<String> res = new ArrayList<>();
        String pre = a.length > 0 ? a[a.length - 1].toLowerCase() : "";
        for (String x : out) {
            if (x.toLowerCase().startsWith(pre)) res.add(x);
        }
        return res;
    }
}
