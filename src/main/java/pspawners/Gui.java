package pspawners;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class Gui {

    public static final int PAGE_SIZE = 45;

    private Gui() {
    }

    public static final class Holder implements InventoryHolder {
        public final String key;
        public final boolean storage;
        public final boolean blockManager;
        public int page;
        private Inventory inventory;

        public Holder(String key, boolean storage) {
            this(key, storage, false);
        }

        public Holder(String key, boolean storage, boolean blockManager) {
            this.key = key;
            this.storage = storage;
            this.blockManager = blockManager;
        }

        public void setInventory(Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public Inventory getInventory() {
            return inventory;
        }
    }

    public static String name(SpawnerData data) {
        return Util.pretty(data.type.name());
    }

    public static List<Map.Entry<Material, Long>> entries(SpawnerData data) {
        List<Map.Entry<Material, Long>> list = new ArrayList<>();
        for (Map.Entry<Material, Long> e : data.items.entrySet()) {
            if (!e.getKey().isAir() && e.getValue() > 0) {
                list.add(e);
            }
        }
        return list;
    }

    public static int slot(PSpawners plugin, String path, int fallback) {
        return plugin.gui().getInt(path + ".slot", fallback);
    }

    private static int inventorySize(PSpawners plugin, String path, int fallback) {
        int size = plugin.gui().getInt(path, fallback);
        return Math.max(9, Math.min(54, (size / 9) * 9));
    }

    private static boolean validSlot(int slot, int size) {
        return slot >= 0 && slot < size;
    }

    private static void playSound(Player player, Sound sound) {
        player.playSound(player.getLocation(), sound, 1.0f, 1.0f);
    }

    private static void setSlot(Inventory inv, int slot, ItemStack item) {
        if (item.getType().isAir()) {
            return;
        }
        if (validSlot(slot, inv.getSize())) {
            inv.setItem(slot, item);
        }
    }

    private static ItemStack build(ConfigurationSection sec, String... pairs) {
        Material mat = Material.matchMaterial(sec.getString("material", "STONE"));
        if (mat == null) {
            mat = Material.STONE;
        }
        if (mat.isAir()) {
            return new ItemStack(Material.AIR);
        }
        if (!mat.isItem()) {
            mat = Material.STONE;
        }
        String tex = sec.getString("texture", "");
        ItemStack item = tex == null || tex.isBlank() ? new ItemStack(mat) : Util.head(tex);
        return Util.style(item, sec.getString("name", " "), sec.getStringList("lore"), pairs);
    }

    private static void place(PSpawners plugin, Inventory inv, String path, int fallback, String... pairs) {
        ConfigurationSection sec = plugin.gui().getConfigurationSection(path);
        if (sec == null) {
            return;
        }
        setSlot(inv, slot(plugin, path, fallback), build(sec, pairs));
    }

    private static void clear(Inventory inv) {
        for (int i = 0; i < inv.getSize(); i++) {
            inv.setItem(i, null);
        }
    }

    private static void fill(PSpawners plugin, Inventory inv, String path) {
        ConfigurationSection sec = plugin.gui().getConfigurationSection(path);
        if (sec == null) {
            return;
        }
        ItemStack filler = build(sec);
        if (filler.getType().isAir()) {
            return;
        }
        for (int i = 0; i < inv.getSize(); i++) {
            inv.setItem(i, filler);
        }
    }

    public static void openMenu(PSpawners plugin, Player player, SpawnerData data) {
        Holder h = new Holder(data.key(), false);
        String title = Util.replace(plugin.gui().getString("menu.title", "%mob%"), "%mob%", name(data));
        Inventory inv = Bukkit.createInventory(h, inventorySize(plugin, "menu.size", 27), Util.color(title));
        h.setInventory(inv);
        fillMenu(plugin, player, inv, data);
        player.openInventory(inv);
    }

    public static void openStorage(PSpawners plugin, Player player, SpawnerData data, int page) {
        Holder h = new Holder(data.key(), true);
        h.page = page;
        String title = Util.replace(plugin.gui().getString("storage.title", "%mob%"), "%mob%", name(data));
        Inventory inv = Bukkit.createInventory(h, inventorySize(plugin, "storage.size", 54), Util.color(title));
        h.setInventory(inv);
        fillStorage(plugin, player, inv, data, h);
        player.openInventory(inv);
        playSound(player, Sound.BLOCK_CHEST_OPEN);
    }

    public static void fillMenu(PSpawners plugin, Player player, Inventory inv, SpawnerData data) {
        YamlConfiguration gui = plugin.gui();
        SpawnerManager mgr = plugin.manager();
        clear(inv);
        fill(plugin, inv, "menu.filler");

        String status = gui.getString(data.enabled ? "menu.status-on" : "menu.status-off", "");
        String[] ph = {
                "%mob%", name(data),
                "%stack%", String.valueOf(data.stack),
                "%items%", String.valueOf(data.totalItems()),
                "%cap%", String.valueOf(plugin.getConfig().getLong("storage.max-items", 100000)),
                "%xp%", String.valueOf(data.xp),
                "%delay%", delayText(mgr.delaySeconds(data)),
                "%value%", Util.money(mgr.estimate(player, data)),
                "%status%", status
        };

        place(plugin, inv, "menu.info", 4, ph);
        place(plugin, inv, "menu.storage", 12, ph);
        place(plugin, inv, "menu.xp", 13, ph);
        place(plugin, inv, "menu.sell", 14, ph);

        ConfigurationSection toggle = gui.getConfigurationSection("menu.toggle");
        if (toggle != null) {
            ConfigurationSection state = toggle.getConfigurationSection(data.enabled ? "on" : "off");
            if (state != null) {
                setSlot(inv, toggle.getInt("slot", 22), build(state, ph));
            }
        }

        int maxLooting = plugin.getConfig().getInt("looting.max-level", 3);
        int maxFire = plugin.getConfig().getInt("fire-aspect.max-level", 2);
        bookSlot(plugin, inv, "menu.looting", 10, "looting", data.looting, maxLooting, ph);
        bookSlot(plugin, inv, "menu.fire", 16, "fire_aspect", data.fire, maxFire, ph);
    }

    private static String delayText(double delay) {
        return delay == Math.rint(delay) ? String.valueOf((long) delay) : String.valueOf(delay);
    }

    private static void bookSlot(PSpawners plugin, Inventory inv, String path, int fallback, String ench, int level, int max, String... ph) {
        ConfigurationSection parent = plugin.gui().getConfigurationSection(path);
        if (parent == null) {
            return;
        }
        int slot = slot(plugin, path, fallback);
        if (!validSlot(slot, inv.getSize())) {
            return;
        }
        String[] pairs = new String[ph.length + 4];
        System.arraycopy(ph, 0, pairs, 0, ph.length);
        pairs[ph.length] = "%level%";
        pairs[ph.length + 1] = String.valueOf(level);
        pairs[ph.length + 2] = "%max%";
        pairs[ph.length + 3] = String.valueOf(max);
        if (level > 0) {
            ConfigurationSection filled = parent.getConfigurationSection("filled");
            if (filled != null) {
                setSlot(inv, slot, Util.style(Util.book(ench, level), filled.getString("name"), filled.getStringList("lore"), pairs));
            }
        } else {
            ConfigurationSection empty = parent.getConfigurationSection("empty");
            if (empty != null) {
                setSlot(inv, slot, build(empty, pairs));
            }
        }
    }

    public static void fillStorage(PSpawners plugin, Player player, Inventory inv, SpawnerData data, Holder holder) {
        YamlConfiguration gui = plugin.gui();
        SpawnerManager mgr = plugin.manager();
        List<Map.Entry<Material, Long>> list = entries(data);
        int pages = Math.max(1, (list.size() + PAGE_SIZE - 1) / PAGE_SIZE);
        if (holder.page >= pages) {
            holder.page = pages - 1;
        }
        clear(inv);
        fill(plugin, inv, "storage.filler");
        for (int i = 0; i < PAGE_SIZE && i < inv.getSize(); i++) {
            inv.setItem(i, null);
        }
        int start = holder.page * PAGE_SIZE;
        List<String> lore = gui.getStringList("storage.item-lore");
        for (int i = 0; i < PAGE_SIZE && start + i < list.size() && i < inv.getSize(); i++) {
            Material mat = list.get(start + i).getKey();
            long total = list.get(start + i).getValue();
            double price = mgr.price(player, mat);
            int show = (int) Math.min(total, mat.getMaxStackSize());
            ItemStack display = new ItemStack(mat, show);
            inv.setItem(i, Util.style(display, null, lore,
                    "%total%", String.valueOf(total),
                    "%price%", Util.money(price),
                    "%value%", Util.money(price * total)));
        }

        place(plugin, inv, "storage.funnel", 48);

        String[] ph = {
                "%mob%", name(data),
                "%value%", Util.money(mgr.estimate(player, data)),
                "%page%", String.valueOf(holder.page + 1),
                "%pages%", String.valueOf(pages)
        };
        if (holder.page > 0) {
            place(plugin, inv, "storage.prev", 46, ph);
        }
        place(plugin, inv, "storage.back", 45, ph);
        place(plugin, inv, "storage.close", 49, ph);
        place(plugin, inv, "storage.sell", 50, ph);
        if (holder.page + 1 < pages) {
            place(plugin, inv, "storage.next", 53, ph);
        }
    }

    public static void openBlockManagerGUI(PSpawners plugin, Player player, SpawnerData data) {
        Holder h = new Holder(data.key(), true, true);
        int size = inventorySize(plugin, "filter.size", 45);
        String title = plugin.gui().getString("filter.title", "Filtro de Drops");
        Inventory inv = Bukkit.createInventory(h, size, Util.color(title));
        h.setInventory(inv);

        ConfigurationSection divSec = plugin.gui().getConfigurationSection("filter.divider");
        if (divSec != null) {
            ItemStack divider = build(divSec);
            if (!divider.getType().isAir()) {
                for (int row = 0; row < size / 9; row++) {
                    inv.setItem(row * 9 + 4, divider);
                }
            }
        }

        List<Material> possible = plugin.manager().mobDropMaterials(data.type);
        int[] leftSlots = {0, 1, 2, 3, 9, 10, 11, 12, 18, 19, 20, 21, 27, 28, 29, 30, 36, 37, 38, 39};
        int[] rightSlots = {5, 6, 7, 8, 14, 15, 16, 17, 23, 24, 25, 26, 32, 33, 34, 35, 41, 42, 43, 44};
        List<String> blockLore = plugin.gui().getStringList("filter.block-lore");
        List<String> unblockLore = plugin.gui().getStringList("filter.unblock-lore");

        int left = 0;
        for (Material mat : possible) {
            if (left >= leftSlots.length) {
                break;
            }
            if (data.blockedDrops.contains(mat)) {
                continue;
            }
            ItemStack item = new ItemStack(mat, 1);
            Util.style(item, null, blockLore, "%material%", Util.pretty(mat.name()));
            if (leftSlots[left] < size) {
                inv.setItem(leftSlots[left], item);
            }
            left++;
        }

        int right = 0;
        for (Material mat : data.blockedDrops) {
            if (right >= rightSlots.length) {
                break;
            }
            ItemStack item = new ItemStack(mat, 1);
            Util.style(item, null, unblockLore, "%material%", Util.pretty(mat.name()));
            if (rightSlots[right] < size) {
                inv.setItem(rightSlots[right], item);
            }
            right++;
        }

        place(plugin, inv, "filter.back", 40);
        player.openInventory(inv);
        playSound(player, Sound.BLOCK_ENDER_CHEST_OPEN);
    }
}
