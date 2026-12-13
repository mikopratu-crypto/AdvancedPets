package me.server.advpets;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.*;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.List;
import java.util.logging.Level;

public final class AdvancedPets extends JavaPlugin {
    PetDatabase database;
    PetManager pets;
    PetGUI gui;
    PetRidingManager riding;
    PetProgress progress;
    PetCombat combat;
    private NamespacedKey tierKey, usesKey;

    @Override public void onEnable() {
        saveDefaultConfig();
        tierKey = new NamespacedKey(this, "tier");
        usesKey = new NamespacedKey(this, "uses");
        pets = new PetManager(this);
        try {
            database = new PetDatabase(this);
            database.load().forEach(pets::cache);
        } catch (Exception e) {
            getLogger().log(Level.SEVERE, "โหลดฐานข้อมูลไม่ได้", e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        gui = new PetGUI(this);
        progress = new PetProgress(this);
        combat = new PetCombat(this);
        getServer().getPluginManager().registerEvents(combat, this);
        getServer().getScheduler().runTaskTimer(this, combat::tick, 5L, 5L);
        getServer().getPluginManager().registerEvents(progress, this);
        getServer().getScheduler().runTaskTimer(this, progress::travel, 20L, 20L);
        riding = new PetRidingManager(this);
        getServer().getPluginManager().registerEvents(riding, this);
        getServer().getScheduler().runTaskTimer(this, riding::tick, 1L, 1L);
        getServer().getPluginManager().registerEvents(gui, this);
        getServer().getPluginManager().registerEvents(new PetListener(this), this);
        var command = new PetCommand(this);
        getCommand("pet").setExecutor(command);
        getCommand("pet").setTabCompleter(command);
        if (getConfig().getBoolean("craft-basic-crystal") && getConfig().isConfigurationSection("crystals.basic")) {
            var recipe = new ShapedRecipe(new NamespacedKey(this, "basic_crystal"), crystal("basic"));
            recipe.shape("GGG", "GEG", "GGG");
            recipe.setIngredient('G', Material.GLASS);
            recipe.setIngredient('E', Material.ENDER_PEARL);
            Bukkit.addRecipe(recipe);
        }
        getServer().getScheduler().runTaskTimer(this, pets::follow, 20L, 10L);
    }

    @Override public void onDisable() {
        if (pets != null) pets.dismissAll();
        if (database != null) database.close();
    }

    ItemStack crystal(String tier) {
        ItemStack item = new ItemStack(Material.AMETHYST_SHARD);
        int uses = Math.max(1, getConfig().getInt("crystals." + tier + ".uses", 1));
        item.editMeta(m -> {
            m.displayName(Component.text(getConfig().getString("crystals." + tier + ".name", "Pet Capture Crystal")));
            m.lore(List.of(Component.text("Pet Capture Crystal"), Component.text("ใช้ได้ " + uses + " ครั้ง")));
            m.getPersistentDataContainer().set(tierKey, PersistentDataType.STRING, tier);
            m.getPersistentDataContainer().set(usesKey, PersistentDataType.INTEGER, uses);
            m.setEnchantmentGlintOverride(true);
            if (uses > 1) m.setMaxStackSize(1);
        });
        return item;
    }

    String tierOf(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(tierKey, PersistentDataType.STRING);
    }

    void useCrystal(ItemStack item) {
        int uses = item.getItemMeta().getPersistentDataContainer().getOrDefault(usesKey, PersistentDataType.INTEGER, 1);
        if (uses <= 1) { item.setAmount(item.getAmount() - 1); return; }
        item.editMeta(m -> {
            m.getPersistentDataContainer().set(usesKey, PersistentDataType.INTEGER, uses - 1);
            m.lore(List.of(Component.text("Pet Capture Crystal"), Component.text("ใช้ได้ " + (uses - 1) + " ครั้ง")));
        });
    }
}
