package my.dangsethome;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.permissions.Permission;
import org.bukkit.permissions.PermissionDefault;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class DangSetHome extends JavaPlugin implements CommandExecutor, TabCompleter, Listener {

    private HomeData data;
    private HomeGui gui;

    // Players who are waiting for a teleport countdown
    private final Map<UUID, BukkitTask> pending = new HashMap<>();

    @Override
    public void onEnable() {
        getConfig().addDefault("prefix", "&8[&fDang&aCraft&bSMP&8] ");
        getConfig().addDefault("default-limit", 1);
        getConfig().addDefault("teleport-delay-seconds", 5);
        getConfig().addDefault("cancel-on-move", true);
        getConfig().addDefault("cancel-on-damage", true);
        getConfig().options().copyDefaults(true);
        saveConfig();

        registerPermissions();

        getDataFolder().mkdirs();
        data = new HomeData(getDataFolder(), getLogger());
        data.load();

        gui = new HomeGui(this, data);
        Bukkit.getPluginManager().registerEvents(gui, this);
        Bukkit.getPluginManager().registerEvents(this, this);

        if (getCommand("dhome") != null) {
            getCommand("dhome").setExecutor(this);
            getCommand("dhome").setTabCompleter(this);
        }
    }

    @Override
    public void onDisable() {
        for (BukkitTask t : pending.values()) t.cancel();
        pending.clear();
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

    // ---------- Teleport with countdown ----------
    public void teleport(Player p, HomeData.Home h) {
        Location dest = h.toLocation();
        if (dest == null) {
            say(p, "&cThat home's world no longer exists.");
            return;
        }

        int seconds = Math.max(0, getConfig().getInt("teleport-delay-seconds", 5));

        // Operators and players with dhome.bypass teleport instantly
        if (p.isOp() || p.hasPermission("dhome.bypass") || seconds == 0) {
            finish(p, h, dest);
            return;
        }

        UUID id = p.getUniqueId();
        if (pending.containsKey(id)) {
            say(p, "&cYou are already teleporting.");
            return;
        }

        say(p, "&eTeleporting in &f" + seconds + " seconds&e"
                + (getConfig().getBoolean("cancel-on-move", true) ? ". Don't move!" : "."));

        BukkitTask task = new BukkitRunnable() {
            int left = seconds;

            @SuppressWarnings("deprecation")
            @Override
            public void run() {
                if (!p.isOnline()) {
                    pending.remove(id);
                    cancel();
                    return;
                }
                if (left <= 0) {
                    pending.remove(id);
                    cancel();
                    Location target = h.toLocation();
                    if (target == null) {
                        say(p, "&cThat home's world no longer exists.");
                        return;
                    }
                    finish(p, h, target);
                    return;
                }
                p.sendTitle(color("&a&lTeleporting"),
                        color("&7in &f" + left + "&7 second" + (left == 1 ? "" : "s")), 0, 25, 5);
                p.playSound(p.getLocation(), "block.note_block.hat", 0.7f, 1.2f);
                left--;
            }
        }.runTaskTimer(this, 0L, 20L);

        pending.put(id, task);
    }

    private void finish(Player p, HomeData.Home h, Location dest) {
        p.teleport(dest);
        say(p, "&aTeleported to &f" + color(h.name) + "&a.");
        p.playSound(p.getLocation(), "entity.enderman.teleport", 0.6f, 1f);
    }

    @SuppressWarnings("deprecation")
    private void cancelTeleport(Player p, String reason) {
        BukkitTask t = pending.remove(p.getUniqueId());
        if (t == null) return;
        t.cancel();
        p.sendTitle(color("&c&lCancelled"), color("&7" + reason), 0, 30, 10);
        say(p, "&cTeleport cancelled. &7(" + reason + ")");
    }

    // ---------- Cancel the countdown ----------
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        if (pending.isEmpty() || !getConfig().getBoolean("cancel-on-move", true)) return;
        Player p = e.getPlayer();
        if (!pending.containsKey(p.getUniqueId())) return;

        Location a = e.getFrom();
        Location b = e.getTo();
        if (b == null) return;
        // Turning your head is fine, moving to another block is not
        if (a.getBlockX() != b.getBlockX() || a.getBlockY() != b.getBlockY()
                || a.getBlockZ() != b.getBlockZ() || a.getWorld() != b.getWorld()) {
            cancelTeleport(p, "you moved");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (pending.isEmpty() || !getConfig().getBoolean("cancel-on-damage", true)) return;
        if (e.getEntity() instanceof Player p && pending.containsKey(p.getUniqueId())) {
            cancelTeleport(p, "you took damage");
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        BukkitTask t = pending.remove(e.getPlayer().getUniqueId());
        if (t != null) t.cancel();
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
