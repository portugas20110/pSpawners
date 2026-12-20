package pspawners;

import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.EntityType;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class SpawnerData {

    public final String world;
    public final int x;
    public final int y;
    public final int z;
    public final EntityType type;
    public int stack = 1;
    public boolean enabled = true;
    public int looting;
    public int fire;
    public long xp;
    public long lastProduce;
    public final Map<Material, Long> items = new LinkedHashMap<>();
    public final Set<Material> blockedDrops = new HashSet<>();

    public SpawnerData(String world, int x, int y, int z, EntityType type) {
        this.world = world;
        this.x = x;
        this.y = y;
        this.z = z;
        this.type = type;
    }

    public static String key(String world, int x, int y, int z) {
        return world + ";" + x + ";" + y + ";" + z;
    }

    public static String key(Block block) {
        return key(block.getWorld().getName(), block.getX(), block.getY(), block.getZ());
    }

    public String key() {
        return key(world, x, y, z);
    }

    public long totalItems() {
        long total = 0;
        for (long v : items.values()) {
            total += v;
        }
        return total;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("world", world);
        map.put("x", x);
        map.put("y", y);
        map.put("z", z);
        map.put("type", type.name());
        map.put("stack", stack);
        map.put("enabled", enabled);
        map.put("looting", looting);
        map.put("fire", fire);
        map.put("xp", xp);
        Map<String, Long> stored = new LinkedHashMap<>();
        for (Map.Entry<Material, Long> e : items.entrySet()) {
            if (e.getValue() > 0) {
                stored.put(e.getKey().name(), e.getValue());
            }
        }
        map.put("items", stored);
        Map<String, Boolean> blocked = new LinkedHashMap<>();
        for (Material m : blockedDrops) {
            blocked.put(m.name(), true);
        }
        map.put("blockedDrops", blocked);
        return map;
    }

    private static long num(Object v) {
        if (v instanceof Number n) {
            return n.longValue();
        }
        if (v instanceof String s) {
            try {
                return Long.parseLong(s.trim());
            } catch (NumberFormatException ex) {
                return 0L;
            }
        }
        return 0L;
    }

    public static SpawnerData fromMap(Map<?, ?> map) {
        Object w = map.get("world");
        Object t = map.get("type");
        if (w == null || t == null) {
            return null;
        }
        String world = w.toString();
        if (world.isBlank()) {
            return null;
        }
        EntityType type;
        try {
            type = EntityType.valueOf(t.toString().trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return null;
        }
        SpawnerData data = new SpawnerData(world, (int) num(map.get("x")), (int) num(map.get("y")), (int) num(map.get("z")), type);
        int stack = (int) num(map.get("stack"));
        data.stack = stack < 1 ? 1 : stack;
        data.enabled = map.get("enabled") == null || Boolean.parseBoolean(String.valueOf(map.get("enabled")));
        data.looting = (int) num(map.get("looting"));
        data.fire = (int) num(map.get("fire"));
        data.xp = num(map.get("xp"));
        data.lastProduce = System.currentTimeMillis();
        if (map.get("items") instanceof Map<?, ?> stored) {
            for (Map.Entry<?, ?> e : stored.entrySet()) {
                Material m = Material.matchMaterial(String.valueOf(e.getKey()));
                long amount = num(e.getValue());
                if (m != null && m.isItem() && amount > 0) {
                    data.items.put(m, amount);
                }
            }
        }
        if (map.get("blockedDrops") instanceof Map<?, ?> blocked) {
            for (Object key : blocked.keySet()) {
                Material m = Material.matchMaterial(String.valueOf(key));
                if (m != null && m.isItem()) {
                    data.blockedDrops.add(m);
                }
            }
        }
        return data;
    }
}
