package my.dangsethome;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class HomeGui implements Listener {

    // Main menu: slots 0-49 are homes 1-50
    private static final int MAIN_SIZE = 54;
    private static final int INFO_SLOT = 51;
    private static final int CLOSE_SLOT = 53;

    // Home menu
    private static final int MENU_SIZE = 27;
    private static final int M_ICON = 4;
    private static final int B_TELEPORT = 11;
    private static final int B_SETHERE = 12;
    private static final int B_ICON = 13;
    private static final int B_NAME = 14;
    private static final int B_DELETE = 15;
    private static final int B_BACK = 22;

    private static class MainHolder implements InventoryHolder {
        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    private static class MenuHolder implements InventoryHolder {
        final int slot;

        MenuHolder(int slot) {
            this.slot = slot;
        }

        @Override
        public Inventory getInventory() {
            return null;
        }
    }

    private final DangSetHome plugin;
    private final HomeData data;

    private final Map<UUID, Integer> pickIcon = new HashMap<>();
    private final Map<UUID, long[]> confirm = new HashMap<>();
    private final Map<UUID, long[]> renaming = new ConcurrentHashMap<>();

    public HomeGui(DangSetHome plugin, HomeData data) {
        this.plugin = plugin;
        this.data = data;
    }

    // ---------- Helpers ----------
    private void later(Runnable r) {
        Bukkit.getScheduler().runTask(plugin, r);
    }

    private void say(Player p, String msg) {
        plugin.say(p, msg);
    }

    private void sound(Player p, String name) {
        p.playSound(p.getLocation(), name, 0.7f, 1f);
    }

    private ItemStack item(Material mat, String name, String... lore) {
        ItemStack it = new ItemStack(mat);
        ItemMeta m = it.getItemMeta();
        m.setDisplayName(plugin.color(name));
        if (lore.length > 0) {
            List<String> l = new ArrayList<>();
            for (String s : lore) l.add(plugin.color(s));
            m.setLore(l);
        }
        m.addItemFlags(ItemFlag.values());
        it.setItemMeta(m);
        return it;
    }

    private void fill(Inventory inv) {
        ItemStack pane = item(Material.GRAY_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < inv.getSize(); i++) inv.setItem(i, pane);
    }

    private String coords(HomeData.Home h) {
        return (int) h.x + ", " + (int) h.y + ", " + (int) h.z;
    }

    private String niceName(Material m) {
        StringBuilder sb = new StringBuilder();
        for (String w : m.name().toLowerCase().split("_")) {
            if (w.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
        }
        return sb.toString();
    }

    private void clearPending(Player p) {
        UUID id = p.getUniqueId();
        pickIcon.remove(id);
        confirm.remove(id);
        renaming.remove(id);
    }

    // ---------- Main menu ----------
    public void openMain(Player p) {
        clearPending(p);
        UUID id = p.getUniqueId();
        int limit = plugin.limitOf(p);

        Inventory inv = Bukkit.createInventory(new MainHolder(), MAIN_SIZE,
                plugin.color("&fDang&aCraft&bSMP &8- Homes"));
        fill(inv);

        for (int slot = 1; slot <= HomeData.MAX_SLOTS; slot++) {
            inv.setItem(slot - 1, mainItem(id, slot, slot <= limit));
        }

        inv.setItem(INFO_SLOT, item(Material.BOOK, "&e&lYour Homes",
                "",
                "&7Homes used: &f" + data.count(id) + "&7/&f" + limit,
                "&7Slots unlocked: &f" + limit + "&7/&f" + HomeData.MAX_SLOTS,
                "",
                "&7Get more slots with a higher rank."));
        inv.setItem(CLOSE_SLOT, item(Material.BARRIER, "&c&lClose"));

        p.openInventory(inv);
    }

    private ItemStack mainItem(UUID id, int slot, boolean unlocked) {
        HomeData.Home h = data.get(id, slot);

        if (!unlocked) {
            if (h != null) {
                return item(Material.RED_STAINED_GLASS_PANE, "&c&lSlot " + slot + " &8(Locked)",
                        "",
                        "&7Your home in this slot is saved,",
                        "&7but you need &fdhome.limit." + slot,
                        "&7to use it.");
            }
            return item(Material.RED_STAINED_GLASS_PANE, "&c&lSlot " + slot + " &8(Locked)",
                    "",
                    "&7Unlock this slot with the permission",
                    "&fdhome.limit." + slot);
        }

        if (h == null) {
            return item(Material.LIGHT_GRAY_STAINED_GLASS_PANE, "&7Home " + slot + " &8(Empty)",
                    "",
                    "&aClick &7to set a home here",
                    "&7at your current location.");
        }
        return homeItem(h, slot, true);
    }

    // The home's icon with its name and location
    private ItemStack homeItem(HomeData.Home h, int slot, boolean clickHint) {
        List<String> lore = new ArrayList<>();
        lore.add("");
        lore.add("&7Slot: &f" + slot);
        lore.add("&7World: &f" + h.world);
        lore.add("&7Coords: &f" + coords(h));
        if (clickHint) {
            lore.add("");
            lore.add("&eClick &7to manage this home");
        }
        return item(h.icon, "&a" + h.name, lore.toArray(new String[0]));
    }

    // ---------- Home menu ----------
    private void enterMenu(Player p, int slot) {
        clearPending(p);
        openMenu(p, slot);
    }

    private void openMenu(Player p, int slot) {
        UUID id = p.getUniqueId();
        HomeData.Home h = data.get(id, slot);
        if (h == null) {
            openMain(p);
            return;
        }

        Inventory inv = Bukkit.createInventory(new MenuHolder(slot), MENU_SIZE,
                plugin.color("&fDang&aCraft&bSMP &8- Home " + slot));
        fill(inv);

        Location l = p.getLocation();
        String here = (int) l.getX() + ", " + (int) l.getY() + ", " + (int) l.getZ();

        inv.setItem(M_ICON, homeItem(h, slot, false));
        inv.setItem(B_TELEPORT, item(Material.ENDER_PEARL, "&b&lTeleport",
                "", "&7Teleport to this home."));
        inv.setItem(B_SETHERE, item(Material.COMPASS, "&e&lSet Home On Your Coordinates",
                "", "&7Move this home to where you stand.", "&7You are at: &f" + here));
        inv.setItem(B_ICON, item(Material.ITEM_FRAME, "&d&lSet The Home Icon",
                "", "&7Click here, then click any item", "&7in your inventory to use it", "&7as the icon.",
                "", "&7Current: &f" + niceName(h.icon)));
        inv.setItem(B_NAME, item(Material.NAME_TAG, "&6&lSet The Home Name",
                "", "&7Click here, then type the new", "&7name in chat.", "",
                "&7Current: &f" + plugin.color(h.name)));

        long[] c = confirm.get(id);
        boolean armed = c != null && c[0] == slot && System.currentTimeMillis() < c[1];
        inv.setItem(B_DELETE, armed
                ? item(Material.TNT, "&4&lClick Again To Confirm",
                "", "&cThis permanently deletes", "&cthis home.")
                : item(Material.RED_CONCRETE, "&c&lDelete Home",
                "", "&7Remove this home from the slot."));

        inv.setItem(B_BACK, item(Material.ARROW, "&e\u2190 Back"));

        p.openInventory(inv);
    }

    // ---------- Clicks ----------
    @EventHandler
    public void onClick(InventoryClickEvent e) {
        Inventory top = e.getView().getTopInventory();
        InventoryHolder holder = top.getHolder();
        if (!(holder instanceof MainHolder) && !(holder instanceof MenuHolder)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;

        Inventory clicked = e.getClickedInventory();
        if (clicked == null) return;

        // Clicking an item in the player's own inventory (used to choose an icon)
        if (clicked != top) {
            if (holder instanceof MenuHolder mh) pickIcon(p, mh.slot, e.getCurrentItem());
            return;
        }

        int raw = e.getSlot();
        if (holder instanceof MainHolder) {
            mainClick(p, raw);
        } else if (holder instanceof MenuHolder mh) {
            menuClick(p, mh.slot, raw);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        InventoryHolder h = e.getView().getTopInventory().getHolder();
        if (h instanceof MainHolder || h instanceof MenuHolder) e.setCancelled(true);
    }

    private void mainClick(Player p, int raw) {
        UUID id = p.getUniqueId();
        if (raw == CLOSE_SLOT) {
            p.closeInventory();
            return;
        }
        if (raw < 0 || raw >= HomeData.MAX_SLOTS) return;

        int slot = raw + 1;
        if (slot > plugin.limitOf(p)) {
            sound(p, "entity.villager.no");
            say(p, "&cThat slot is locked. You need &fdhome.limit." + slot + "&c.");
            return;
        }

        HomeData.Home h = data.get(id, slot);
        if (h == null) {
            data.put(id, slot, HomeData.at(p.getLocation(), "Home " + slot, Material.RED_BED));
            sound(p, "entity.experience_orb.pickup");
            say(p, "&aHome &fHome " + slot + " &aset at your location.");
            later(() -> openMain(p));
        } else {
            sound(p, "ui.button.click");
            later(() -> enterMenu(p, slot));
        }
    }

    private void menuClick(Player p, int slot, int raw) {
        UUID id = p.getUniqueId();
        HomeData.Home h = data.get(id, slot);
        if (h == null) {
            later(() -> openMain(p));
            return;
        }

        if (raw != B_DELETE) confirm.remove(id);
        if (raw != B_ICON) pickIcon.remove(id);

        switch (raw) {
            case B_BACK -> later(() -> openMain(p));

            case B_TELEPORT -> {
                p.closeInventory();
                plugin.teleport(p, h);
            }

            case B_SETHERE -> {
                HomeData.Home moved = HomeData.at(p.getLocation(), h.name, h.icon);
                data.put(id, slot, moved);
                sound(p, "entity.experience_orb.pickup");
                say(p, "&aHome &f" + plugin.color(h.name) + " &amoved to your current location.");
                later(() -> openMenu(p, slot));
            }

            case B_ICON -> {
                pickIcon.put(id, slot);
                sound(p, "ui.button.click");
                say(p, "&dNow click any item in &fyour inventory &dto use it as the icon.");
            }

            case B_NAME -> {
                renaming.put(id, new long[]{slot, System.currentTimeMillis() + 60_000L});
                p.closeInventory();
                say(p, "&6Type the new home name in chat. &7(Max 24 characters, you can use & colour codes.)");
                say(p, "&7Type &fcancel &7to keep the current name.");
            }

            case B_DELETE -> {
                long[] c = confirm.get(id);
                if (c != null && c[0] == slot && System.currentTimeMillis() < c[1]) {
                    confirm.remove(id);
                    data.remove(id, slot);
                    sound(p, "entity.item.break");
                    say(p, "&cDeleted home &f" + plugin.color(h.name) + "&c.");
                    later(() -> openMain(p));
                } else {
                    confirm.put(id, new long[]{slot, System.currentTimeMillis() + 8000L});
                    sound(p, "ui.button.click");
                    say(p, "&cClick &fDelete Home &cagain within 8 seconds to confirm.");
                    later(() -> openMenu(p, slot));
                }
            }

            default -> {
            }
        }
    }

    private void pickIcon(Player p, int slot, ItemStack clicked) {
        UUID id = p.getUniqueId();
        Integer pending = pickIcon.get(id);
        if (pending == null || pending.intValue() != slot) return;

        if (clicked == null || clicked.getType().isAir()) {
            say(p, "&cClick an item, not an empty slot.");
            return;
        }
        HomeData.Home h = data.get(id, slot);
        if (h == null) return;

        h.icon = clicked.getType();
        data.put(id, slot, h);
        pickIcon.remove(id);
        sound(p, "entity.experience_orb.pickup");
        say(p, "&aHome icon set to &f" + niceName(h.icon) + "&a.");
        later(() -> openMenu(p, slot));
    }

    // ---------- Rename through chat ----------
    @SuppressWarnings("deprecation")
    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncPlayerChatEvent e) {
        Player p = e.getPlayer();
        UUID id = p.getUniqueId();
        long[] r = renaming.get(id);
        if (r == null) return;

        // Timed out: let the message through as normal chat
        if (System.currentTimeMillis() > r[1]) {
            renaming.remove(id);
            return;
        }

        e.setCancelled(true);
        renaming.remove(id);
        String msg = e.getMessage().trim();
        int slot = (int) r[0];
        later(() -> applyName(p, slot, msg));
    }

    private void applyName(Player p, int slot, String msg) {
        UUID id = p.getUniqueId();
        HomeData.Home h = data.get(id, slot);
        if (h == null) return;

        if (msg.equalsIgnoreCase("cancel")) {
            say(p, "&7Rename cancelled.");
            openMenu(p, slot);
            return;
        }

        String plain = ChatColor.stripColor(plugin.color(msg));
        if (plain == null || plain.trim().isEmpty() || plain.length() > 24) {
            renaming.put(id, new long[]{slot, System.currentTimeMillis() + 60_000L});
            say(p, "&cThe name must be 1 to 24 characters (colour codes don't count). Try again, or type &fcancel&c.");
            return;
        }

        h.name = msg;
        data.put(id, slot, h);
        sound(p, "entity.experience_orb.pickup");
        say(p, "&aHome renamed to &f" + plugin.color(msg) + "&a.");
        openMenu(p, slot);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        clearPending(e.getPlayer());
    }
}
