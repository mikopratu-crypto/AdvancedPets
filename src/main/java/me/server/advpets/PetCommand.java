package me.server.advpets;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.*;
import org.bukkit.entity.*;
import java.util.*;

final class PetCommand implements TabExecutor {
    private final AdvancedPets plugin;
    PetCommand(AdvancedPets plugin) { this.plugin = plugin; }

    @Override public boolean onCommand(CommandSender s, Command c, String label, String[] a) {
        String sub = a.length == 0 ? "menu" : a[0].toLowerCase(Locale.ROOT);
        if (sub.equals("admin")) { admin(s, a); return true; }
        if (!(s instanceof Player p) || sub.equals("help")) {
            s.sendMessage("/pet [menu|list|capture|summon [id]|ride|dismiss|info|rename <ชื่อ>|help]");
            s.sendMessage("/pet admin give <ผู้เล่น> <entity> [จำนวน] | crystal <ผู้เล่น> <ระดับ> [จำนวน] | remove <ผู้เล่น> <id> | list | reload");
            return true;
        }
        if (!p.hasPermission("advancedpets.use")) { p.sendMessage("ไม่มีสิทธิ์"); return true; }
        var mine = plugin.pets.of(p.getUniqueId());
        switch (sub) {
            case "menu" -> plugin.gui.list(p, 0);
            case "capture" -> p.sendMessage("ถือ Capture Crystal แล้วคลิกขวาที่สัตว์ (คราฟ: กระจก 8 ล้อมไข่มุกเอนเดอร์)");
            case "list" -> {
                if (mine.isEmpty()) p.sendMessage("ยังไม่มีสัตว์เลี้ยง");
                mine.forEach(x -> p.sendMessage(shortId(x) + " " + x.name + " (" + x.type + ", " + x.rarity + ")"));
            }
            case "summon" -> {
                // ไม่ระบุ id = ตัวโปรด หรือตัวแรก
                Pet pet = a.length > 1
                        ? mine.stream().filter(x -> shortId(x).equalsIgnoreCase(a[1])).findFirst().orElse(null)
                        : mine.stream().filter(x -> x.favorite).findFirst().orElse(mine.isEmpty() ? null : mine.get(0));
                if (pet == null) p.sendMessage("ไม่พบสัตว์ ดู id ด้วย /pet list");
                else if (plugin.pets.isOut(pet)) p.sendMessage("สัตว์ตัวนี้ออกมาแล้ว");
                else {
                    String error = plugin.pets.summon(p, pet);
                    if (error != null) p.sendMessage(error);
                }
            }
            case "ride" -> {
                String error = plugin.riding.ride(p);
                if (error != null) p.sendMessage(error);
            }
            case "dismiss" -> p.sendMessage(plugin.pets.dismiss(p.getUniqueId()) ? "เก็บสัตว์แล้ว" : "ไม่มีสัตว์ที่เรียกอยู่");
            case "info" -> {
                Pet pet = plugin.pets.current(p.getUniqueId());
                if (pet == null) p.sendMessage("เรียกสัตว์ก่อน");
                else plugin.progress.openInfo(p, pet);
            }
            case "stats", "upgrade" -> {
                Pet pet = plugin.pets.current(p.getUniqueId());
                if (pet == null) p.sendMessage("เรียกสัตว์ก่อน");
                else plugin.gui.stats(p, pet, 1);
            }
            case "mode" -> {
                Pet pet = plugin.pets.current(p.getUniqueId());
                String error = pet == null ? "เรียกสัตว์ก่อน"
                        : plugin.combat.setMode(pet, a.length > 1 ? a[1] : "");
                p.sendMessage(error != null ? error : "โหมด: " + pet.mode);
            }
            case "target" -> {
                String error = plugin.combat.command(p, p.getTargetEntity(30));
                p.sendMessage(error != null ? error : "สั่งโจมตีแล้ว");
            }
            case "skill" -> {
                Pet pet = plugin.pets.current(p.getUniqueId());
                if (pet == null) p.sendMessage("เรียกสัตว์ก่อน");
                else plugin.gui.skills(p, pet);
            }
            case "rename" -> {
                Pet pet = plugin.pets.current(p.getUniqueId());
                String name = String.join(" ", Arrays.copyOfRange(a, 1, a.length)).trim();
                if (pet == null || name.isEmpty() || name.length() > 16) p.sendMessage("เรียกสัตว์ก่อน ชื่อยาว 1-16 ตัว");
                else {
                    pet.name = name;
                    plugin.database.save(pet);
                    plugin.pets.summon(p, pet);
                }
            }
            default -> p.sendMessage("คำสั่งนี้ยังไม่มีในเฟสนี้ ดู /pet help");
        }
        return true;
    }

    private static String shortId(Pet p) { return p.id.toString().substring(0, 8); }

    private OfflinePlayer find(String name) {
        List<String> tries = new ArrayList<>(List.of(name));
        if (Bukkit.getPluginManager().isPluginEnabled("floodgate")) tries.add(FloodgateHook.prefix() + name);
        for (String t : tries)
            for (Player p : Bukkit.getOnlinePlayers()) if (p.getName().equalsIgnoreCase(t)) return p;
        for (String t : tries) {
            OfflinePlayer cached = Bukkit.getOfflinePlayerIfCached(t);
            if (cached != null) return cached;
        }
        return null;
    }

