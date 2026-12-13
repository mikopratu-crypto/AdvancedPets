package me.server.advpets;

import org.bukkit.attribute.Attribute;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

final class PetCombat implements Listener {
    static final List<String> MODES = List.of("PASSIVE", "DEFENSIVE", "AGGRESSIVE", "FOLLOW");

    private static final class State {
        LivingEntity target;
        double stamina = 100;
        long nextAttack;
        final Map<PetSkill, Long> ready = new EnumMap<>(PetSkill.class);
    }

    private final AdvancedPets plugin;
    private final Map<UUID, State> states = new HashMap<>();
    PetCombat(AdvancedPets plugin) { this.plugin = plugin; }

    private State state(UUID owner) { return states.computeIfAbsent(owner, k -> new State()); }
    private double number(String key) { return plugin.getConfig().getDouble("combat." + key); }
    private boolean enabled() { return plugin.getConfig().getBoolean("combat.enabled"); }
    boolean fighting(UUID owner) { var s = states.get(owner); return s != null && s.target != null; }

    // โจมตีได้เฉพาะมอนสเตอร์ ไม่โจมตีผู้เล่น สัตว์เลี้ยง หรือสัตว์ที่มีเจ้าของ
    private boolean valid(Entity e) {
        return e instanceof LivingEntity l && l instanceof Enemy && !l.isDead() && l.isValid() && !plugin.pets.isPet(l);
    }

    String command(Player p, Entity target) {
        Pet pet = plugin.pets.current(p.getUniqueId());
        if (pet == null) return "เรียกสัตว์ก่อน";
        if (!pet.mode.equals("AGGRESSIVE")) return "ใช้ได้ในโหมด aggressive (/pet mode aggressive)";
        if (!valid(target)) return "หันหน้าไปที่มอนสเตอร์ในระยะ 30 บล็อก";
        state(p.getUniqueId()).target = (LivingEntity) target;
        return null;
    }

    String setMode(Pet pet, String mode) {
        String value = mode.toUpperCase(Locale.ROOT);
        if (!MODES.contains(value)) return "โหมดมี passive, defensive, aggressive, follow";
        pet.mode = value;
        state(pet.owner).target = null;
        plugin.database.save(pet);
        return null;
    }

    double damage(Mob m, Pet pet) {
        var attribute = m.getAttribute(Attribute.ATTACK_DAMAGE);
        double base = attribute == null ? number("base-damage") : Math.clamp(attribute.getValue(), number("base-damage"), 10);
        double bonus = plugin.getConfig().getDouble("rarity." + pet.rarity + ".bonus");
        return base * (1 + bonus) + pet.stat(PetStat.DAMAGE) * number("damage-per-point");
    }

