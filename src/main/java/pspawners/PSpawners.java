package pspawners;

import net.kyori.adventure.text.Component;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class PSpawners extends JavaPlugin implements CommandExecutor, TabCompleter {

    private SpawnerManager manager;
    private SellHook sellHook;
    private BukkitTask produceTask;
    private BukkitTask saveTask;
    private YamlConfiguration gui;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        for (String name : new String[]{"mobs.yml", "prices.yml", "gui.yml"}) {
            if (!new File(getDataFolder(), name).exists()) {
                saveResource(name, false);
            }
        }
        gui = YamlConfiguration.loadConfiguration(new File(getDataFolder(), "gui.yml"));
        sellHook = new SellHook(this);
        manager = new SpawnerManager(this);
        manager.reloadAll();
        manager.loadData();
        manager.startEgoTask();
        Bukkit.getPluginManager().registerEvents(new SpawnerListener(this), this);
        Bukkit.getPluginManager().registerEvents(new GuiListener(this), this);
        PluginCommand command = getCommand("pspawners");
        if (command != null) {
            command.setExecutor(this);
            command.setTabCompleter(this);
        }
        startTasks();
    }

    @Override
    public void onDisable() {
        stopTasks();
        if (manager != null) {
            manager.stopEgoTask();
            manager.saveData();
        }
        sellHook = null;
        manager = null;
    }

    private void startTasks() {
        stopTasks();
        long ticks = Math.max(1L, getConfig().getLong("check-interval-ticks", 20));
        produceTask = Bukkit.getScheduler().runTaskTimer(this, manager::tick, ticks, ticks);
        long save = Math.max(1L, getConfig().getLong("autosave-minutes", 5)) * 1200L;
        saveTask = Bukkit.getScheduler().runTaskTimer(this, manager::saveDataAsync, save, save);
    }

    private void stopTasks() {
        if (produceTask != null) {
            produceTask.cancel();
            produceTask = null;
        }
        if (saveTask != null) {
            saveTask.cancel();
            saveTask = null;
        }
    }

    public void reloadAll() {
        manager.saveData();
        reloadConfig();
        gui = YamlConfiguration.loadConfiguration(new File(getDataFolder(), "gui.yml"));
        sellHook.reload();
        manager.reloadAll();
        manager.startEgoTask();
        startTasks();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("pspawners.admin")) {
            sender.sendMessage(msg("no-permission"));
            return true;
        }
        if (args.length == 0) {
            sender.sendMessage(msg("usage"));
            return true;
        }
        if (args[0].equalsIgnoreCase("reload")) {
            reloadAll();
            sender.sendMessage(msg("reloaded"));
            return true;
        }
        if (args[0].equalsIgnoreCase("give")) {
            give(sender, args);
            return true;
        }
        sender.sendMessage(msg("usage"));
        return true;
    }

    private void give(CommandSender sender, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(msg("usage-give"));
            return;
        }
        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            sender.sendMessage(msg("player-not-found"));
            return;
        }
        int amount = 1;
        if (args.length > 3) {
            try {
                amount = Integer.parseInt(args[3]);
            } catch (NumberFormatException ex) {
                amount = 1;
            }
        }
        String arg = args[2].toLowerCase(Locale.ROOT);
        if (arg.startsWith("mob:")) {
            arg = arg.substring(4);
        }
        EntityType type = manager.parseType(arg);
        if (type == null || !manager.hasMob(type)) {
            sender.sendMessage(msg("invalid-mob"));
            return;
        }
        ItemStack item = manager.pluginItem(type, amount);
        Util.give(target, item);
        sender.sendMessage(msg("given",
                "%amount%", String.valueOf(item.getAmount()),
                "%mob%", Util.pretty(type.name()),
                "%player%", target.getName()));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (!sender.hasPermission("pspawners.admin")) {
            return out;
        }
        String last = args.length == 0 ? "" : args[args.length - 1].toLowerCase(Locale.ROOT);
        Set<String> opts = new LinkedHashSet<>();
        if (args.length <= 1) {
            opts.add("give");
            opts.add("reload");
        } else if (args.length == 2 && args[0].equalsIgnoreCase("give")) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                opts.add(p.getName());
            }
        } else if (args.length == 3 && args[0].equalsIgnoreCase("give")) {
            opts.addAll(manager.mobNames());
        } else if (args.length == 4 && args[0].equalsIgnoreCase("give")) {
            opts.add("1");
            opts.add("16");
            opts.add("64");
        }
        for (String o : opts) {
            if (o.toLowerCase(Locale.ROOT).startsWith(last)) {
                out.add(o);
            }
        }
        return out;
    }

    public YamlConfiguration gui() {
        return gui;
    }

    public SpawnerManager manager() {
        return manager;
    }

    public SellHook sellHook() {
        return sellHook;
    }

    public Economy economy() {
        if (Bukkit.getPluginManager().getPlugin("Vault") == null) {
            return null;
        }
        RegisteredServiceProvider<Economy> provider = getServer().getServicesManager().getRegistration(Economy.class);
        return provider == null ? null : provider.getProvider();
    }

    public String raw(String path, String... pairs) {
        String text = getConfig().getString("messages." + path);
        return Util.replace(text == null ? path : text, pairs);
    }

    public Component msg(String path, String... pairs) {
        String prefix = getConfig().getString("messages.prefix", "");
        return Util.color(prefix + raw(path, pairs));
    }
}