    private void admin(CommandSender s, String[] a) {
        String sub = a.length < 2 ? "" : a[1].toLowerCase(Locale.ROOT);
        if (!List.of("give", "crystal", "remove", "list", "reload", "setlevel", "setstat").contains(sub)) {
            s.sendMessage("/pet admin give | crystal | remove | list | reload");
            return;
        }
        if (!s.hasPermission("advancedpets.admin." + sub)) { s.sendMessage("ไม่มีสิทธิ์"); return; }
        if (sub.equals("reload")) { plugin.reloadConfig(); s.sendMessage("โหลด config แล้ว"); return; }
        if (sub.equals("list")) {
            plugin.pets.all().forEach(list -> list.forEach(x -> s.sendMessage(
                    Bukkit.getOfflinePlayer(x.owner).getName() + " " + shortId(x) + " " + x.type + " " + x.rarity)));
            return;
        }
        if (a.length < 4) { s.sendMessage("ข้อมูลไม่ครบ ดู /pet help"); return; }
        OfflinePlayer target = find(a[2]);
        if (target == null) { s.sendMessage("ไม่พบผู้เล่น " + a[2] + " (ต้องเคยเข้าเซิร์ฟ)"); return; }
        if (sub.equals("remove")) {
            var pet = plugin.pets.of(target.getUniqueId()).stream()
                    .filter(x -> shortId(x).equalsIgnoreCase(a[3])).findFirst().orElse(null);
            if (pet == null) s.sendMessage("ไม่พบสัตว์ id " + a[3]);
            else { plugin.pets.remove(pet); s.sendMessage("ลบแล้ว"); }
            return;
        }
        if (sub.equals("setlevel") || sub.equals("setstat")) {
            var pet = plugin.pets.of(target.getUniqueId()).stream()
                    .filter(x -> shortId(x).equalsIgnoreCase(a[3])).findFirst().orElse(null);
            if (pet == null) { s.sendMessage("ไม่พบสัตว์ id " + a[3]); return; }
            try {
                if (sub.equals("setlevel")) {
                    int level = Integer.parseInt(a[4]);
                    if (level < 1 || level > plugin.progress.maxLevel()) throw new IllegalArgumentException();
                    pet.level = level;
                    pet.exp = 0;
                    pet.stats.clear();
                    pet.points = (level - 1) * plugin.progress.perLevel();
                } else {
                    PetStat stat = PetStat.valueOf(a[4].toUpperCase(Locale.ROOT));
                    int value = Integer.parseInt(a[5]);
                    if (value < 0 || value > plugin.getConfig().getInt("stats.max-stat-value")) throw new IllegalArgumentException();
                    pet.stats.put(stat, value);
                }
            } catch (IllegalArgumentException | ArrayIndexOutOfBoundsException e) {
                s.sendMessage("ค่าไม่ถูกต้อง: setlevel <ผู้เล่น> <id> <เลเวล> | setstat <ผู้เล่น> <id> <stat> <ค่า>");
                return;
            }
            plugin.progress.changed(pet);
            s.sendMessage("เรียบร้อย");
            return;
        }
        int amount;
        try { amount = a.length > 4 ? Integer.parseInt(a[4]) : 1; }
        catch (NumberFormatException e) { amount = 0; }
        if (amount < 1 || amount > 64) { s.sendMessage("จำนวนต้องเป็น 1-64"); return; }
        if (sub.equals("crystal")) {
            String tier = a[3].toLowerCase(Locale.ROOT);
            if (!(target instanceof Player t)) { s.sendMessage("ผู้เล่นต้องออนไลน์"); return; }
            if (!plugin.getConfig().isConfigurationSection("crystals." + tier)) { s.sendMessage("ไม่มีระดับ " + tier); return; }
            for (int i = 0; i < amount; i++)
                t.getInventory().addItem(plugin.crystal(tier)).values()
                        .forEach(item -> t.getWorld().dropItem(t.getLocation(), item));
            s.sendMessage("ให้ crystal แล้ว");
            return;
        }
        EntityType type;
        try { type = EntityType.valueOf(a[3].toUpperCase(Locale.ROOT)); }
        catch (IllegalArgumentException e) { s.sendMessage("ไม่มี entity " + a[3]); return; }
        Class<?> kind = type.getEntityClass();
        if (!type.isSpawnable() || kind == null || !Mob.class.isAssignableFrom(kind)
                || plugin.getConfig().getStringList("capture.blacklist").contains(type.name())) {
            s.sendMessage("entity นี้ไม่รองรับเป็นสัตว์เลี้ยง");
            return;
        }
        int given = 0;
        while (given < amount && !plugin.pets.full(target.getUniqueId())) {
            plugin.pets.create(target.getUniqueId(), type, plugin.pets.rollRarity(), "");
            given++;
        }
        s.sendMessage("ให้ " + type.name() + " x" + given + (given < amount ? " (ที่เก็บเต็ม)" : ""));
    }

    @Override public List<String> onTabComplete(CommandSender s, Command c, String label, String[] a) {
        List<String> base = a.length == 1
                ? List.of("menu", "list", "capture", "summon", "ride", "stats", "upgrade", "mode", "target", "skill", "dismiss", "info", "rename", "help", "admin")
                : a.length == 2 && a[0].equals("admin") ? List.of("give", "crystal", "remove", "list", "reload", "setlevel", "setstat") : null;
        return base == null ? null : base.stream().filter(x -> x.startsWith(a[a.length - 1])).toList();
    }
}