    void tick() {
        if (!enabled()) return;
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            UUID id = p.getUniqueId();
            Pet pet = plugin.pets.current(id);
            Mob m = plugin.pets.mob(id);
            State s = state(id);
            s.stamina = Math.min(100 + pet(pet, PetStat.STAMINA) * 2, s.stamina + 1.25);
            if (pet == null || m == null || s.target == null) continue;
            LivingEntity t = s.target;
            if (!valid(t) || t.getWorld() != m.getWorld() || m.getPassengers().contains(p)
                    || pet.mode.equals("PASSIVE") || pet.mode.equals("FOLLOW")
                    || t.getLocation().distanceSquared(p.getLocation()) > 24 * 24) {
                s.target = null;
                continue;
            }
            double distance = m.getLocation().distance(t.getLocation());
            double reach = 2 + (m.getWidth() + t.getWidth()) / 2;
            if (distance > reach) {
                double speed = 1.3 * plugin.progress.multiplier(pet, PetStat.SPEED);
                if (!m.getPathfinder().moveTo(t, speed))   // สัตว์บิน/ปลา ไม่มีเส้นทางเดิน
                    m.setVelocity(t.getLocation().toVector().subtract(m.getLocation().toVector()).normalize().multiply(0.45));
            }
            useSkill(p, m, pet, s, t, distance);
            long now = System.currentTimeMillis();
            if (distance <= reach && now >= s.nextAttack && t.isValid() && !t.isDead()) {
                double faster = 1 + pet.stat(PetStat.ATTACK_SPEED) * 0.01;
                s.nextAttack = now + (long) Math.max(400, number("attack-cooldown-ms") / faster);
                hit(p, m, pet, t, 1);
            }
        }
    }

    private static int pet(Pet pet, PetStat stat) { return pet == null ? 0 : pet.stat(stat); }

    // ดาเมจนับเป็นของเจ้าของ: ได้ EXP และปลั๊กอินป้องกันพื้นที่ยังทำงาน
    private void hit(Player owner, Mob m, Pet pet, LivingEntity target, double factor) {
        double amount = damage(m, pet) * factor;
        double chance = Math.min(0.6, 0.05 + pet.stat(PetStat.CRIT_CHANCE) * 0.002);
        if (ThreadLocalRandom.current().nextDouble() < chance) {
            amount *= 1.5 + pet.stat(PetStat.CRIT_DAMAGE) * 0.01;
            target.getWorld().spawnParticle(org.bukkit.Particle.CRIT, target.getLocation().add(0, 1, 0), 12);
        }
        m.swingMainHand();
        target.damage(amount, owner);
        if (target instanceof Mob enemy && !target.isDead()) enemy.setTarget(m);
    }

    private void useSkill(Player p, Mob m, Pet pet, State s, LivingEntity t, double distance) {
        var skills = PetSkill.of(pet.type);
        long now = System.currentTimeMillis();
        for (int i = 0; i < skills.size(); i++) {
            PetSkill skill = skills.get(i);
            if (pet.level < (i == 0 ? 5 : 15) || s.stamina < skill.stamina || now < s.ready.getOrDefault(skill, 0L)
                    || plugin.getConfig().getStringList("skills.disabled").contains(skill.name())) continue;
            boolean ranged = skill == PetSkill.FIREBALL || skill == PetSkill.SHADOW_STRIKE || skill == PetSkill.CHARGE;
            if (distance > (ranged ? 12 : 4)) continue;
            s.stamina -= skill.stamina;
            s.ready.put(skill, now + skill.cooldown * 1000L);
            double power = 1 + (pet.level / 20) * 0.15;   // แรงขึ้นทุก 20 เลเวล
            var at = t.getLocation().add(0, 1, 0);
            t.getWorld().spawnParticle(skill.particle, at, 15, 0.4, 0.4, 0.4);
            t.getWorld().playSound(at, skill.sound, 1f, 1f);
            switch (skill) {
                case BITE -> hit(p, m, pet, t, 1.6 * power);
                case HOWL -> p.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, 160, 0));
                case SPRINT -> p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 160, 1));
                case GUARD -> p.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, 120, 0));
                case CHARGE -> {
                    m.setVelocity(t.getLocation().toVector().subtract(m.getLocation().toVector()).normalize().multiply(1.1));
                    hit(p, m, pet, t, 1.4 * power);
                }
                case POISON_STING -> {
                    hit(p, m, pet, t, power);
                    t.addPotionEffect(new PotionEffect(PotionEffectType.POISON, 100, 0));
                }
                case AQUA_DASH -> {
                    hit(p, m, pet, t, 1.2 * power);
                    t.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 100, 1));
                }
                case FIREBALL -> {
                    hit(p, m, pet, t, 1.5 * power);
                    t.setFireTicks(80);
                }
                case SHADOW_STRIKE -> {
                    m.teleport(t.getLocation());
                    hit(p, m, pet, t, 1.8 * power);
                }
                case SMASH -> {
                    for (Entity near : t.getNearbyEntities(3, 2, 3))
                        if (valid(near)) hit(p, m, pet, (LivingEntity) near, power);
                    if (valid(t)) hit(p, m, pet, t, 1.3 * power);
                }
            }
            return;   // ใช้ทีละสกิล
        }
    }

    // ---------- เลือกเป้าหมาย และสัตว์โดนโจมตี ----------
    private void defend(UUID owner, Entity attacker) {
        Pet pet = plugin.pets.current(owner);
        if (pet == null || !valid(attacker)) return;
        if (pet.mode.equals("DEFENSIVE") || pet.mode.equals("AGGRESSIVE")) state(owner).target = (LivingEntity) attacker;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (!enabled()) {
            if (plugin.pets.isPet(e.getEntity())) e.setCancelled(true);
            return;
        }
        Entity attacker = e.getDamageSource().getCausingEntity();
        Entity victim = e.getEntity();
        if (plugin.pets.isPet(victim)) {
            // สัตว์เลี้ยงโดนได้จากม็อบเท่านั้น
            if (attacker == null || attacker instanceof Player || plugin.pets.isPet(attacker)) {
                e.setCancelled(true);
                return;
            }
            UUID owner = plugin.pets.ownerOf(victim);
            if (owner == null) return;
            Pet pet = plugin.pets.current(owner);
            double defense = pet.stat(PetStat.DEFENSE);
            e.setDamage(e.getDamage() * (1 - Math.min(0.75, defense / (defense + 100))));
            defend(owner, attacker);
        } else if (victim instanceof Player p && attacker != null) {
            defend(p.getUniqueId(), attacker);
        } else if (attacker instanceof Player p) {
            Pet pet = plugin.pets.current(p.getUniqueId());
            if (pet != null && pet.mode.equals("AGGRESSIVE") && valid(victim))
                state(p.getUniqueId()).target = (LivingEntity) victim;
        }
    }

    @EventHandler public void onDeath(EntityDeathEvent e) {
        UUID owner = plugin.pets.ownerOf(e.getEntity());
        if (owner == null) return;
        Pet pet = plugin.pets.current(owner);
        int rest = (int) number("rest-seconds");
        pet.reviveAt = System.currentTimeMillis() + rest * 1000L;
        plugin.pets.forget(owner);
        Player p = plugin.getServer().getPlayer(owner);
        if (p != null) p.sendMessage(pet.name + " หมดแรง ต้องพัก " + rest + " วินาที (ไม่หายไปไหน)");
    }
}
