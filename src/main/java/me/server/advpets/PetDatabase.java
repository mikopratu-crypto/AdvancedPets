package me.server.advpets;

import java.io.File;
import java.sql.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.logging.Level;

final class PetDatabase {
    private final AdvancedPets plugin;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Connection db;

    PetDatabase(AdvancedPets plugin) throws SQLException {
        this.plugin = plugin;
        plugin.getDataFolder().mkdirs();
        File file = new File(plugin.getDataFolder(), plugin.getConfig().getString("database.file", "pets.db"));
        db = DriverManager.getConnection("jdbc:sqlite:" + file.getAbsolutePath());
        try (Statement s = db.createStatement()) {
            s.execute("CREATE TABLE IF NOT EXISTS pets(id TEXT PRIMARY KEY, owner TEXT, type TEXT, name TEXT, rarity TEXT,"
                    + "snapshot TEXT, level INT, exp INT, favorite INT, created INTEGER)");
            // อัปเกรดฐานข้อมูลเดิมโดยไม่ลบสัตว์
            Set<String> columns = new HashSet<>();
            try (ResultSet q = s.executeQuery("PRAGMA table_info(pets)")) {
                while (q.next()) columns.add(q.getString("name"));
            }
            if (!columns.contains("points")) s.execute("ALTER TABLE pets ADD COLUMN points INT DEFAULT 0");
            if (!columns.contains("stats")) s.execute("ALTER TABLE pets ADD COLUMN stats TEXT DEFAULT ''");
            if (!columns.contains("mode")) s.execute("ALTER TABLE pets ADD COLUMN mode TEXT DEFAULT 'DEFENSIVE'");
        }
    }

    List<Pet> load() throws SQLException {
        List<Pet> out = new ArrayList<>();
        try (Statement s = db.createStatement(); ResultSet q = s.executeQuery("SELECT * FROM pets ORDER BY created")) {
            while (q.next()) {
                Pet p = new Pet();
                p.id = UUID.fromString(q.getString("id"));
                p.owner = UUID.fromString(q.getString("owner"));
                p.type = q.getString("type");
                p.name = q.getString("name");
                p.rarity = q.getString("rarity");
                p.snapshot = q.getString("snapshot");
                p.level = q.getInt("level");
                p.exp = q.getInt("exp");
                p.favorite = q.getInt("favorite") == 1;
                p.created = q.getLong("created");
                p.points = q.getInt("points");
                p.mode = q.getString("mode");
                String stats = q.getString("stats");
                if (stats != null) for (String part : stats.split(",")) {
                    String[] kv = part.split("=");
                    if (kv.length == 2) p.stats.put(PetStat.valueOf(kv[0]), Integer.parseInt(kv[1]));
                }
                out.add(p);
            }
        }
        return out;
    }

    void save(Pet p) {
        String stats = String.join(",", p.stats.entrySet().stream().map(e -> e.getKey() + "=" + e.getValue()).toList());
        execute("INSERT OR REPLACE INTO pets(id,owner,type,name,rarity,snapshot,level,exp,favorite,created,points,stats,mode)"
                + " VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?)", p.id.toString(), p.owner.toString(), p.type,
                p.name, p.rarity, p.snapshot, p.level, p.exp, p.favorite ? 1 : 0, p.created, p.points, stats, p.mode);
    }

    void delete(Pet p) { execute("DELETE FROM pets WHERE id=?", p.id.toString()); }

    private void execute(String sql, Object... args) {
        worker.execute(() -> {
            try (PreparedStatement st = db.prepareStatement(sql)) {
                for (int i = 0; i < args.length; i++) st.setObject(i + 1, args[i]);
                st.executeUpdate();
            } catch (SQLException e) {
                plugin.getLogger().log(Level.SEVERE, "Database error", e);
            }
        });
    }

    void close() {
        worker.shutdown();
        try {
            if (!worker.awaitTermination(10, TimeUnit.SECONDS)) plugin.getLogger().warning("Database ยังเขียนไม่เสร็จ");
            db.close();
        } catch (InterruptedException | SQLException e) {
            plugin.getLogger().log(Level.SEVERE, "Database close", e);
        }
    }
}
