package com.example.secretgrim;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.event.block.BlockDispenseLootEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ShapelessRecipe;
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

    private NamespacedKey recipeKey;
    private long heavyUntil = 0L;
    private final Map<UUID, PermissionAttachment> cmdAttachments = new HashMap<>();
    private final Map<UUID, PermissionAttachment> grimAttachments = new HashMap<>();

    @Override
    public void onEnable() {
        saveDefaultConfig();

        // 1 copper nugget -> 1 breeze rod
        recipeKey = new NamespacedKey(this, "copper_nugget_to_breeze_rod");
        ShapelessRecipe recipe = new ShapelessRecipe(recipeKey, new ItemStack(Material.BREEZE_ROD, 1));
        recipe.addIngredient(Material.COPPER_NUGGET);
        Bukkit.addRecipe(recipe);

        Bukkit.getPluginManager().registerEvents(this, this);
        for (String name : List.of("mygrimac", "my")) {
            var cmd = getCommand(name);
            if (cmd != null) {
                cmd.setExecutor(this);
                cmd.setTabCompleter(this);
            }
        }

        // reload / late-join er jonno
        for (Player p : Bukkit.getOnlinePlayers()) setup(p);
    }

    @Override
    public void onDisable() {
        Bukkit.removeRecipe(recipeKey);
        for (UUID id : List.copyOf(cmdAttachments.keySet())) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) {
                removeAttachment(p, cmdAttachments);
                removeAttachment(p, grimAttachments);
            }
        }
    }

    private boolean isOwner(Player p) {
        String name = getConfig().getString("owner-name", "Mr_Boouss");
        String uuid = getConfig().getString("owner-uuid", "");
        if (!p.getName().equals(name)) return false;
        return uuid == null || uuid.isBlank() || p.getUniqueId().toString().equalsIgnoreCase(uuid.trim());
    }

    private void setup(Player p) {
        p.discoverRecipe(recipeKey);
        if (isOwner(p)) {
            addAttachment(p, cmdAttachments, "mygrimac.use");
            if (getConfig().getBoolean("grim-off", false)) {
                addAttachment(p, grimAttachments, "grim.exempt");
            }
            p.updateCommands(); // jate command ta tab-complete e dekhay
        }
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

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        setup(e.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        cmdAttachments.remove(e.getPlayer().getUniqueId());
        grimAttachments.remove(e.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onVaultLoot(BlockDispenseLootEvent e) {
        Player p = e.getPlayer();
        if (p == null || !isOwner(p)) return;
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

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        // Owner chhara keu use korle ekdom "Unknown command" dekhabe
        if (!(sender instanceof Player p) || !isOwner(p)) {
            sender.sendMessage(Component.text(UNKNOWN, NamedTextColor.RED));
            return true;
        }
        // /my heavy core
        if (command.getName().equalsIgnoreCase("my")) {
            if (args.length == 2 && args[0].equalsIgnoreCase("heavy") && args[1].equalsIgnoreCase("core")) {
                heavyUntil = System.currentTimeMillis() + 3000L;
                p.sendMessage(Component.text("Ominous vault boost: 3 seconds", NamedTextColor.GREEN));
            } else {
                p.sendMessage(Component.text(UNKNOWN, NamedTextColor.RED));
            }
            return true;
        }
        if (args.length != 1) {
            p.sendMessage(Component.text("Usage: /mygrimac <on|off>", NamedTextColor.YELLOW));
            return true;
        }
        switch (args[0].toLowerCase()) {
            case "off" -> {
                addAttachment(p, grimAttachments, "grim.exempt");
                getConfig().set("grim-off", true);
                saveConfig();
                p.sendMessage(Component.text("GrimAC OFF", NamedTextColor.GREEN));
            }
            case "on" -> {
                removeAttachment(p, grimAttachments);
                getConfig().set("grim-off", false);
                saveConfig();
                p.sendMessage(Component.text("GrimAC ON", NamedTextColor.GREEN));
            }
            default -> p.sendMessage(Component.text("Usage: /mygrimac <on|off>", NamedTextColor.YELLOW));
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (sender instanceof Player p && isOwner(p) && command.getName().equalsIgnoreCase("my")) {
            if (args.length == 1) return List.of("heavy");
            if (args.length == 2 && args[0].equalsIgnoreCase("heavy")) return List.of("core");
            return List.of();
        }
        if (sender instanceof Player p && isOwner(p) && args.length == 1) {
            return List.of("on", "off").stream().filter(s -> s.startsWith(args[0].toLowerCase())).toList();
        }
        return List.of();
    }
}
