package me.server.advpets;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.*;
import java.util.*;

final class PetGUI implements Listener {
    record Option(String label, String lore, Material icon, Runnable action) {}
    private static final class Holder implements InventoryHolder {
        List<Option> options; Inventory inv;
        @Override public Inventory getInventory() { return inv; }
    }
    private final AdvancedPets plugin;
    PetGUI(AdvancedPets plugin) { this.plugin = plugin; }

    private static Material icon(Pet p) {
        Material egg = Material.matchMaterial(p.type + "_SPAWN_EGG");
        return egg != null ? egg : Material.NAME_TAG;
    }

    void list(Player p, int page) {
        List<Pet> pets = new ArrayList<>(plugin.pets.of(p.getUniqueId()));
        pets.sort(Comparator.comparing((Pet x) -> !x.favorite));
        List<Option> options = new ArrayList<>();
        for (int i = page * 45; i < Math.min(pets.size(), page * 45 + 45); i++) {
            Pet pet = pets.get(i);
            options.add(new Option((pet.favorite ? "★ " : "") + pet.name, "Lv." + pet.level + " " + pet.rarity + " " + pet.type,
                    icon(pet), () -> detail(p, pet)));
        }
        if (page > 0) options.add(new Option("หน้าก่อน", "", Material.ARROW, () -> list(p, page - 1)));
        if ((page + 1) * 45 < pets.size()) options.add(new Option("หน้าต่อไป", "", Material.ARROW, () -> list(p, page + 1)));
        options.add(new Option("ปิดเมนู", "สัตว์ทั้งหมด " + pets.size() + " ตัว", Material.BARRIER, () -> {}));
        show(p, "My Pets", options);
    }

    void detail(Player p, Pet pet) {
        if (!plugin.pets.of(p.getUniqueId()).contains(pet)) return;
        boolean out = plugin.pets.isOut(pet);
        show(p, pet.name, new ArrayList<>(List.of(
                new Option("ข้อมูล", pet.type + " | " + pet.rarity + " | Lv." + pet.level + " | EXP " + pet.exp + "/" + plugin.progress.needed(pet),
                        icon(pet), () -> detail(p, pet)),
                new Option(out ? "เก็บสัตว์" : "เรียกสัตว์", "เรียกได้ครั้งละ 1 ตัว", Material.LEAD, () -> {
                    if (plugin.pets.isOut(pet)) plugin.pets.dismiss(pet.owner);
                    else {
                        String error = plugin.pets.summon(p, pet);
                        if (error != null) p.sendMessage(error);
                    }
                }),
                new Option("ขี่สัตว์", "ต้องเรียกตัวนี้ออกมาก่อน", Material.SADDLE, () -> {
                    String error = plugin.pets.isOut(pet) ? plugin.riding.ride(p) : "เรียกสัตว์ตัวนี้ก่อน";
                    if (error != null) p.sendMessage(error);
                }),
                new Option("Stats และอัปเกรด", "แต้มเหลือ " + pet.points, Material.EXPERIENCE_BOTTLE, () -> stats(p, pet, 1)),
                new Option("โหมด: " + pet.mode, "กดเพื่อเปลี่ยน", Material.IRON_SWORD, () -> {
                    int next = (PetCombat.MODES.indexOf(pet.mode) + 1) % PetCombat.MODES.size();
                    plugin.combat.setMode(pet, PetCombat.MODES.get(next));
                    detail(p, pet);
                }),
                new Option("สกิล", "ใช้อัตโนมัติตอนต่อสู้", Material.ENCHANTED_BOOK, () -> skills(p, pet)),
                new Option(pet.favorite ? "เลิกเป็นตัวโปรด" : "ตั้งเป็นตัวโปรด", "ตัวโปรดแสดงก่อน", Material.NETHER_STAR, () -> {
                    pet.favorite = !pet.favorite;
                    plugin.database.save(pet);
                    detail(p, pet);
                }),
                new Option("เปลี่ยนชื่อ", "เรียกออกมา แล้วพิมพ์ /pet rename ชื่อ", Material.NAME_TAG, () -> detail(p, pet)),
                new Option("ปล่อยสัตว์", "ต้องยืนยันอีกครั้ง", Material.TNT, () -> show(p, "ยืนยันปล่อยสัตว์?", List.of(
                        new Option("ยืนยัน", "กู้คืนไม่ได้", Material.TNT, () -> {
                            if (plugin.pets.of(p.getUniqueId()).contains(pet)) plugin.pets.remove(pet);
                        }),
                        new Option("ยกเลิก", "", Material.ARROW, () -> detail(p, pet))))),
                new Option("กลับ", "", Material.ARROW, () -> list(p, 0)))));
    }

