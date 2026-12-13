package me.server.advpets;

import java.util.UUID;

final class Pet {
    UUID id, owner;
    String type, name, rarity, snapshot = "";
    int level = 1, exp;
    boolean favorite;
    long created;
}
