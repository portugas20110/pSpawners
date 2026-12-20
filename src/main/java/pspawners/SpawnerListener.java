package pspawners;

import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.ExperienceOrb;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.SpawnerSpawnEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.world.WorldUnloadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

import java.util.List;
import java.util.Map;

public final class SpawnerListener implements Listener {

    private final PSpawners plugin;
    private final SpawnerManager manager;

    public SpawnerListener(PSpawners plugin) {
        this.plugin = plugin;
        this.manager = plugin.manager();
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        Block block = event.getBlockPlaced();
        if (block.getType() != Material.SPAWNER) {
            return;
        }
        ItemStack hand = event.getItemInHand();
        EntityType type = manager.itemType(hand);
        if (type == null) {
            if (!plugin.getConfig().getBoolean("convert-vanilla-on-place", false)) {
                return;
            }
            type = manager.vanillaType(hand);
        }
        if (type == null || !manager.hasMob(type)) {
            return;
        }
        manager.register(block, type);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        Block block = event.getBlock();
        if (block.getType() != Material.SPAWNER) {
            return;
        }
        SpawnerData data = manager.get(block);
        if (data == null) {
            return;
        }
        Player player = event.getPlayer();
        if (!player.hasPermission("pspawners.break")) {
            event.setCancelled(true);
            player.sendMessage(plugin.msg("no-permission"));
            return;
        }
        boolean sneak = player.isSneaking();
        boolean bypass = (player.isOp() || player.hasPermission("pspawners.admin"))
                && plugin.getConfig().getBoolean("break.admin-bypass", true);
        if (plugin.getConfig().getBoolean("break.op-creative-bypass", true) && player.getGameMode() == GameMode.CREATIVE) {
            bypass = true;
        }
        if (!bypass && plugin.getConfig().getBoolean("break.silk-touch-required", true)
                && !Util.hasEnchant(player.getInventory().getItemInMainHand(), "silk_touch")) {
            event.setCancelled(true);
            player.sendMessage(plugin.msg("need-silk-touch"));
            return;
        }

        boolean vanilla = "VANILLA".equalsIgnoreCase(plugin.getConfig().getString("break.drop-type", "PLUGIN"));
        ItemStack drop = vanilla ? manager.vanillaItem(data.type, 1) : manager.pluginItem(data.type, 1);
        Location loc = block.getLocation().add(0.5, 0.5, 0.5);

        if (!sneak && !bypass && data.stack > 1 && plugin.getConfig().getBoolean("break.stack-one-by-one", true)) {
            event.setCancelled(true);
            data.stack--;
            block.getWorld().dropItemNaturally(loc, drop);
            player.sendMessage(plugin.msg("stack-removed", "%stack%", String.valueOf(data.stack)));
            return;
        }

        event.setDropItems(false);
        event.setExpToDrop(0);
        int stackAmount = data.stack;
        manager.remove(block);

        int left = stackAmount;
        while (left > 0) {
            int size = Math.min(left, 64);
            ItemStack copy = drop.clone();
            copy.setAmount(size);
            block.getWorld().dropItemNaturally(loc, copy);
            left -= size;
        }

        boolean dropAll = sneak;
        boolean toPlayer = !dropAll && plugin.getConfig().getBoolean("break.give-stored-items-to-player", true);
        for (Map.Entry<Material, Long> e : data.items.entrySet()) {
            Material mat = e.getKey();
            long remaining = e.getValue();
            if (toPlayer) {
                remaining -= Util.addToInventory(player, mat, remaining);
            }
            int max = mat.getMaxStackSize();
            while (remaining > 0) {
                int size = (int) Math.min(remaining, max);
                block.getWorld().dropItemNaturally(loc, new ItemStack(mat, size));
                remaining -= size;
            }
        }
        data.items.clear();

        long storedXp = data.xp;
        data.xp = 0;
        if (storedXp > 0) {
            if (dropAll && plugin.getConfig().getBoolean("break.sneak-drops-xp", true)) {
                long xpLeft = storedXp;
                while (xpLeft > 0) {
                    int amount = (int) Math.min(xpLeft, Integer.MAX_VALUE);
                    ExperienceOrb orb = block.getWorld().spawn(loc, ExperienceOrb.class);
                    orb.setExperience(amount);
                    xpLeft -= amount;
                }
            } else {
                long xpLeft = storedXp;
                while (xpLeft > 0) {
                    int amount = (int) Math.min(xpLeft, Integer.MAX_VALUE);
                    long rest = Util.mend(player, amount);
                    if (rest > 0) {
                        player.giveExp((int) rest, false);
                    }
                    xpLeft -= amount;
                }
            }
        }
        if (data.looting > 0) {
            block.getWorld().dropItemNaturally(loc, Util.book("looting", data.looting));
        }
        if (data.fire > 0) {
            block.getWorld().dropItemNaturally(loc, Util.book("fire_aspect", data.fire));
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        Block block = event.getClickedBlock();
        if (block == null || block.getType() != Material.SPAWNER) {
            return;
        }
        SpawnerData data = manager.get(block);
        if (data == null) {
            return;
        }
        Player player = event.getPlayer();
        ItemStack hand = player.getInventory().getItemInMainHand();
        EntityType held = manager.itemType(hand);
        boolean sameType = held != null && held == data.type;
        if (!sameType && player.isSneaking() && hand.getType().isBlock()) {
            return;
        }
        event.setCancelled(true);
        if (!player.hasPermission("pspawners.use")) {
            player.sendMessage(plugin.msg("no-permission"));
            return;
        }
        if (sameType) {
            int max = plugin.getConfig().getInt("max-stack", 100);
            int space = max - data.stack;
            if (space <= 0) {
                player.sendMessage(plugin.msg("stack-max", "%max%", String.valueOf(max)));
                return;
            }
            int amount = player.isSneaking() ? Math.min(hand.getAmount(), space) : 1;
            data.stack += amount;
            if (player.getGameMode() != GameMode.CREATIVE) {
                int next = hand.getAmount() - amount;
                if (next <= 0) {
                    player.getInventory().setItemInMainHand(null);
                } else {
                    hand.setAmount(next);
                    player.getInventory().setItemInMainHand(hand);
                }
            }
            player.sendMessage(plugin.msg("stack-added", "%stack%", String.valueOf(data.stack), "%amount%", String.valueOf(amount)));
            return;
        }
        Gui.openMenu(plugin, player, data);
    }

    @EventHandler(ignoreCancelled = true)
    public void onSpawn(SpawnerSpawnEvent event) {
        if (manager.get(event.getSpawner().getBlock()) != null) {
            event.setCancelled(true);
        }
    }

    private void protect(List<Block> blocks) {
        if (plugin.getConfig().getBoolean("explosion-protect", true)) {
            blocks.removeIf(b -> b.getType() == Material.SPAWNER && manager.get(b) != null);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        protect(event.blockList());
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        protect(event.blockList());
    }

    @EventHandler
    public void onWorldUnload(WorldUnloadEvent event) {
        manager.unprepareWorld(event.getWorld().getName());
    }
}
