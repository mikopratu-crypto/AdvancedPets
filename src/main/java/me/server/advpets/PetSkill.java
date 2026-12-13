package me.server.advpets;

import org.bukkit.Particle;
import org.bukkit.Sound;
import java.util.List;

enum PetSkill {
    BITE("กัดแรง", 8, 20, Particle.CRIT, Sound.ENTITY_PLAYER_ATTACK_SWEEP),
    HOWL("เสียงคำราม (เจ้าของตีแรงขึ้น)", 45, 40, Particle.HEART, Sound.ENTITY_PLAYER_LEVELUP),
    CHARGE("พุ่งชน", 12, 30, Particle.CLOUD, Sound.ENTITY_IRON_GOLEM_ATTACK),
    SPRINT("เร่งฝีเท้า (เจ้าของวิ่งไว)", 45, 30, Particle.CLOUD, Sound.ENTITY_PLAYER_LEVELUP),
    POISON_STING("เหล็กไนพิษ", 15, 25, Particle.ITEM_SLIME, Sound.ENTITY_BEE_STING),
    AQUA_DASH("คลื่นน้ำ (ศัตรูช้าลง)", 15, 25, Particle.SPLASH, Sound.ENTITY_PLAYER_ATTACK_SWEEP),
    FIREBALL("ลูกไฟ", 10, 30, Particle.FLAME, Sound.ENTITY_BLAZE_SHOOT),
    SHADOW_STRIKE("วาร์ปโจมตี", 14, 35, Particle.PORTAL, Sound.ENTITY_ENDERMAN_TELEPORT),
    SMASH("ทุบพื้น (โจมตีหมู่)", 18, 40, Particle.EXPLOSION, Sound.ENTITY_IRON_GOLEM_ATTACK),
    GUARD("กำแพงป้องกัน (เจ้าของทนขึ้น)", 45, 40, Particle.HAPPY_VILLAGER, Sound.ENTITY_IRON_GOLEM_ATTACK);

    final String label;
    final int cooldown, stamina;   // cooldown เป็นวินาที
    final Particle particle;
    final Sound sound;

    PetSkill(String label, int cooldown, int stamina, Particle particle, Sound sound) {
        this.label = label;
        this.cooldown = cooldown;
        this.stamina = stamina;
        this.particle = particle;
        this.sound = sound;
    }

    // สกิลแรกปลดที่ Lv.5 สกิลที่สองปลดที่ Lv.15
    static List<PetSkill> of(String type) {
        return switch (type) {
            case "WOLF" -> List.of(BITE, HOWL);
            case "HORSE", "DONKEY", "MULE", "CAMEL", "PIG", "GOAT" -> List.of(CHARGE, SPRINT);
            case "CAT", "FOX", "OCELOT" -> List.of(BITE, SPRINT);
            case "BEE", "SPIDER", "CAVE_SPIDER" -> List.of(POISON_STING, BITE);
            case "DOLPHIN", "AXOLOTL", "TURTLE", "GUARDIAN", "ELDER_GUARDIAN", "DROWNED" -> List.of(AQUA_DASH, CHARGE);
            case "BLAZE", "GHAST", "WITHER", "MAGMA_CUBE" -> List.of(FIREBALL, GUARD);
            case "ENDERMAN", "PHANTOM", "VEX" -> List.of(SHADOW_STRIKE, BITE);
            case "IRON_GOLEM", "RAVAGER", "WARDEN", "HOGLIN" -> List.of(SMASH, GUARD);
            default -> List.of(BITE, GUARD);
        };
    }
}
