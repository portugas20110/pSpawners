package pspawners;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.CreatureSpawner;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

public final class SpawnerManager {

    public static final class Drop {
        public final Material material;
        public final int min;
        public final int max;
        public final double chance;

        public Drop(Material material, int min, int max, double chance) {
            this.material = material;
            this.min = min;
            this.max = max;
            this.chance = chance;
        }
    }

    public static final class MobConfig {
        public int xp;
        public double delay = -1;
        public final List<Drop> drops = new ArrayList<>();
    }

    public static final class Sale {
        public final Map<Material, Long> items;
        public final double total;

        public Sale(Map<Material, Long> items, double total) {
            this.items = items;
            this.total = total;
        }
    }

    private final PSpawners plugin;
    private final NamespacedKey typeKey;
    private final Map<String, SpawnerData> spawners = new HashMap<>();
    private final Map<EntityType, MobConfig> mobs = new LinkedHashMap<>();
    private final Map<Material, Double> prices = new HashMap<>();
    private final Map<Material, Material> cooked = new HashMap<>();
    private final Set<String> prepared = new HashSet<>();
    private volatile Map<String, Double> egoPrices = Collections.emptyMap();
    private BukkitTask egoTask;

    public SpawnerManager(PSpawners plugin) {
        this.plugin = plugin;
        this.typeKey = new NamespacedKey(plugin, "spawner_type");
    }

    public void reloadAll() {
        mobs.clear();
        prices.clear();
        cooked.clear();
        prepared.clear();

        YamlConfiguration mobFile = YamlConfiguration.loadConfiguration(new File(plugin.getDataFolder(), "mobs.yml"));
        for (String name : mobFile.getKeys(false)) {
            EntityType type = parseType(name);
            ConfigurationSection sec = mobFile.getConfigurationSection(name);
            if (type == null || sec == null) {
                continue;
            }
            MobConfig cfg = new MobConfig();
            cfg.xp = sec.getInt("xp", 0);
            cfg.delay = sec.getDouble("delay-seconds", -1);
            ConfigurationSection drops = sec.getConfigurationSection("drops");
            if (drops != null) {
                for (String dn : drops.getKeys(false)) {
                    Material mat = Material.matchMaterial(dn);
                    ConfigurationSection ds = drops.getConfigurationSection(dn);
                    if (mat == null || !mat.isItem() || ds == null) {
                        continue;
                    }
                    int min = ds.getInt("min", 1);
                    int max = ds.getInt("max", min);
                    if (max > 0) {
                        cfg.drops.add(new Drop(mat, min, max, ds.getDouble("chance", 100)));
                    }
                }
            }
            mobs.put(type, cfg);
        }

        YamlConfiguration priceFile = YamlConfiguration.loadConfiguration(new File(plugin.getDataFolder(), "prices.yml"));
        for (String name : priceFile.getKeys(false)) {
            Material mat = Material.matchMaterial(name);
            if (mat != null && mat.isItem()) {
                double val = priceFile.getDouble(name);
                if (val > 0) {
                    prices.put(mat, val);
                }
            }
        }

        ConfigurationSection cookedSec = plugin.getConfig().getConfigurationSection("cooked-map");
        if (cookedSec != null) {
            for (String name : cookedSec.getKeys(false)) {
                Material raw = Material.matchMaterial(name);
                Material done = Material.matchMaterial(String.valueOf(cookedSec.getString(name)));
                if (raw != null && done != null && raw.isItem() && done.isItem()) {
                    cooked.put(raw, done);
                }
            }
        }
    }

