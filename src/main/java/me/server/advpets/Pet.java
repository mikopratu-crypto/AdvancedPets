package me.server.advpets;

import java.util.UUID;

final class Pet {
    UUID id, owner;
    String type, name, rarity, snapshot = "";
    int level = 1, exp, points;
    final java.util.EnumMap<PetStat, Integer> stats = new java.util.EnumMap<>(PetStat.class);
    int stat(PetStat s) { return stats.getOrDefault(s, 0); }
    boolean favorite;
    String mode = "DEFENSIVE";
    long reviveAt;
    long created;
}
