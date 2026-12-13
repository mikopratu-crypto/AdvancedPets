package me.server.advpets;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.persistence.PersistentDataType;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

final class PetManager {
    private final AdvancedPets plugin;
    private final Map<UUID, List<Pet>> pets = new HashMap<>();
    private final Map<UUID, Mob> active = new HashMap<>();
    private final Map<UUID, Pet> activePet = new HashMap<>();
    private final Map<UUID, Double> baseHealth = new HashMap<>();
    final NamespacedKey petKey;

    PetManager(AdvancedPets plugin) {
        this.plugin = plugin;
        petKey = new NamespacedKey(plugin, "pet");
    }

    void cache(Pet p) { pets.computeIfAbsent(p.owner, k -> new ArrayList<>()).add(p); }
    List<Pet> of(UUID owner) { return pets.getOrDefault(owner, List.of()); }
    Collection<List<Pet>> all() { return pets.values(); }
    boolean full(UUID owner) { return of(owner).size() >= Math.max(1, plugin.getConfig().getInt("settings.max-stored-pets")); }
    boolean isPet(Entity e) { return e.getPersistentDataContainer().has(petKey); }
    boolean isOut(Pet p) { return activePet.get(p.owner) == p; }
    Pet current(UUID owner) { return activePet.get(owner); }
    Mob mob(UUID owner) { return active.get(owner); }

    Pet create(UUID owner, EntityType type, String rarity, String snapshot) {
        Pet p = new Pet();
        p.id = UUID.randomUUID();
        p.owner = owner;
        p.type = type.name();
        p.name = type.name().toLowerCase(Locale.ROOT);
        p.rarity = rarity;
        p.snapshot = snapshot;
        p.created = System.currentTimeMillis();
        cache(p);
        plugin.database.save(p);
        return p;
    }

    String rollRarity() {
        var section = plugin.getConfig().getConfigurationSection("rarity");
        if (section == null) return "COMMON";
        int total = section.getKeys(false).stream().mapToInt(k -> Math.max(0, section.getInt(k + ".weight"))).sum();
        if (total <= 0) return "COMMON";
        int roll = ThreadLocalRandom.current().nextInt(total);
        for (String k : section.getKeys(false)) {
            roll -= Math.max(0, section.getInt(k + ".weight"));
            if (roll < 0) return k;
        }
        return "COMMON";
    }

    Component title(Pet p) {
        NamedTextColor color = NamedTextColor.NAMES.value(plugin.getConfig().getString("rarity." + p.rarity + ".color", "white"));
        return Component.text(p.name + " [Lv." + p.level + " " + p.rarity + "]", color == null ? NamedTextColor.WHITE : color);
    }

    /** คืน null เมื่อสำเร็จ หรือข้อความบอกสาเหตุ */
    String summon(Player player, Pet pet) {
        if (!pet.owner.equals(player.getUniqueId()) || !of(pet.owner).contains(pet)) return "ไม่พบสัตว์ตัวนี้";
        long wait = (pet.reviveAt - System.currentTimeMillis()) / 1000;
        if (wait > 0) return "สัตว์ยังพักอยู่ อีก " + wait + " วินาที";
        dismiss(pet.owner);
        Location at = player.getLocation();
        Entity spawned;
        try {
            if (pet.snapshot.isEmpty()) spawned = at.getWorld().spawnEntity(at, EntityType.valueOf(pet.type));
            else spawned = Bukkit.getEntityFactory().createEntitySnapshot(pet.snapshot).createEntity(at);
        } catch (IllegalArgumentException e) {
            plugin.getLogger().warning("เรียกสัตว์ไม่ได้ " + pet.id + ": " + e.getMessage());
            return "เรียกสัตว์ชนิดนี้ไม่ได้";
        }
        if (!(spawned instanceof Mob m) || !spawned.isValid()) {
            spawned.remove();
            return "เรียกไม่ได้ (เช่น โลกโหมด Peaceful หรือพื้นที่ห้ามเกิดม็อบ)";
        }
        m.getPersistentDataContainer().set(petKey, PersistentDataType.STRING, pet.id.toString());
        m.setPersistent(false);          // ข้อมูลจริงอยู่ในฐานข้อมูล กันตัวซ้ำหลังรีสตาร์ต
        m.setRemoveWhenFarAway(false);
        m.setInvulnerable(false);
        m.setCanPickupItems(false);
        m.setTarget(null);
        Bukkit.getMobGoals().removeAllGoals(m);
        var health = m.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH);
        if (health != null) baseHealth.put(pet.owner, health.getBaseValue());
        plugin.progress.apply(m, pet, baseHealth.getOrDefault(pet.owner, 20.0));
        m.customName(title(pet));
        m.setCustomNameVisible(true);
        active.put(pet.owner, m);
        activePet.put(pet.owner, pet);
        return null;
    }

    void refresh(Pet pet) {
        if (!isOut(pet)) return;
        Mob m = active.get(pet.owner);
        plugin.progress.apply(m, pet, baseHealth.getOrDefault(pet.owner, 20.0));
        m.customName(title(pet));
    }

    boolean dismiss(UUID owner) {
        activePet.remove(owner);
        Mob m = active.remove(owner);
        if (m == null) return false;
        m.eject();
        m.remove();
        return true;
    }

    void forget(UUID owner) {
        activePet.remove(owner);
        active.remove(owner);
    }

    UUID ownerOf(Entity e) {
        for (var entry : active.entrySet()) if (entry.getValue().equals(e)) return entry.getKey();
        return null;
    }

    void dismissAll() { new ArrayList<>(active.keySet()).forEach(this::dismiss); }

    void remove(Pet p) {
        if (isOut(p)) dismiss(p.owner);
        pets.getOrDefault(p.owner, new ArrayList<>()).remove(p);
        plugin.database.delete(p);
    }

    void follow() {
        double near = plugin.getConfig().getDouble("settings.follow-start-distance", 3);
        double far = plugin.getConfig().getDouble("settings.teleport-distance", 20);
        for (UUID id : new ArrayList<>(active.keySet())) {
            Player p = Bukkit.getPlayer(id);
            Mob m = active.get(id);
            if (p == null || !m.isValid()) { dismiss(id); continue; }
            if (m.getPassengers().contains(p)) continue;
            m.setGravity(true);
            if (plugin.combat.fighting(id)) continue;
            if (p.getWorld() != m.getWorld() || p.getLocation().distanceSquared(m.getLocation()) > far * far) {
                m.teleport(p.getLocation());
            } else if (p.getLocation().distanceSquared(m.getLocation()) > near * near) {
                m.getPathfinder().moveTo(p, 1.3 * plugin.progress.multiplier(activePet.get(id), PetStat.SPEED));
            }
        }
    }
}
