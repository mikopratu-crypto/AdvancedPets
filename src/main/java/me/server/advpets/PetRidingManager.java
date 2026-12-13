package me.server.advpets;

import org.bukkit.Input;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

final class PetRidingManager implements Listener {
    private final AdvancedPets plugin;
    PetRidingManager(AdvancedPets plugin) { this.plugin = plugin; }

    /** คืน null เมื่อสำเร็จ หรือข้อความบอกสาเหตุ */
    String ride(Player p) {
        Mob m = plugin.pets.mob(p.getUniqueId());
        if (!plugin.getConfig().getBoolean("riding.enabled")) return "ปิดระบบขี่อยู่";
        if (m == null) return "เรียกสัตว์ก่อน";
        if (plugin.getConfig().getStringList("riding.blocked").contains(m.getType().name())) return "ชนิดนี้ขี่ไม่ได้";
        if (p.isInsideVehicle()) return "ลงจากพาหนะเดิมก่อน";
        if (p.getWorld() != m.getWorld() || p.getLocation().distanceSquared(m.getLocation()) > 36) m.teleport(p.getLocation());
        m.getPathfinder().stopPathfinding();
        if (!m.addPassenger(p)) return "ขี่สัตว์ตัวนี้ไม่ได้";
        p.sendActionBar(net.kyori.adventure.text.Component.text("กดเดินเพื่อไป กระโดดเพื่อขึ้น ย่อเพื่อลง"));
        return null;
    }

    private boolean listed(String key, Mob m) {
        return plugin.getConfig().getStringList("riding." + key).contains(m.getType().name());
    }
    private double value(String key, Mob m) {
        return plugin.getConfig().getDouble("riding.types." + m.getType().name() + "." + key,
                plugin.getConfig().getDouble("riding." + key));
    }

    void tick() {
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            Mob m = plugin.pets.mob(p.getUniqueId());
            if (m != null && m.getPassengers().contains(p)) move(p, m);
        }
    }

    private void move(Player p, Mob m) {
        Input in = p.getCurrentInput();
        float yaw = p.getLocation().getYaw();
        m.setRotation(yaw, 0);
        double rad = Math.toRadians(yaw);
        Vector forward = new Vector(-Math.sin(rad), 0, Math.cos(rad));
        Vector right = new Vector(-forward.getZ(), 0, forward.getX());
        int f = (in.isForward() ? 1 : 0) - (in.isBackward() ? 1 : 0);
        int s = (in.isRight() ? 1 : 0) - (in.isLeft() ? 1 : 0);
        Vector dir = forward.clone().multiply(f).add(right.multiply(s));
        if (dir.lengthSquared() > 0) dir.normalize();
        Pet pet = plugin.pets.current(p.getUniqueId());
        double speed = value("speed", m) * plugin.progress.multiplier(pet, PetStat.SPEED);
        double jump = value("jump", m) * plugin.progress.multiplier(pet, PetStat.JUMP);
        boolean fly = listed("flying", m);
        boolean swim = listed("swimming", m) && m.isInWater();

        if (fly || swim) {
            m.setGravity(false);
            Vector v = dir.multiply(speed);
            if (f > 0) v.setY(p.getLocation().getDirection().getY() * speed);
            if (in.isJump()) v.setY(speed);
            m.setVelocity(v);
        } else {
            m.setGravity(true);
            Vector v = dir.clone().multiply(speed);
            v.setY(m.getVelocity().getY());
            boolean wall = dir.lengthSquared() > 0 && !m.getLocation()
                    .add(dir.clone().multiply(m.getWidth() / 2 + 0.4)).getBlock().isPassable();
            if (in.isJump() && m.isOnGround()) v.setY(jump);
            else if (wall && m.getType().name().endsWith("SPIDER")) v.setY(0.3);   // ปีนกำแพง
            else if (wall && m.isOnGround()) v.setY(0.45);                          // ก้าวขึ้นบล็อก
            m.setVelocity(v);
        }
        m.setFallDistance(0);
        p.setFallDistance(0);
    }

    @EventHandler(ignoreCancelled = true)
    public void onMount(EntityMountEvent e) {
        Entity mount = e.getMount();
        if (plugin.pets.isPet(mount) && !mount.equals(plugin.pets.mob(e.getEntity().getUniqueId()))) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onDismount(EntityDismountEvent e) {
        if (!(e.getEntity() instanceof Player p) || !(e.getDismounted() instanceof Mob m) || !plugin.pets.isPet(m)) return;
        m.setGravity(true);
        m.setVelocity(new Vector());
        // ลงกลางอากาศจะได้ร่อนลงช้าๆ
        if (listed("flying", m)) p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 200, 0));
    }

    @EventHandler(ignoreCancelled = true)
    public void onFall(EntityDamageEvent e) {
        if (e.getCause() == EntityDamageEvent.DamageCause.FALL && e.getEntity().getVehicle() != null
                && plugin.pets.isPet(e.getEntity().getVehicle())) e.setCancelled(true);
    }
}
