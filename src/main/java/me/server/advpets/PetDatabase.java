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
                out.add(p);
            }
        }
        return out;
    }

    void save(Pet p) {
        execute("INSERT OR REPLACE INTO pets VALUES(?,?,?,?,?,?,?,?,?,?)", p.id.toString(), p.owner.toString(), p.type,
                p.name, p.rarity, p.snapshot, p.level, p.exp, p.favorite ? 1 : 0, p.created);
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
