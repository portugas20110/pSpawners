package pspawners;

import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class GuiListener implements Listener {

    private final PSpawners plugin;
    private final SpawnerManager manager;
    private final Map<UUID, Long> sellCooldowns = new HashMap<>();
    private final Set<UUID> pendingBooks = new HashSet<>();

    public GuiListener(PSpawners plugin) {
        this.plugin = plugin;
        this.manager = plugin.manager();
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        sellCooldowns.remove(id);
        pendingBooks.remove(id);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof Gui.Holder)) {
            return;
        }
        for (int slot : event.getRawSlots()) {
            if (slot < top.getSize()) {
                event.setCancelled(true);
                return;
            }
        }
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof Gui.Holder holder)) {
            return;
        }
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }
        boolean topClick = event.getClickedInventory() == top;
        if (topClick || event.isShiftClick() || event.getAction() == InventoryAction.COLLECT_TO_CURSOR) {
            event.setCancelled(true);
        }
        if (!topClick) {
            return;
        }
        SpawnerData data = manager.get(holder.key);
        if (data == null) {
            player.closeInventory();
            return;
        }
        if (!player.hasPermission("pspawners.use")) {
            player.sendMessage(plugin.msg("no-permission"));
            return;
        }
        if (holder.blockManager) {
            blockManagerClick(event, player, data);
        } else if (holder.storage) {
            storageClick(event, player, holder, data, top);
        } else {
            menuClick(event, player, holder, data, top);
        }
    }

    private void blockManagerClick(InventoryClickEvent event, Player player, SpawnerData data) {
        int slot = event.getRawSlot();
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || clicked.getType().isAir()) {
            return;
        }
        if (slot == Gui.slot(plugin, "filter.back", 40)) {
            Gui.openStorage(plugin, player, data, 0);
            return;
        }
        int col = slot % 9;
        if (col == 4) {
            return;
        }
        Material mat = clicked.getType();
        if (col < 4) {
            data.blockedDrops.add(mat);
            player.sendMessage(plugin.msg("filter-blocked", "%material%", Util.pretty(mat.name())));
            Gui.openBlockManagerGUI(plugin, player, data);
        } else if (col > 4) {
            data.blockedDrops.remove(mat);
            player.sendMessage(plugin.msg("filter-unblocked", "%material%", Util.pretty(mat.name())));
            Gui.openBlockManagerGUI(plugin, player, data);
        }
    }

    private void menuClick(InventoryClickEvent event, Player player, Gui.Holder holder, SpawnerData data, Inventory top) {
        int slot = event.getRawSlot();
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || clicked.getType().isAir()) {
            return;
        }
        if (slot == Gui.slot(plugin, "menu.fire", 16)) {
            scheduleBook(player, holder, top, false);
        } else if (slot == Gui.slot(plugin, "menu.looting", 10)) {
            scheduleBook(player, holder, top, true);
        } else if (slot == Gui.slot(plugin, "menu.toggle", 22)) {
            data.enabled = !data.enabled;
            data.lastProduce = System.currentTimeMillis();
            player.sendMessage(plugin.msg(data.enabled ? "spawner-enabled" : "spawner-disabled"));
            Gui.fillMenu(plugin, player, top, data);
        } else if (slot == Gui.slot(plugin, "menu.sell", 14)) {
            sell(player, data);
            Gui.fillMenu(plugin, player, top, data);
        } else if (slot == Gui.slot(plugin, "menu.xp", 13)) {
            collectXp(player, data);
            Gui.fillMenu(plugin, player, top, data);
        } else if (slot == Gui.slot(plugin, "menu.storage", 12)) {
            Gui.openStorage(plugin, player, data, 0);
        }
    }

    // espera 1 tick pra pegar o cursor atualizado do jogador
    private void scheduleBook(Player player, Gui.Holder holder, Inventory top, boolean looting) {
        UUID id = player.getUniqueId();
        if (!pendingBooks.add(id)) {
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () -> {
            pendingBooks.remove(id);
            handleBook(player, holder, top, looting);
        });
    }

    private void storageClick(InventoryClickEvent event, Player player, Gui.Holder holder, SpawnerData data, Inventory top) {
        int slot = event.getRawSlot();
        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || clicked.getType().isAir()) {
            return;
        }
        int pages = Math.max(1, (Gui.entries(data).size() + Gui.PAGE_SIZE - 1) / Gui.PAGE_SIZE);
        if (slot == Gui.slot(plugin, "storage.next", 53) && holder.page + 1 < pages) {
            holder.page++;
            Gui.fillStorage(plugin, player, top, data, holder);
            return;
        }
        if (slot == Gui.slot(plugin, "storage.sell", 50)) {
            sell(player, data);
            Gui.fillStorage(plugin, player, top, data, holder);
            return;
        }
        if (slot == Gui.slot(plugin, "storage.close", 49)) {
            player.closeInventory();
            return;
        }
        if (slot == Gui.slot(plugin, "storage.back", 45)) {
            Gui.openMenu(plugin, player, data);
            return;
        }
        if (slot == Gui.slot(plugin, "storage.prev", 46) && holder.page > 0) {
            holder.page--;
            Gui.fillStorage(plugin, player, top, data, holder);
            return;
        }
        if (slot == Gui.slot(plugin, "storage.funnel", 48)) {
            Gui.openBlockManagerGUI(plugin, player, data);
            return;
        }
        if (slot < Gui.PAGE_SIZE) {
            takeItem(event, player, holder, data, slot);
            Gui.fillStorage(plugin, player, top, data, holder);
        }
    }

    private void takeItem(InventoryClickEvent event, Player player, Gui.Holder holder, SpawnerData data, int slot) {
        List<Map.Entry<Material, Long>> list = Gui.entries(data);
        int idx = holder.page * Gui.PAGE_SIZE + slot;
        if (idx >= list.size()) {
            return;
        }
        Material mat = list.get(idx).getKey();
        long total = list.get(idx).getValue();
        long want = event.isShiftClick() ? total : Math.min(total, mat.getMaxStackSize());
        long given = Util.addToInventory(player, mat, want);
        if (given <= 0) {
            player.sendMessage(plugin.msg("inventory-full"));
            return;
        }
        long left = total - given;
        if (left <= 0) {
            data.items.remove(mat);
        } else {
            data.items.put(mat, left);
        }
        if (given < want) {
            player.sendMessage(plugin.msg("inventory-full"));
        }
    }

    private void collectXp(Player player, SpawnerData data) {
        if (data.xp <= 0) {
            player.sendMessage(plugin.msg("no-xp"));
            return;
        }
        int amount = (int) Math.min(data.xp, Integer.MAX_VALUE);
        data.xp -= amount;
        long rest = Util.mend(player, amount);
        if (rest > 0) {
            player.giveExp((int) rest, false);
        }
        player.sendMessage(plugin.msg("xp-collected", "%xp%", String.valueOf(amount)));
        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.0f);
    }

    private void sell(Player player, SpawnerData data) {
        if (!player.hasPermission("pspawners.sell")) {
            player.sendMessage(plugin.msg("no-permission"));
            return;
        }
        long now = System.currentTimeMillis();
        long cd = plugin.getConfig().getLong("sell.cooldown-seconds", 0) * 1000L;
        if (cd > 0) {
            Long last = sellCooldowns.get(player.getUniqueId());
            if (last != null && now - last < cd) {
                long left = (cd - (now - last) + 999) / 1000;
                player.sendMessage(plugin.msg("sell-cooldown", "%seconds%", String.valueOf(left)));
                return;
            }
        }
        long ttl = Math.max(60000L, cd * 2L);
        sellCooldowns.entrySet().removeIf(e -> now - e.getValue() > ttl);

        Economy eco = plugin.economy();
        if (eco == null) {
            player.sendMessage(plugin.msg("no-economy"));
            return;
        }
        SpawnerManager.Sale sale = manager.prepareSale(player, data);
        if (sale.items.isEmpty() || sale.total <= 0) {
            player.sendMessage(plugin.msg("nothing-to-sell"));
            return;
        }
        long items = 0;
        for (long amount : sale.items.values()) {
            items += amount;
        }
        try {
            EconomyResponse res = eco.depositPlayer(player, sale.total);
            if (res == null || !res.transactionSuccess()) {
                String err = res == null || res.errorMessage == null ? plugin.raw("unknown-error") : res.errorMessage;
                player.sendMessage(plugin.msg("economy-error", "%error%", err));
                return;
            }
            manager.applySale(data, sale);
            if (cd > 0) {
                sellCooldowns.put(player.getUniqueId(), now);
            }
            player.sendMessage(plugin.msg("sold", "%amount%", Util.money(sale.total), "%items%", String.valueOf(items)));
            player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.0f, 1.0f);
        } catch (RuntimeException ex) {
            plugin.getLogger().warning("Falha ao vender itens do spawner para " + player.getName() + ": " + ex.getMessage());
            String err = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
            player.sendMessage(plugin.msg("economy-error", "%error%", err));
        }
    }

    private void handleBook(Player player, Gui.Holder holder, Inventory top, boolean looting) {
        if (!player.isOnline() || player.getOpenInventory().getTopInventory() != top) {
            return;
        }
        SpawnerData data = manager.get(holder.key);
        if (data == null) {
            return;
        }
        String key = looting ? "looting" : "fire_aspect";
        int max = plugin.getConfig().getInt(looting ? "looting.max-level" : "fire-aspect.max-level", looting ? 3 : 2);
        int current = looting ? data.looting : data.fire;
        ItemStack cursor = player.getItemOnCursor();
        if (!cursor.getType().isAir()) {
            int level = Util.bookLevel(cursor, key);
            if (level < 1 || level > max) {
                player.sendMessage(plugin.msg("invalid-book", "%enchant%", looting ? "Looting" : "Fire Aspect", "%max%", String.valueOf(max)));
                return;
            }
            ItemStack rest = cursor.clone();
            rest.setAmount(cursor.getAmount() - 1);
            player.setItemOnCursor(rest.getAmount() > 0 ? rest : null);
            if (looting) {
                data.looting = level;
            } else {
                data.fire = level;
            }
            if (current > 0) {
                Util.give(player, Util.book(key, current));
            }
        } else if (current > 0) {
            player.setItemOnCursor(Util.book(key, current));
            if (looting) {
                data.looting = 0;
            } else {
                data.fire = 0;
            }
        }
        Gui.fillMenu(plugin, player, top, data);
    }
}
