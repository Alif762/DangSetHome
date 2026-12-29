package my.dangsethome;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

public class HomeData {

    public static final int MAX_SLOTS = 50;

    public static class Home {
        public String name = "Home";
        public Material icon = Material.RED_BED;
        public String world = "world";
        public double x;
        public double y;
        public double z;
        public float yaw;
        public float pitch;

        public Location toLocation() {
            World w = Bukkit.getWorld(world);
            if (w == null) return null;
            return new Location(w, x, y, z, yaw, pitch);
        }
    }

    private final File file;
    private final File oldFile;
    private final Logger log;
    private YamlConfiguration yml = new YamlConfiguration();

    public HomeData(File folder, Logger log) {
        this.file = new File(folder, "homes2.yml");
        this.oldFile = new File(folder, "homes.yml");
        this.log = log;
    }

    public void load() {
        if (!file.exists() && oldFile.exists()) {
            yml = new YamlConfiguration();
            migrate();
            save();
        } else {
            yml = YamlConfiguration.loadConfiguration(file);
        }
    }

    // Import homes saved by the old version (named homes) into numbered slots
    private void migrate() {
        YamlConfiguration old = YamlConfiguration.loadConfiguration(oldFile);
        ConfigurationSection users = old.getConfigurationSection("homes");
        if (users == null) return;
        int count = 0;
        for (String uuid : users.getKeys(false)) {
            ConfigurationSection mine = users.getConfigurationSection(uuid);
            if (mine == null) continue;
            List<String> names = new ArrayList<>(mine.getKeys(false));
            Collections.sort(names);
            int slot = 1;
            for (String n : names) {
                if (slot > MAX_SLOTS) break;
                ConfigurationSection s = mine.getConfigurationSection(n);
                if (s == null) continue;
                String b = "homes." + uuid + "." + slot;
                yml.set(b + ".name", n);
                yml.set(b + ".icon", Material.RED_BED.name());
                yml.set(b + ".world", s.getString("world", "world"));
                yml.set(b + ".x", s.getDouble("x"));
                yml.set(b + ".y", s.getDouble("y"));
                yml.set(b + ".z", s.getDouble("z"));
                yml.set(b + ".yaw", s.getDouble("yaw"));
                yml.set(b + ".pitch", s.getDouble("pitch"));
                slot++;
                count++;
            }
        }
        log.info("Imported " + count + " homes from the old homes.yml");
    }

    private void save() {
        try {
            yml.save(file);
        } catch (Exception e) {
            log.warning("Could not save homes2.yml: " + e.getMessage());
        }
    }

    public Home get(UUID id, int slot) {
        ConfigurationSection s = yml.getConfigurationSection("homes." + id + "." + slot);
        if (s == null) return null;
        Home h = new Home();
        h.name = s.getString("name", "Home " + slot);
        Material m = Material.matchMaterial(s.getString("icon", "RED_BED"));
        h.icon = (m == null || !m.isItem() || m.isAir()) ? Material.RED_BED : m;
        h.world = s.getString("world", "world");
        h.x = s.getDouble("x");
        h.y = s.getDouble("y");
        h.z = s.getDouble("z");
        h.yaw = (float) s.getDouble("yaw");
        h.pitch = (float) s.getDouble("pitch");
        return h;
    }

    public void put(UUID id, int slot, Home h) {
        String b = "homes." + id + "." + slot;
        yml.set(b + ".name", h.name);
        yml.set(b + ".icon", h.icon.name());
        yml.set(b + ".world", h.world);
        yml.set(b + ".x", h.x);
        yml.set(b + ".y", h.y);
        yml.set(b + ".z", h.z);
        yml.set(b + ".yaw", (double) h.yaw);
        yml.set(b + ".pitch", (double) h.pitch);
        save();
    }

    public void remove(UUID id, int slot) {
        yml.set("homes." + id + "." + slot, null);
        save();
    }

    public int count(UUID id) {
        ConfigurationSection s = yml.getConfigurationSection("homes." + id);
        return s == null ? 0 : s.getKeys(false).size();
    }

    // Name without colours, lower case, spaces as underscores
    public static String norm(String s) {
        String plain = ChatColor.stripColor(ChatColor.translateAlternateColorCodes('&', s));
        return plain == null ? "" : plain.toLowerCase().replace(' ', '_');
    }

    public int findByName(UUID id, String query) {
        String q = norm(query);
        ConfigurationSection s = yml.getConfigurationSection("homes." + id);
        if (s == null) return 0;
        for (String key : s.getKeys(false)) {
            try {
                int slot = Integer.parseInt(key);
                if (norm(s.getString(key + ".name", "")).equals(q)) return slot;
            } catch (NumberFormatException ignored) {
            }
        }
        return 0;
    }

    public List<String> names(UUID id) {
        List<String> out = new ArrayList<>();
        ConfigurationSection s = yml.getConfigurationSection("homes." + id);
        if (s == null) return out;
        for (String key : s.getKeys(false)) {
            out.add(norm(s.getString(key + ".name", "")));
        }
        return out;
    }

    public static Home at(Location l, String name, Material icon) {
        Home h = new Home();
        h.name = name;
        h.icon = icon;
        h.world = l.getWorld().getName();
        h.x = l.getX();
        h.y = l.getY();
        h.z = l.getZ();
        h.yaw = l.getYaw();
        h.pitch = l.getPitch();
        return h;
    }
}
