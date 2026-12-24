package pspawners;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class Util {

    private static final MiniMessage MINI = MiniMessage.miniMessage();
    private static final Pattern HEX = Pattern.compile("&#([0-9a-fA-F]{6})");
    private static final Pattern LEGACY = Pattern.compile("&([0-9a-fA-Fk-oK-OrR])");
    private static final Pattern HASH = Pattern.compile("^[0-9a-fA-F]{64}$");
    private static final Pattern URL = Pattern.compile("^https?://\\S+$", Pattern.CASE_INSENSITIVE);
    private static final Pattern GLYPHS = Pattern.compile(
            "\\\\u\\{([0-9a-fA-F]{1,6})}"
                    + "|\\\\u([0-9a-fA-F]{4})"
                    + "|\\\\U([0-9a-fA-F]{8})"
                    + "|&#[xX]([0-9a-fA-F]{1,6});"
                    + "|&#([0-9]{1,7});");

    private Util() {
    }

    private static String legacyTag(char code) {
        return switch (Character.toLowerCase(code)) {
            case '0' -> "<black>";
            case '1' -> "<dark_blue>";
            case '2' -> "<dark_green>";
            case '3' -> "<dark_aqua>";
            case '4' -> "<dark_red>";
            case '5' -> "<dark_purple>";
            case '6' -> "<gold>";
            case '7' -> "<gray>";
            case '8' -> "<dark_gray>";
            case '9' -> "<blue>";
            case 'a' -> "<green>";
            case 'b' -> "<aqua>";
            case 'c' -> "<red>";
            case 'd' -> "<light_purple>";
            case 'e' -> "<yellow>";
            case 'f' -> "<white>";
            case 'k' -> "<obfuscated>";
            case 'l' -> "<bold>";
            case 'm' -> "<strikethrough>";
            case 'n' -> "<underlined>";
            case 'o' -> "<italic>";
            default -> "<reset>";
        };
    }

    private static String glyphs(String text) {
        if (text.indexOf('\\') < 0 && !text.contains("&#")) {
            return text;
        }
        Matcher matcher = GLYPHS.matcher(text);
        StringBuilder sb = new StringBuilder();
        while (matcher.find()) {
            String group = matcher.group(1) != null ? matcher.group(1)
                    : matcher.group(2) != null ? matcher.group(2)
                    : matcher.group(3) != null ? matcher.group(3)
                    : matcher.group(4) != null ? matcher.group(4)
                    : matcher.group(5);
            String out = matcher.group();
            long code = Long.parseLong(group, matcher.group(5) != null ? 10 : 16);
            if (code <= Character.MAX_CODE_POINT && (code < Character.MIN_SURROGATE || code > Character.MAX_SURROGATE)) {
                out = new String(Character.toChars((int) code));
            }
            matcher.appendReplacement(sb, Matcher.quoteReplacement(out));
        }
        matcher.appendTail(sb);
        return sb.toString();
    }

    public static Component color(String text) {
        if (text == null || text.isEmpty()) {
            return Component.empty().decoration(TextDecoration.ITALIC, false);
        }
        text = glyphs(text);
        try {
            String converted = HEX.matcher(text).replaceAll("<#$1>");
            Matcher matcher = LEGACY.matcher(converted);
            StringBuilder sb = new StringBuilder();
            while (matcher.find()) {
                matcher.appendReplacement(sb, Matcher.quoteReplacement(legacyTag(matcher.group(1).charAt(0))));
            }
            matcher.appendTail(sb);
            return MINI.deserialize(sb.toString()).decoration(TextDecoration.ITALIC, false);
        } catch (RuntimeException ex) {
            return Component.text(text).decoration(TextDecoration.ITALIC, false);
        }
    }

    public static String replace(String text, String... pairs) {
        if (text == null) {
            return "";
        }
        String res = text;
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            res = res.replace(pairs[i], pairs[i + 1]);
        }
        return res;
    }

    public static Enchantment enchant(String key) {
        return RegistryAccess.registryAccess().getRegistry(RegistryKey.ENCHANTMENT).get(NamespacedKey.minecraft(key.toLowerCase(Locale.ROOT)));
    }

    public static boolean hasEnchant(ItemStack item, String key) {
        Enchantment ench = enchant(key);
        return ench != null && item.containsEnchantment(ench);
    }

    public static int bookLevel(ItemStack item, String key) {
        if (item.getType() != Material.ENCHANTED_BOOK) {
            return 0;
        }
        ItemMeta meta = item.getItemMeta();
        Enchantment ench = enchant(key);
        if (!(meta instanceof EnchantmentStorageMeta storage) || ench == null) {
            return 0;
        }
        return storage.getStoredEnchantLevel(ench);
    }

    public static ItemStack book(String key, int level) {
        ItemStack item = new ItemStack(Material.ENCHANTED_BOOK);
        Enchantment ench = enchant(key);
        if (ench == null || level <= 0) {
            return item;
        }
        EnchantmentStorageMeta meta = (EnchantmentStorageMeta) item.getItemMeta();
        meta.addStoredEnchant(ench, level, true);
        item.setItemMeta(meta);
        return item;
    }

    private static String encodeJson(String json) {
        return Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8));
    }

    private static String skinJson(String url) {
        String safe = url.replace("\\", "\\\\").replace("\"", "\\\"");
        return "{\"textures\":{\"SKIN\":{\"url\":\"" + safe + "\"}}}";
    }

    private static String padBase64(String value) {
        int rem = value.length() % 4;
        return rem == 0 ? value : value + "=".repeat(4 - rem);
    }

    private static boolean isTextureJson(String value) {
        String json = value.trim();
        return json.length() >= 2 && json.startsWith("{") && json.endsWith("}") && json.contains("\"textures\"");
    }

    private static String normalizeBase64(String value) {
        if (value.length() < 20) {
            return "";
        }
        String normalized = value.replace('-', '+').replace('_', '/');
        try {
            byte[] decoded = Base64.getDecoder().decode(padBase64(normalized));
            String json = new String(decoded, StandardCharsets.UTF_8);
            if (!isTextureJson(json)) {
                return "";
            }
            return Base64.getEncoder().encodeToString(decoded);
        } catch (IllegalArgumentException ex) {
            return "";
        }
    }

    // base64, url, hash e json acabam virando o mesmo valor de textura
    private static String textureValue(String texture) {
        String value = texture == null ? "" : texture.trim();
        if (value.length() >= 2) {
            char first = value.charAt(0);
            char last = value.charAt(value.length() - 1);
            if ((first == '"' && last == '"') || (first == '\'' && last == '\'')) {
                value = value.substring(1, value.length() - 1).trim();
            }
        }
        boolean stripped;
        do {
            stripped = false;
            String lower = value.toLowerCase(Locale.ROOT);
            if (lower.startsWith("base64:")) {
                value = value.substring(7).trim();
                stripped = true;
            } else if (lower.startsWith("url:")) {
                value = value.substring(4).trim();
                stripped = true;
            } else if (lower.startsWith("hash:")) {
                value = value.substring(5).trim();
                stripped = true;
            } else if (lower.startsWith("texture:")) {
                value = value.substring(8).trim();
                stripped = true;
            } else if (lower.startsWith("skin:")) {
                value = value.substring(5).trim();
                stripped = true;
            }
        } while (stripped && !value.isEmpty());
        if (value.isEmpty()) {
            return "";
        }
        if (value.startsWith("{")) {
            return isTextureJson(value) ? encodeJson(value.trim()) : "";
        }
        if (URL.matcher(value).matches()) {
            return encodeJson(skinJson(value));
        }
        if (HASH.matcher(value).matches()) {
            return encodeJson(skinJson("http://textures.minecraft.net/texture/" + value));
        }
        if (value.startsWith("textures.minecraft.net/")) {
            return encodeJson(skinJson("https://" + value));
        }
        return normalizeBase64(value.replaceAll("\\s+", ""));
    }

    public static ItemStack head(String texture) {
        ItemStack item = new ItemStack(Material.PLAYER_HEAD);
        String value = textureValue(texture);
        if (value.isEmpty()) {
            return item;
        }
        SkullMeta skull = (SkullMeta) item.getItemMeta();
        PlayerProfile profile = Bukkit.createProfile(UUID.nameUUIDFromBytes(value.getBytes(StandardCharsets.UTF_8)), null);
        profile.setProperty(new ProfileProperty("textures", value));
        skull.setPlayerProfile(profile);
        item.setItemMeta(skull);
        return item;
    }

    public static ItemStack style(ItemStack item, String name, List<String> lore, String... pairs) {
        ItemMeta meta = item.getItemMeta();
        if (name != null) {
            meta.displayName(color(replace(name, pairs)));
        }
        if (lore != null) {
            List<Component> lines = new ArrayList<>();
            for (String line : lore) {
                lines.add(color(replace(line, pairs)));
            }
            meta.lore(lines);
        }
        item.setItemMeta(meta);
        return item;
    }

    public static String pretty(String name) {
        StringBuilder sb = new StringBuilder();
        for (String part : name.toLowerCase(Locale.ROOT).split("_")) {
            if (part.isEmpty()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append(' ');
            }
            sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return sb.toString();
    }

    public static String money(double value) {
        return String.format(Locale.US, "%,.2f", value);
    }

    public static void give(Player player, ItemStack item) {
        if (item.getType().isAir()) {
            return;
        }
        for (ItemStack rest : player.getInventory().addItem(item).values()) {
            player.getWorld().dropItemNaturally(player.getLocation(), rest);
        }
    }

    public static long addToInventory(Player player, Material material, long amount) {
        int max = material.getMaxStackSize();
        long left = amount;
        while (left > 0) {
            int size = (int) Math.min(left, max);
            Map<Integer, ItemStack> rest = player.getInventory().addItem(new ItemStack(material, size));
            if (!rest.isEmpty()) {
                int missing = 0;
                for (ItemStack item : rest.values()) {
                    missing += item.getAmount();
                }
                left -= size - missing;
                break;
            }
            left -= size;
        }
        return amount - left;
    }

    private static long repair(ItemStack item, long xp, Enchantment mending) {
        if (item == null || item.getType().isAir() || xp <= 0 || !item.containsEnchantment(mending)) {
            return 0;
        }
        ItemMeta meta = item.getItemMeta();
        if (!(meta instanceof Damageable dmg) || dmg.getDamage() <= 0) {
            return 0;
        }
        int repaired = (int) Math.min(dmg.getDamage(), xp * 2L);
        dmg.setDamage(dmg.getDamage() - repaired);
        item.setItemMeta(meta);
        return (repaired + 1L) / 2L;
    }

    public static long mend(Player player, long xp) {
        if (xp <= 0) {
            return 0;
        }
        Enchantment mending = enchant("mending");
        if (mending == null) {
            return xp;
        }
        PlayerInventory inv = player.getInventory();
        long left = xp;
        ItemStack off = inv.getItemInOffHand();
        left -= repair(off, left, mending);
        inv.setItemInOffHand(off);
        ItemStack[] armor = inv.getArmorContents();
        for (ItemStack piece : armor) {
            if (left <= 0) {
                break;
            }
            left -= repair(piece, left, mending);
        }
        inv.setArmorContents(armor);
        return left;
    }
}
