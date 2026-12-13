package me.server.advpets;

import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import java.util.concurrent.ThreadLocalRandom;

final class PetListener implements Listener {
    private final AdvancedPets plugin;
    PetListener(AdvancedPets plugin) { this.plugin = plugin; }

    // ---------- capture ----------
    // HIGH + ignoreCancelled: ปลั๊กอินป้องกันพื้นที่ยกเลิกก่อนได้
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onUse(PlayerInteractEntityEvent e) {
        Entity target = e.getRightClicked();
        Player p = e.getPlayer();
        if (plugin.pets.isPet(target)) {
            e.setCancelled(true);
            // คลิกขวาสัตว์ของตัวเองเพื่อขี่
            if (e.getHand() == org.bukkit.inventory.EquipmentSlot.HAND && !p.isSneaking()
                    && target.equals(plugin.pets.mob(p.getUniqueId()))) {
                String problem = plugin.riding.ride(p);
                if (problem != null) p.sendMessage(problem);
            }
            return;
        }
        ItemStack item = p.getInventory().getItem(e.getHand());
        String tier = plugin.tierOf(item);
        if (tier == null) return;
        e.setCancelled(true);
        String error = check(p, target);
        if (error != null) { p.sendMessage(error); return; }
        Mob mob = (Mob) target;
        var snapshot = mob.createSnapshot();
        if (snapshot == null) { p.sendMessage("Entity นี้บันทึกไม่ได้ จึงไม่รองรับ"); return; }
        String data = snapshot.getAsString();
        var config = plugin.getConfig();
        String rarity = plugin.pets.rollRarity();
        double chance = config.getDouble("capture.entity-rates." + mob.getType().name(),
                config.getDouble("capture.default-success-rate", 100))
                * config.getDouble("crystals." + tier + ".bonus", 1)
                * config.getDouble("rarity." + rarity + ".catch", 1);
        plugin.useCrystal(item);
        if (ThreadLocalRandom.current().nextDouble(100) >= chance) {
            p.sendMessage("จับไม่สำเร็จ");
            return;
        }
        mob.remove();
        plugin.pets.create(p.getUniqueId(), mob.getType(), rarity, data);
        p.sendMessage("จับ " + mob.getType().name() + " สำเร็จ (" + rarity + ") พิมพ์ /pet");
    }

    private String check(Player p, Entity target) {
        var config = plugin.getConfig();
        if (!p.hasPermission("advancedpets.use") || !config.getBoolean("capture.enabled")) return "ใช้การจับไม่ได้";
        if (!(target instanceof Mob mob)) return "สิ่งนี้จับเป็นสัตว์เลี้ยงไม่ได้";
        if (config.getStringList("capture.blacklist").contains(mob.getType().name())) return "ชนิดนี้ไม่รองรับการจับ";
        boolean boss = mob instanceof Boss || mob instanceof Warden || mob instanceof ElderGuardian;
        if (boss && !config.getBoolean("capture.allow-bosses")) return "ห้ามจับบอส";
        if (mob instanceof Tameable t && t.isTamed() && !p.getUniqueId().equals(t.getOwnerUniqueId()))
            return "สัตว์ตัวนี้มีเจ้าของแล้ว";
        if (mob.isLeashed() || mob.isInsideVehicle() || !mob.getPassengers().isEmpty() || mob.isDead())
            return "ปลดเชือกและผู้ขี่ออกก่อน";
        if (config.getBoolean("capture.block-targeting-mobs") && mob.getTarget() != null) return "กำลังต่อสู้อยู่";
        if (plugin.pets.full(p.getUniqueId())) return "ที่เก็บสัตว์เต็มแล้ว";
        return null;
    }

    // ---------- สัตว์เลี้ยงต้องไม่ทำอันตรายหรือเปลี่ยนแปลงโลก ----------
    private boolean pet(Entity e) { return e != null && plugin.pets.isPet(e); }
    private void block(Cancellable event, Entity e) { if (pet(e)) event.setCancelled(true); }

    @EventHandler(ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        var source = e.getDamageSource();
        if (pet(source.getCausingEntity()) || pet(source.getDirectEntity())) e.setCancelled(true);
    }
    @EventHandler(ignoreCancelled = true)
    public void onTarget(EntityTargetEvent e) { if (pet(e.getEntity())) e.setCancelled(true); }
    @EventHandler(ignoreCancelled = true)
    public void onPrime(ExplosionPrimeEvent e) { block(e, e.getEntity()); }
    @EventHandler(ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent e) { block(e, e.getEntity()); }
    @EventHandler(ignoreCancelled = true)
    public void onLaunch(ProjectileLaunchEvent e) {
        if (e.getEntity().getShooter() instanceof Entity shooter) block(e, shooter);
    }
    @EventHandler(ignoreCancelled = true)
    public void onChange(EntityChangeBlockEvent e) { block(e, e.getEntity()); }
    @EventHandler(ignoreCancelled = true)
    public void onCombust(EntityCombustEvent e) { block(e, e.getEntity()); }
    @EventHandler(ignoreCancelled = true)
    public void onTransform(EntityTransformEvent e) { block(e, e.getEntity()); }
    @EventHandler(ignoreCancelled = true)
    public void onPortal(EntityPortalEvent e) { block(e, e.getEntity()); }
    @EventHandler(ignoreCancelled = true)
    public void onDrop(EntityDropItemEvent e) { block(e, e.getEntity()); }
    @EventHandler(ignoreCancelled = true)
    public void onLeash(PlayerLeashEntityEvent e) { block(e, e.getEntity()); }
    @EventHandler(ignoreCancelled = true)
    public void onSplit(SlimeSplitEvent e) { block(e, e.getEntity()); }
    @EventHandler public void onDeath(EntityDeathEvent e) {
        if (!pet(e.getEntity())) return;
        e.getDrops().clear();
        e.setDroppedExp(0);
    }
    @EventHandler public void onQuit(PlayerQuitEvent e) { plugin.pets.dismiss(e.getPlayer().getUniqueId()); }
}
