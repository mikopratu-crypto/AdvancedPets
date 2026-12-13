package me.server.advpets;

import org.bukkit.Material;

enum PetStat {
    HEALTH("เลือด", Material.APPLE, true),
    SPEED("ความเร็ว", Material.SUGAR, true),
    JUMP("กระโดด", Material.RABBIT_FOOT, true),
    DAMAGE("โจมตี", Material.IRON_SWORD, true),
    DEFENSE("ป้องกัน", Material.SHIELD, true),
    STAMINA("สแตมินา", Material.BREAD, true),
    ATTACK_SPEED("ความเร็วโจมตี", Material.FEATHER, true),
    CRIT_CHANCE("โอกาสคริติคอล", Material.FLINT, true),
    CRIT_DAMAGE("ดาเมจคริติคอล", Material.BLAZE_POWDER, true);

    final String label;
    final Material icon;
    final boolean active;   // false = เปิดให้อัปในเฟส 4 เมื่อมีผลจริง

    PetStat(String label, Material icon, boolean active) {
        this.label = label;
        this.icon = icon;
        this.active = active;
    }
}
