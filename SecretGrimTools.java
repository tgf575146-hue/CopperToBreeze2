package com.example.secretgrim;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockDispenseLootEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.permissions.PermissionAttachment;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class SecretGrimTools extends JavaPlugin implements Listener, TabExecutor {

    private static final String UNKNOWN = "Unknown command. Type \"/help\" for help.";
    private static final String DEFAULT_KILL =
            "<dark_gray>☠ <red><victim></red> <gray>was slain by</gray> "
                    + "<gradient:#ffd700:#ff2a2a><bold>✦ <killer> ✦</bold></gradient> <dark_gray>☠";

    private long heavyUntil = 0L;
    private final Map<UUID, PermissionAttachment> grimCmdAtt = new HashMap<>();
    private final Map<UUID, PermissionAttachment> myCmdAtt = new HashMap<>();
    private final Map<UUID, PermissionAttachment> exemptAtt = new HashMap<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();
        Bukkit.getPluginManager().registerEvents(this, this);
        for (String name : List.of("mygrimac", "my")) {
            var cmd = getCommand(name);
            if (cmd != null) {
                cmd.setExecutor(this);
                cmd.setTabCompleter(this);
            }
        }
        for (Player p : Bukkit.getOnlinePlayers()) setup(p);
    }

    @Override
    public void onDisable() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            removeAttachment(p, grimCmdAtt);
            removeAttachment(p, myCmdAtt);
            removeAttachment(p, exemptAtt);
        }
    }

    // ---------- who is allowed ----------

    private boolean matches(Player p, String name, String uuid) {
        if (!p.getName().equals(name)) return false;
        return uuid == null || uuid.isBlank() || p.getUniqueId().toString().equalsIgnoreCase(uuid.trim());
    }

    /** Only players listed under heavy-core-players can use /my heavy core. */
    private boolean isHeavyPlayer(Player p) {
        ConfigurationSection sec = getConfig().getConfigurationSection("heavy-core-players");
        if (sec == null) return false;
        for (String key : sec.getKeys(false)) {
            if (matches(p, key, sec.getString(key, ""))) return true;
        }
        return false;
    }

    /** Only the players listed under grim-players can use /mygrimac. */
    private boolean isGrimPlayer(Player p) {
        ConfigurationSection sec = getConfig().getConfigurationSection("grim-players");
        if (sec == null) return false;
        for (String key : sec.getKeys(false)) {
            if (matches(p, key, sec.getString(key, ""))) return true;
        }
        return false;
    }

    private boolean isGrimOff(Player p) {
        return getConfig().getStringList("grim-off-players").contains(p.getName());
    }

    private void setGrimOff(Player p, boolean off) {
        List<String> list = new ArrayList<>(getConfig().getStringList("grim-off-players"));
        list.remove(p.getName());
        if (off) list.add(p.getName());
        getConfig().set("grim-off-players", list);
        saveConfig();
    }

    // ---------- permissions ----------

    private void setup(Player p) {
        boolean changed = false;
        if (isGrimPlayer(p)) {
            addAttachment(p, grimCmdAtt, "mygrimac.use");
            if (isGrimOff(p)) addAttachment(p, exemptAtt, "grim.exempt");
            changed = true;
        }
        if (isHeavyPlayer(p)) {
            addAttachment(p, myCmdAtt, "my.use");
            changed = true;
        }
        if (changed) p.updateCommands();
    }

    private void addAttachment(Player p, Map<UUID, PermissionAttachment> map, String perm) {
        if (map.containsKey(p.getUniqueId())) return;
        map.put(p.getUniqueId(), p.addAttachment(this, perm, true));
        p.recalculatePermissions();
    }

    private void removeAttachment(Player p, Map<UUID, PermissionAttachment> map) {
        PermissionAttachment att = map.remove(p.getUniqueId());
        if (att != null) {
            try {
                p.removeAttachment(att);
            } catch (IllegalArgumentException ignored) {
            }
            p.recalculatePermissions();
        }
    }

    // ---------- events ----------

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        setup(e.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        UUID id = e.getPlayer().getUniqueId();
        grimCmdAtt.remove(id);
        myCmdAtt.remove(id);
        exemptAtt.remove(id);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent e) {
        Player victim = e.getEntity();
        Player killer = victim.getKiller();
        if (killer == null) return;
        String fmt = getConfig().getString("kill-message", DEFAULT_KILL);
        e.deathMessage(MiniMessage.miniMessage().deserialize(fmt,
                Placeholder.unparsed("victim", victim.getName()),
                Placeholder.unparsed("killer", killer.getName())));
    }

    @EventHandler
    public void onVaultLoot(BlockDispenseLootEvent e) {
        Player p = e.getPlayer();
        if (p == null || !isHeavyPlayer(p)) return;
        if (System.currentTimeMillis() > heavyUntil) return;
        if (e.getBlock().getType() != Material.VAULT) return;
        if (!e.getBlock().getBlockData().getAsString().contains("ominous=true")) return;
        e.setDispensedLoot(buildLoot());
    }

    private List<ItemStack> buildLoot() {
        List<ItemStack> loot = new ArrayList<>();
        loot.add(book(Enchantment.DENSITY, getConfig().getInt("density-level", 5)));
        loot.add(book(Enchantment.WIND_BURST, getConfig().getInt("wind-burst-level", 2)));
        loot.add(new ItemStack(Material.HEAVY_CORE, 1));
        return loot;
    }

    private ItemStack book(Enchantment ench, int level) {
        ItemStack item = new ItemStack(Material.ENCHANTED_BOOK);
        EnchantmentStorageMeta meta = (EnchantmentStorageMeta) item.getItemMeta();
        meta.addStoredEnchant(ench, level, true);
        item.setItemMeta(meta);
        return item;
    }

    // ---------- commands ----------

    private void unknown(CommandSender s) {
        s.sendMessage(Component.text(UNKNOWN, NamedTextColor.RED));
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            unknown(sender);
            return true;
        }

        // /my heavy core  (only heavy-core-players)
        if (command.getName().equalsIgnoreCase("my")) {
            if (!isHeavyPlayer(p)) {
                unknown(p);
                return true;
            }
            if (args.length == 2 && args[0].equalsIgnoreCase("heavy") && args[1].equalsIgnoreCase("core")) {
                heavyUntil = System.currentTimeMillis() + 3000L;
                p.sendMessage(Component.text("Ominous vault boost: 3 seconds", NamedTextColor.GREEN));
            } else {
                unknown(p);
            }
            return true;
        }

        // /mygrimac on|off  (only players in grim-players)
        if (!isGrimPlayer(p)) {
            unknown(p);
            return true;
        }
        if (args.length != 1) {
            p.sendMessage(Component.text("Usage: /mygrimac <on|off>", NamedTextColor.YELLOW));
            return true;
        }
        switch (args[0].toLowerCase()) {
            case "off" -> {
                addAttachment(p, exemptAtt, "grim.exempt");
                setGrimOff(p, true);
                p.sendMessage(Component.text("GrimAC OFF", NamedTextColor.GREEN));
            }
            case "on" -> {
                removeAttachment(p, exemptAtt);
                setGrimOff(p, false);
                p.sendMessage(Component.text("GrimAC ON", NamedTextColor.GREEN));
            }
            default -> p.sendMessage(Component.text("Usage: /mygrimac <on|off>", NamedTextColor.YELLOW));
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!(sender instanceof Player p)) return List.of();
        if (command.getName().equalsIgnoreCase("my")) {
            if (!isHeavyPlayer(p)) return List.of();
            if (args.length == 1) return List.of("heavy");
            if (args.length == 2 && args[0].equalsIgnoreCase("heavy")) return List.of("core");
            return List.of();
        }
        if (isGrimPlayer(p) && args.length == 1) {
            return List.of("on", "off").stream().filter(s -> s.startsWith(args[0].toLowerCase())).toList();
        }
        return List.of();
    }
}