    public EntityType parseType(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        try {
            return EntityType.valueOf(name.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    public boolean hasMob(EntityType type) {
        return type != null && mobs.containsKey(type);
    }

    public List<Material> mobDropMaterials(EntityType type) {
        List<Material> res = new ArrayList<>();
        MobConfig cfg = mobs.get(type);
        if (cfg != null) {
            for (Drop d : cfg.drops) {
                if (!res.contains(d.material)) {
                    res.add(d.material);
                }
            }
        }
        return res;
    }

    public List<String> mobNames() {
        List<String> names = new ArrayList<>();
        for (EntityType type : mobs.keySet()) {
            names.add(type.name().toLowerCase(Locale.ROOT));
        }
        return names;
    }

    public double delaySeconds(SpawnerData data) {
        MobConfig cfg = mobs.get(data.type);
        if (cfg != null && cfg.delay > 0) {
            return cfg.delay;
        }
        return plugin.getConfig().getDouble("mob-delay-seconds", 15);
    }

    private double fallbackPrice(Material mat) {
        Double ego = egoPrices.get(mat.name());
        return ego != null ? ego : prices.getOrDefault(mat, 0.0);
    }

    public double price(Player player, Material mat) {
        SellHook hook = plugin.sellHook();
        if (hook != null && hook.available()) {
            Double val = hook.value(player, mat);
            if (val != null) {
                return val;
            }
        }
        return fallbackPrice(mat);
    }

    public double estimate(Player player, SpawnerData data) {
        double sum = 0;
        for (Map.Entry<Material, Long> e : data.items.entrySet()) {
            double val = price(player, e.getKey());
            if (val > 0) {
                sum += val * e.getValue();
            }
        }
        return sum;
    }

    public Sale prepareSale(Player player, SpawnerData data) {
        Map<Material, Long> sold = new LinkedHashMap<>();
        double total = 0;
        for (Map.Entry<Material, Long> e : data.items.entrySet()) {
            double val = price(player, e.getKey());
            if (val > 0) {
                sold.put(e.getKey(), e.getValue());
                total += val * e.getValue();
            }
        }
        return new Sale(sold, total);
    }

    public void applySale(SpawnerData data, Sale sale) {
        for (Map.Entry<Material, Long> e : sale.items.entrySet()) {
            long left = data.items.getOrDefault(e.getKey(), 0L) - e.getValue();
            if (left > 0) {
                data.items.put(e.getKey(), left);
            } else {
                data.items.remove(e.getKey());
            }
        }
    }

    public SpawnerData get(Block block) {
        return spawners.get(SpawnerData.key(block));
    }

    public SpawnerData get(String key) {
        return spawners.get(key);
    }

    public SpawnerData register(Block block, EntityType type) {
        SpawnerData data = new SpawnerData(block.getWorld().getName(), block.getX(), block.getY(), block.getZ(), type);
        data.lastProduce = System.currentTimeMillis();
        String key = data.key();
        spawners.put(key, data);
        prepared.add(key);
        prepare(block, data);
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (spawners.get(key) != data) {
                return;
            }
            if (block.getType() != Material.SPAWNER) {
                spawners.remove(key);
                prepared.remove(key);
                return;
            }
            prepare(block, data);
        });
        return data;
    }

    private void prepare(Block block, SpawnerData data) {
        if (!(block.getState() instanceof CreatureSpawner spawner)) {
            return;
        }
        spawner.setSpawnedType(data.type);
        spawner.setRequiredPlayerRange(plugin.getConfig().getInt("spawner.required-player-range", 16));
        spawner.setMaxNearbyEntities(plugin.getConfig().getInt("spawner.max-nearby-entities", 0));
        spawner.update(true, false);
    }

    public void remove(Block block) {
        String key = SpawnerData.key(block);
        spawners.remove(key);
        prepared.remove(key);
    }

    public void unprepareWorld(String world) {
        prepared.removeIf(key -> key.startsWith(world + ";"));
    }

    public ItemStack pluginItem(EntityType type, int amount) {
        ItemStack item = vanillaItem(type, amount);
        ItemMeta meta = item.getItemMeta();
        String mob = Util.pretty(type.name());
        meta.displayName(Util.color(plugin.getConfig().getString("messages.item-name", "&e%mob% Spawner").replace("%mob%", mob)));
        List<net.kyori.adventure.text.Component> lore = new ArrayList<>();
        for (String line : plugin.getConfig().getStringList("item-lore")) {
            lore.add(Util.color(line.replace("%mob%", mob)));
        }
        meta.lore(lore);
        meta.getPersistentDataContainer().set(typeKey, PersistentDataType.STRING, type.name());
        item.setItemMeta(meta);
        return item;
    }

    public ItemStack vanillaItem(EntityType type, int amount) {
        ItemStack item = new ItemStack(Material.SPAWNER, Math.max(1, Math.min(64, amount)));
        if (item.getItemMeta() instanceof BlockStateMeta bm && bm.getBlockState() instanceof CreatureSpawner spawner) {
            spawner.setSpawnedType(type);
            bm.setBlockState(spawner);
            item.setItemMeta(bm);
        }
        return item;
    }

    public EntityType itemType(ItemStack item) {
        if (item.getType() != Material.SPAWNER) {
            return null;
        }
        ItemMeta meta = item.getItemMeta();
        return parseType(meta.getPersistentDataContainer().get(typeKey, PersistentDataType.STRING));
    }

    public EntityType vanillaType(ItemStack item) {
        if (item.getType() != Material.SPAWNER) {
            return null;
        }
        if (item.getItemMeta() instanceof BlockStateMeta bm && bm.getBlockState() instanceof CreatureSpawner spawner) {
            return spawner.getSpawnedType();
        }
        return null;
    }

    public void tick() {
        long now = System.currentTimeMillis();
        Iterator<SpawnerData> it = spawners.values().iterator();
        while (it.hasNext()) {
            SpawnerData d = it.next();
            World w = Bukkit.getWorld(d.world);
            if (w == null || !w.isChunkLoaded(d.x >> 4, d.z >> 4)) {
                continue;
            }
            Block b = w.getBlockAt(d.x, d.y, d.z);
            if (b.getType() != Material.SPAWNER) {
                prepared.remove(d.key());
                it.remove();
                continue;
            }
            if (prepared.add(d.key())) {
                prepare(b, d);
            }
            if (!d.enabled) {
                d.lastProduce = now;
                continue;
            }
            MobConfig cfg = mobs.get(d.type);
            if (cfg == null) {
                continue;
            }
            if (now - d.lastProduce < (long) (delaySeconds(d) * 1000.0)) {
                continue;
            }
            d.lastProduce = now;
            produce(d, cfg);
        }
    }

    private void produce(SpawnerData d, MobConfig cfg) {
        FileConfiguration conf = plugin.getConfig();
        long cap = conf.getLong("storage.max-items", 100000);
        long total = d.totalItems();
        if (total >= cap) {
            return;
        }
        int maxStack = conf.getInt("max-stack", 100);
        int stack = Math.min(d.stack, maxStack);
        long extra = (long) d.looting * conf.getInt("looting.extra-amount-per-level", 1);
        double bonus = d.looting * conf.getDouble("looting.chance-bonus-per-level", 1.0);
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        Map<Material, Long> gained = new LinkedHashMap<>();
        for (int i = 0; i < stack; i++) {
            for (Drop drop : cfg.drops) {
                boolean common = drop.chance >= 100;
                if (rnd.nextDouble() * 100 >= drop.chance + (common ? 0 : bonus)) {
                    continue;
                }
                int max = drop.max + (common && drop.max > 0 ? (int) extra : 0);
                int min = Math.min(drop.min, max);
                int amount = max <= min ? max : rnd.nextInt(min, max + 1);
                if (amount <= 0) {
                    continue;
                }
                Material mat = drop.material;
                if (d.blockedDrops.contains(mat)) {
                    continue;
                }
                if (d.fire > 0) {
                    mat = cooked.getOrDefault(mat, mat);
                }
                if (d.blockedDrops.contains(mat)) {
                    continue;
                }
                gained.merge(mat, (long) amount, Long::sum);
            }
        }
        for (Map.Entry<Material, Long> e : gained.entrySet()) {
            long space = cap - total;
            if (space <= 0) {
                break;
            }
            long add = Math.min(space, e.getValue());
            if (add > 0) {
                d.items.merge(e.getKey(), add, Long::sum);
                total += add;
            }
        }
        if (cfg.xp > 0) {
            d.xp += (long) cfg.xp * stack;
        }
    }

    public void loadData() {
        spawners.clear();
        prepared.clear();
        File file = new File(plugin.getDataFolder(), "data.yml");
        if (!file.exists()) {
            return;
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        int legacy = 0;
        int invalid = 0;
        for (Map<?, ?> map : yaml.getMapList("spawners")) {
            if (map == null) {
                invalid++;
                continue;
            }
            if (map.get("item") != null) {
                legacy++;
                continue;
            }
            SpawnerData data = SpawnerData.fromMap(map);
            if (data == null) {
                invalid++;
                continue;
            }
            spawners.put(data.key(), data);
        }
        if (legacy > 0) {
            plugin.getLogger().warning("Ignorando " + legacy + " spawner(s) de item da versao antiga em data.yml.");
        }
        if (invalid > 0) {
            plugin.getLogger().warning("Ignorando " + invalid + " registro(s) invalido(s) em data.yml.");
        }
    }

    private List<Map<String, Object>> snapshot() {
        List<Map<String, Object>> list = new ArrayList<>(spawners.size());
        for (SpawnerData d : spawners.values()) {
            list.add(d.toMap());
        }
        return list;
    }

    private synchronized void write(List<Map<String, Object>> list) {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("spawners", list);
        try {
            plugin.getDataFolder().mkdirs();
            yaml.save(new File(plugin.getDataFolder(), "data.yml"));
        } catch (IOException ex) {
            plugin.getLogger().warning("Falha ao salvar data.yml: " + ex.getMessage());
        }
    }

    public void saveData() {
        write(snapshot());
    }

    // snapshot sai na main; a escrita pesada vai pra thread async
    public void saveDataAsync() {
        List<Map<String, Object>> snap = snapshot();
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> write(snap));
    }

    public void startEgoTask() {
        stopEgoTask();
        egoPrices = Collections.emptyMap();
        if (!plugin.getConfig().getBoolean("egomarket.integracao", true)) {
            return;
        }
        long sec = Math.max(1L, plugin.getConfig().getLong("egomarket.refresh-seconds", 30));
        egoTask = Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, this::loadEgoPrices, 20L, sec * 20L);
    }

    public void stopEgoTask() {
        if (egoTask != null) {
            egoTask.cancel();
            egoTask = null;
        }
    }

    private void loadEgoPrices() {
        File file = new File(new File(plugin.getDataFolder().getParentFile(), "EgoMarket"), "cycle.yml");
        if (!file.exists()) {
            egoPrices = Collections.emptyMap();
            return;
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        ConfigurationSection sec = yaml.getConfigurationSection("prices");
        if (sec == null) {
            egoPrices = Collections.emptyMap();
            return;
        }
        Map<String, Double> map = new HashMap<>();
        for (String key : sec.getKeys(false)) {
            double val = sec.getDouble(key);
            if (val > 0) {
                map.put(key.toUpperCase(Locale.ROOT), val);
            }
        }
        egoPrices = map;
    }
}