    void stats(Player p, Pet pet, int step) {
        if (!plugin.pets.of(p.getUniqueId()).contains(pet)) return;
        List<Option> options = new ArrayList<>();
        for (PetStat stat : PetStat.values()) {
            int now = pet.stat(stat);
            String lore = stat.active ? "ตอนนี้ " + now + " -> " + (now + Math.min(step, pet.points)) : "เปิดในเฟส 4";
            options.add(new Option(stat.label + ": " + now, lore, stat.icon, () -> {
                String error = plugin.progress.upgrade(pet, stat, step);
                if (error != null) p.sendMessage(error);
                stats(p, pet, step);
            }));
        }
        int next = step == 1 ? 5 : step == 5 ? 25 : 1;
        options.add(new Option("ใช้ครั้งละ " + step + " แต้ม", "กดเพื่อเปลี่ยนเป็น " + next, Material.COMPARATOR,
                () -> stats(p, pet, next)));
        if (plugin.getConfig().getBoolean("stats.reset-enabled"))
            options.add(new Option("รีเซ็ต Stats", "คืนแต้มทั้งหมด", Material.WATER_BUCKET, () -> show(p, "ยืนยันรีเซ็ต?", List.of(
                    new Option("ยืนยัน", "คืนแต้มทั้งหมด", Material.WATER_BUCKET, () -> {
                        if (plugin.pets.of(p.getUniqueId()).contains(pet)) plugin.progress.reset(pet);
                        stats(p, pet, step);
                    }),
                    new Option("ยกเลิก", "", Material.ARROW, () -> stats(p, pet, step))))));
        options.add(new Option("กลับ", "", Material.ARROW, () -> detail(p, pet)));
        show(p, "Stats | แต้ม " + pet.points, options);
    }

    void skills(Player p, Pet pet) {
        if (!plugin.pets.of(p.getUniqueId()).contains(pet)) return;
        List<Option> options = new ArrayList<>();
        var skills = PetSkill.of(pet.type);
        for (int i = 0; i < skills.size(); i++) {
            PetSkill skill = skills.get(i);
            int unlock = i == 0 ? 5 : 15;
            options.add(new Option(skill.label, pet.level >= unlock
                    ? "คูลดาวน์ " + skill.cooldown + " วิ | สแตมินา " + skill.stamina
                    : "ปลดล็อกที่ Lv." + unlock, Material.ENCHANTED_BOOK, () -> skills(p, pet)));
        }
        options.add(new Option("กลับ", "", Material.ARROW, () -> detail(p, pet)));
        show(p, "Skills", options);
    }

    private void show(Player p, String title, List<Option> options) {
        if (Bukkit.getPluginManager().isPluginEnabled("floodgate")
                && FloodgateHook.send(plugin, p, title, options)) return;
        Holder h = new Holder();
        h.options = options;
        h.inv = Bukkit.createInventory(h, Math.max(9, (options.size() + 8) / 9 * 9), Component.text(title));
        for (int i = 0; i < options.size(); i++) {
            Option o = options.get(i);
            ItemStack item = new ItemStack(o.icon());
            item.editMeta(m -> {
                m.displayName(Component.text(o.label()));
                m.lore(List.of(Component.text(o.lore())));
            });
            h.inv.setItem(i, item);
        }
        p.openInventory(h.inv);
    }

    @EventHandler public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof Holder) e.setCancelled(true);
    }
    @EventHandler public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Holder h)) return;
        e.setCancelled(true);
        int slot = e.getRawSlot();
        if (slot < 0 || slot >= h.options.size()) return;
        Player p = (Player) e.getWhoClicked();
        Bukkit.getScheduler().runTask(plugin, () -> {
            p.closeInventory();
            h.options.get(slot).action().run();
        });
    }
}
