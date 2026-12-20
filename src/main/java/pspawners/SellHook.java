package pspawners;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;

public final class SellHook {

    private final PSpawners plugin;
    private Plugin plug;
    private Method svcGet;
    private Method tblGet;
    private Method rateM;
    private Method hasM;
    private Method priceM;
    private Method catM;
    private Class<?> svcCls;
    private Class<?> tblCls;

    public SellHook(PSpawners plugin) {
        this.plugin = plugin;
        reload();
    }

    private void reset() {
        plug = null;
        svcGet = null;
        tblGet = null;
        rateM = null;
        hasM = null;
        priceM = null;
        catM = null;
        svcCls = null;
        tblCls = null;
    }

    // SKSell nao e dependencia de build, entao os metodos sao resolvidos por reflexao
    public void reload() {
        reset();
        if (!plugin.getConfig().getBoolean("sell.use-sksell", true)) {
            return;
        }
        Plugin candidate = Bukkit.getPluginManager().getPlugin("SKSell");
        if (candidate == null || !candidate.isEnabled()) {
            return;
        }
        try {
            Method serviceMethod = candidate.getClass().getMethod("service");
            Method pricesMethod = candidate.getClass().getMethod("prices");
            Object service = serviceMethod.invoke(candidate);
            Object table = pricesMethod.invoke(candidate);
            if (service == null || table == null) {
                return;
            }
            Class<?> sc = service.getClass();
            Class<?> tc = table.getClass();
            Method rateMethod = sc.getMethod("rateFor", Player.class, Material.class);
            Method hasMethod = tc.getMethod("hasPrice", Material.class);
            Method priceMethod = tc.getMethod("price", Material.class);
            Method categoryMethod = tc.getMethod("categoryOf", Material.class);
            plug = candidate;
            svcGet = serviceMethod;
            tblGet = pricesMethod;
            rateM = rateMethod;
            hasM = hasMethod;
            priceM = priceMethod;
            catM = categoryMethod;
            svcCls = sc;
            tblCls = tc;
        } catch (ReflectiveOperationException | LinkageError ex) {
            plugin.getLogger().warning("SKSell encontrado, mas a API nao pode ser lida: " + ex.getMessage());
            reset();
        }
    }

    public boolean available() {
        return plug != null && plug.isEnabled();
    }

    private Object currentPrices() {
        if (!available()) {
            return null;
        }
        try {
            Object table = tblGet.invoke(plug);
            if (table == null) {
                return null;
            }
            if (!tblCls.isInstance(table)) {
                Class<?> next = table.getClass();
                hasM = next.getMethod("hasPrice", Material.class);
                priceM = next.getMethod("price", Material.class);
                catM = next.getMethod("categoryOf", Material.class);
                tblCls = next;
            }
            return table;
        } catch (ReflectiveOperationException | LinkageError ex) {
            return null;
        }
    }

    private Object currentService() {
        if (!available()) {
            return null;
        }
        try {
            Object service = svcGet.invoke(plug);
            if (service == null) {
                return null;
            }
            if (!svcCls.isInstance(service)) {
                Class<?> next = service.getClass();
                rateM = next.getMethod("rateFor", Player.class, Material.class);
                svcCls = next;
            }
            return service;
        } catch (ReflectiveOperationException | LinkageError ex) {
            return null;
        }
    }

    private static Double num(Object value) {
        return value instanceof Number n ? n.doubleValue() : null;
    }

    private static Double positive(Object value) {
        Double d = num(value);
        return d != null && d > 0 ? d : null;
    }

    private Double base(Object table, Material material) {
        try {
            if (!Boolean.TRUE.equals(hasM.invoke(table, material))) {
                return null;
            }
            if (catM.invoke(table, material) == null) {
                return null;
            }
            return positive(priceM.invoke(table, material));
        } catch (ReflectiveOperationException | LinkageError ex) {
            return null;
        }
    }


    public Double value(Player player, Material material) {
        if (!available()) {
            return null;
        }
        Object table = currentPrices();
        Double unit = base(table, material);
        if (unit == null) {
            return null;
        }
        Object service = currentService();
        if (service == null) {
            return null;
        }
        try {
            Double rate = num(rateM.invoke(service, player, material));
            if (rate == null || !Double.isFinite(rate)) {
                return null;
            }
            return unit * Math.max(0, rate);
        } catch (ReflectiveOperationException | LinkageError ex) {
            return null;
        }
    }
}
