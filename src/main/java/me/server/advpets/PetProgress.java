package me.server.advpets;

import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.CreatureSpawnEvent.SpawnReason;
import org.bukkit.event.entity.EntityDeathEvent;
import java.util.*;

final class PetProgress implements Listener {
    private final AdvancedPets plugin;
    private final Map<UUID, Location> last = new HashMap<>();
    private final Map<UUID, Double> walked = new HashMap<>();
    PetProgress(AdvancedPets plugin) { this.plugin = plugin; }

    private int setting(String key) { return plugin.getConfig().getInt(key); }
    int maxLevel() { return Math.max(1, setting("settings.max-pet-level")); }
    int needed(Pet p) { return Math.max(1, p.level * setting("exp.per-level")); }
    int perLevel() { return Math.max(0, setting("stats.points-per-level")); }

    void gain(Player owner, Pet pet, int amount) {
        if (amount <= 0 || pet.level >= maxLevel()) return;
        pet.exp += amount;
        boolean up = false;
        while (pet.level < maxLevel() && pet.exp >= needed(pet)) {
            pet.exp -= needed(pet);
            pet.level++;
            pet.points += perLevel();
            up = true;
        }
        if (pet.level >= maxLevel()) pet.exp = 0;
        plugin.database.save(pet);
        if (!up) return;
        owner.sendMessage(pet.name + " เลเวลอัปเป็น " + pet.level + "! มี " + pet.points + " แต้ม พิมพ์ /pet upgrade");
        Mob m = plugin.pets.isOut(pet) ? plugin.pets.mob(pet.owner) : null;
        if (m != null) {
            m.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, m.getLocation().add(0, 1, 0), 30, 0.5, 0.5, 0.5);
            m.customName(plugin.pets.title(pet));
        }
    }

    double multiplier(Pet pet, PetStat stat) {
        return 1 + pet.stat(stat) * plugin.getConfig().getDouble("stats.per-point." + stat.name());
    }

    /** ใส่เลือดตาม rarity และแต้ม (คำนวณจากค่าเดิมของ entity ทุกครั้ง ไม่ทบซ้อน) */
    void apply(Mob m, Pet pet, double baseHealth) {
        var attribute = m.getAttribute(Attribute.MAX_HEALTH);
        if (attribute == null) return;
        double bonus = plugin.getConfig().getDouble("rarity." + pet.rarity + ".bonus");
        double health = baseHealth * (1 + bonus) + pet.stat(PetStat.HEALTH) * plugin.getConfig().getDouble("stats.health-per-point");
        attribute.setBaseValue(Math.min(1024, health));
        m.setHealth(attribute.getValue());
    }

    /** คืน null เมื่อสำเร็จ */
    String upgrade(Pet pet, PetStat stat, int amount) {
        if (!stat.active) return "ค่านี้จะเปิดในเฟส 4";
        int room = setting("stats.max-stat-value") - pet.stat(stat);
        int spend = Math.min(amount, Math.min(pet.points, room));
        if (spend <= 0) return pet.points <= 0 ? "ไม่มีแต้มเหลือ" : "ค่านี้เต็มแล้ว";
        pet.points -= spend;
        pet.stats.merge(stat, spend, Integer::sum);
        changed(pet);
        return null;
    }

    void reset(Pet pet) {
        pet.points += pet.stats.values().stream().mapToInt(Integer::intValue).sum();
        pet.stats.clear();
        changed(pet);
    }

    void changed(Pet pet) {
        plugin.database.save(pet);
        plugin.pets.refresh(pet);
    }

    // ---------- ได้ EXP จากการฆ่า ขณะสัตว์อยู่ใกล้ ----------
    @EventHandler public void onKill(EntityDeathEvent e) {
        LivingEntity dead = e.getEntity();
        Player p = dead.getKiller();
        if (p == null || plugin.pets.isPet(dead) || dead instanceof Player) return;
        Pet pet = plugin.pets.current(p.getUniqueId());
        Mob m = plugin.pets.mob(p.getUniqueId());
        if (pet == null || m == null || m.getWorld() != dead.getWorld()
                || m.getLocation().distanceSquared(dead.getLocation()) > 32 * 32) return;
        var reason = dead.getEntitySpawnReason();
        if (reason == SpawnReason.SPAWNER || reason == SpawnReason.TRIAL_SPAWNER) return;   // กันฟาร์ม
        boolean boss = dead instanceof Boss || dead instanceof Warden || dead instanceof ElderGuardian;
        boolean tough = dead instanceof Enderman || dead instanceof Blaze || dead instanceof Ravager
                || dead instanceof Evoker || dead instanceof WitherSkeleton;
        if (boss) gain(p, pet, setting("exp.boss"));
        else if (tough) gain(p, pet, setting("exp.tough-monster"));
        else if (dead instanceof Enemy) gain(p, pet, setting("exp.monster"));
    }

    // ---------- เดินทางกับเจ้าของ (เรียกทุก 1 วินาที) ----------
    void travel() {
        int blocks = setting("exp.travel-blocks");
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            UUID id = p.getUniqueId();
            Pet pet = plugin.pets.current(id);
            Location now = p.getLocation(), before = last.put(id, now);
            if (pet == null || blocks <= 0 || before == null || before.getWorld() != now.getWorld()) continue;
            double moved = before.distance(now);
            if (moved > 20) continue;      // เทเลพอร์ตไม่นับ
            double total = walked.getOrDefault(id, 0.0) + moved;
            if (total >= blocks) {
                total -= blocks;
                gain(p, pet, 1);
            }
            walked.put(id, total);
        }
    }

    void openInfo(Player p, Pet pet) {
        p.sendMessage(plugin.pets.title(pet).append(Component.text(" EXP " + pet.exp + "/" + needed(pet)
                + " | แต้ม " + pet.points)));
    }
}
