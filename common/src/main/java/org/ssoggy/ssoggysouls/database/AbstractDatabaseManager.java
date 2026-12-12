package org.ssoggy.ssoggysouls.database;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;

import javax.sql.DataSource;

import org.ssoggy.ssoggysouls.PluginContext;
import org.ssoggy.ssoggysouls.model.PlayerData;

/**
 * Contains all shared SQL logic for player data management, shared between
 * {@link MySQLManager} and {@link SQLiteManager}. Subclasses provide the
 * {@link DataSource} and override dialect-specific behavior such as
 * {@link #savePlayer(PlayerData)} and schema migration utilities.
 */
public abstract class AbstractDatabaseManager implements DatabaseManager {

    protected static final String COL_IS_DEAD = "is_dead";
    protected static final String SELECT_ALL =
            "SELECT uuid, username, lives, is_dead, first_join, last_death, last_seen, grace_until, deaths FROM ";
    protected static final String UPDATE = "UPDATE ";

    protected static final String BIGINT_NOT_NULL_DEFAULT_0 = "BIGINT NOT NULL DEFAULT 0";
    protected static final String INT_NOT_NULL_DEFAULT_0 = "INT NOT NULL DEFAULT 0";
    protected static final Set<String> ALLOWED_COLUMN_DEFINITIONS = Set.of(
            BIGINT_NOT_NULL_DEFAULT_0,
            INT_NOT_NULL_DEFAULT_0
    );

    protected final PluginContext plugin;
    protected final DeathStatusCache deathStatusCache = new DeathStatusCache();

    /** Resolved and validated table name; set during {@code initialize()}. */
    protected String tableName;

    protected AbstractDatabaseManager(PluginContext plugin) {
        this.plugin = plugin;
    }

    /** Returns the active JDBC {@link DataSource}. */
    protected abstract DataSource getDataSource();

    // -------------------------------------------------------------------------
    // Shared read operations
    // -------------------------------------------------------------------------

    @Override
    public PlayerData getPlayer(UUID uuid) {
        try {
            return getPlayerStrict(uuid);
        } catch (SQLException e) {
            plugin.getLogger().log(Level.WARNING, e, () -> "Failed to get player " + uuid);
            return null;
        }
    }

    @Override
    public PlayerData getPlayerStrict(UUID uuid) throws SQLException {
        if (uuid == null) return null;
        String sql = SELECT_ALL + tableName + " WHERE uuid = ?";
        try (Connection conn = getDataSource().getConnection();
                PreparedStatement ps = SqlSafety.prepareStatement(conn, sql)) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return mapResultSet(rs);
                }
            }
        }
        return null;
    }

    @Override
    public PlayerData getPlayerByName(String username) {
        String sql = SELECT_ALL + tableName + " WHERE LOWER(username) = LOWER(?)";
        try (Connection conn = getDataSource().getConnection();
                PreparedStatement ps = SqlSafety.prepareStatement(conn, sql)) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return mapResultSet(rs);
                }
            }
        } catch (SQLException e) {
            plugin.getLogger().log(Level.WARNING, e, () -> "Failed to get player by name: " + username);
        }
        return null;
    }

    @Override
    public Map<UUID, PlayerData> loadMultiple(Set<UUID> uuids) {
        Map<UUID, PlayerData> result = new HashMap<>();
        if (uuids == null || uuids.isEmpty()) return result;

        List<UUID> toFetchList = new ArrayList<>(uuids.size());
        for (UUID uuid : uuids) {
            if (uuid != null) {
                toFetchList.add(uuid);
            }
        }
        if (toFetchList.isEmpty()) {
            return result;
        }

        int batchSize = getBatchSize();
        try (Connection conn = getDataSource().getConnection()) {
            for (int start = 0; start < toFetchList.size(); start += batchSize) {
                int end = Math.min(start + batchSize, toFetchList.size());
                List<UUID> batch = toFetchList.subList(start, end);

                String placeholders = String.join(",",
                        java.util.Collections.nCopies(batch.size(), "?"));
                String sql = SELECT_ALL + tableName
                        + " WHERE uuid IN (" + placeholders + ")";

                try (PreparedStatement ps = SqlSafety.prepareStatement(conn, sql)) {
                    int i = 1;
                    for (UUID uuid : batch) {
                        ps.setString(i++, uuid.toString());
                    }
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            PlayerData pd = mapResultSet(rs);
                            result.put(pd.getUuid(), pd);
                            deathStatusCache.put(pd.getUuid(), pd.isDead());
                        }
                    }
                }
            }
        } catch (SQLException e) {
            plugin.getLogger().log(Level.WARNING, e, () -> "Failed to load players in batch");
        }
        return result;
    }

    @Override
    public boolean isPlayerDead(UUID uuid) {
        Boolean cached = deathStatusCache.get(uuid);
        if (cached != null) {
            return cached;
        }
        String sql = "SELECT is_dead FROM " + tableName + " WHERE uuid = ?";
        try (Connection conn = getDataSource().getConnection();
                PreparedStatement ps = SqlSafety.prepareStatement(conn, sql)) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    boolean isDead = rs.getBoolean(COL_IS_DEAD);
                    deathStatusCache.put(uuid, isDead);
                    return isDead;
                }
            }
        } catch (SQLException e) {
            plugin.getLogger().log(Level.WARNING, e, () -> "Failed to check death status for " + uuid);
        }
        return true;
    }

    @Override
    public java.util.Map<UUID, Boolean> arePlayersDead(Set<UUID> uuids) {
        Map<UUID, Boolean> result = new java.util.HashMap<>();
        if (uuids == null || uuids.isEmpty()) return result;

        java.util.Set<UUID> toFetch = new java.util.HashSet<>();
        for (UUID uuid : uuids) {
            Boolean cached = deathStatusCache.get(uuid);
            if (cached != null) {
                result.put(uuid, cached);
            } else {
                toFetch.add(uuid);
            }
        }

        if (toFetch.isEmpty()) {
            return result;
        }

        // Fail-safe dead default for missing records
        for (UUID uuid : toFetch) {
            result.put(uuid, true);
        }

        List<UUID> toFetchList = new ArrayList<>(toFetch);
        fetchDeathStatusBatch(toFetchList, result);
        return result;
    }

    /**
     * Fetches death status for a list of UUIDs from the database in batches.
     * Subclasses may override to use a different batch size limit.
     */
    protected void fetchDeathStatusBatch(List<UUID> toFetchList, Map<UUID, Boolean> result) {
        int batchSize = getBatchSize();
        try (Connection conn = getDataSource().getConnection()) {
            for (int start = 0; start < toFetchList.size(); start += batchSize) {
                int end = Math.min(start + batchSize, toFetchList.size());
                List<UUID> batch = toFetchList.subList(start, end);

                String placeholders = String.join(",",
                        java.util.Collections.nCopies(batch.size(), "?"));
                String sql = "SELECT uuid, is_dead FROM " + tableName
                        + " WHERE uuid IN (" + placeholders + ")";

                try (PreparedStatement ps = SqlSafety.prepareStatement(conn, sql)) {
                    int i = 1;
                    for (UUID uuid : batch) {
                        ps.setString(i++, uuid.toString());
                    }
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            UUID uuid = UUID.fromString(rs.getString("uuid"));
                            boolean isDead = rs.getBoolean(COL_IS_DEAD);
                            result.put(uuid, isDead);
                            deathStatusCache.put(uuid, isDead);
                        }
                    }
                }
            }
        } catch (SQLException e) {
            plugin.getLogger().log(Level.WARNING, e, () -> "Failed to bulk check death status");
        }
    }

    /** Maximum number of UUIDs per IN(...) batch. SQLite overrides this to 900. */
    protected int getBatchSize() {
        return 500;
    }

    @Override
    public List<PlayerData> getDeadPlayers() {
        String sql = SELECT_ALL + tableName + " WHERE is_dead = TRUE ORDER BY username";
        List<PlayerData> result = new ArrayList<>();
        try (Connection conn = getDataSource().getConnection();
                PreparedStatement ps = SqlSafety.prepareStatement(conn, sql);
                ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                result.add(mapResultSet(rs));
            }
        } catch (SQLException e) {
            plugin.getLogger().log(Level.WARNING, e, () -> "Failed to get dead players");
        }
        return result;
    }

    // -------------------------------------------------------------------------
    // Shared write operations
    // -------------------------------------------------------------------------

    @Override
    public boolean revivePlayer(UUID uuid, int livesToRestore) {
        String sql = UPDATE + tableName
                + " SET is_dead = FALSE, lives = ? WHERE uuid = ? AND is_dead = TRUE";
        try (Connection conn = getDataSource().getConnection();
                PreparedStatement ps = SqlSafety.prepareStatement(conn, sql)) {
            ps.setInt(1, livesToRestore);
            ps.setString(2, uuid.toString());
            int rows = ps.executeUpdate();
            if (rows > 0) {
                deathStatusCache.put(uuid, false);
            }
            if (plugin.isDebugMode()) {
                plugin.debug("Revived player " + uuid + " (rows affected: " + rows + ")");
            }
            return rows > 0;
        } catch (SQLException e) {
            plugin.getLogger().log(Level.WARNING, e, () -> "Failed to revive player " + uuid);
            return false;
        }
    }

    @Override
    public boolean setLives(UUID uuid, int lives) {
        String sql = UPDATE + tableName + " SET lives = ?, is_dead = ?, deaths = deaths + ? WHERE uuid = ?";
        try (Connection conn = getDataSource().getConnection();
                PreparedStatement ps = SqlSafety.prepareStatement(conn, sql)) {
            boolean dead = lives <= 0;
            ps.setInt(1, Math.max(0, lives));
            ps.setBoolean(2, dead);
            ps.setInt(3, dead ? 1 : 0); // setting lives to 0 (e.g. /psadmin kill) counts as a death
            ps.setString(4, uuid.toString());
            int rows = ps.executeUpdate();
            if (rows > 0) {
                deathStatusCache.put(uuid, dead);
            }
            return rows > 0;
        } catch (SQLException e) {
            plugin.getLogger().log(Level.WARNING, e, () -> "Failed to set lives for " + uuid);
            return false;
        }
    }

    @Override
    public void setFirstJoin(UUID uuid, long firstJoin) {
        String sql = UPDATE + tableName + " SET first_join = ? WHERE uuid = ?";
        try (Connection conn = getDataSource().getConnection();
                PreparedStatement ps = SqlSafety.prepareStatement(conn, sql)) {
            ps.setLong(1, firstJoin);
            ps.setString(2, uuid.toString());
            ps.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().log(Level.WARNING, e, () -> "Failed to set first_join for " + uuid);
        }
    }

    @Override
    public void setLastSeen(UUID uuid, long lastSeen) {
        String sql = UPDATE + tableName + " SET last_seen = ? WHERE uuid = ?";
        try (Connection conn = getDataSource().getConnection();
                PreparedStatement ps = SqlSafety.prepareStatement(conn, sql)) {
            ps.setLong(1, lastSeen);
            ps.setString(2, uuid.toString());
            ps.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().log(Level.WARNING, e, () -> "Failed to set last_seen for " + uuid);
        }
    }

    @Override
    public void setGraceUntil(UUID uuid, long graceUntil) {
        String sql = UPDATE + tableName + " SET grace_until = ? WHERE uuid = ?";
        try (Connection conn = getDataSource().getConnection();
                PreparedStatement ps = SqlSafety.prepareStatement(conn, sql)) {
            ps.setLong(1, graceUntil);
            ps.setString(2, uuid.toString());
            ps.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().log(Level.WARNING, e, () -> "Failed to set grace_until for " + uuid);
        }
    }

    @Override
    public void setUsername(UUID uuid, String username) {
        String sql = UPDATE + tableName + " SET username = ? WHERE uuid = ?";
        try (Connection conn = getDataSource().getConnection();
                PreparedStatement ps = SqlSafety.prepareStatement(conn, sql)) {
            ps.setString(1, username);
            ps.setString(2, uuid.toString());
            ps.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().log(Level.WARNING, e, () -> "Failed to set username for " + uuid);
        }
    }

    @Override
    public boolean incrementLives(UUID uuid, int maxLives) {
        // Single conditional UPDATE so concurrent uses can neither lose an increment
        // nor push lives past the cap.
        String sql = UPDATE + tableName
                + " SET lives = lives + 1 WHERE uuid = ? AND is_dead = FALSE AND (? <= 0 OR lives < ?)";
        try (Connection conn = getDataSource().getConnection();
                PreparedStatement ps = SqlSafety.prepareStatement(conn, sql)) {
            ps.setString(1, uuid.toString());
            ps.setInt(2, maxLives);
            ps.setInt(3, maxLives);
            return ps.executeUpdate() > 0;
        } catch (SQLException e) {
            plugin.getLogger().log(Level.WARNING, e, () -> "Failed to increment lives for " + uuid);
            return false;
        }
    }

    @Override
    public int decrementLifeIfAlive(UUID uuid, long deathTimeMs) {
        // Single conditional UPDATE. In SET, column references use the pre-update row
        // values in both SQLite and MySQL, so is_dead is computed from the old lives count.
        String sql = UPDATE + tableName
                + " SET lives = MAX(lives - 1, 0), is_dead = (lives - 1 <= 0), last_death = ?, deaths = deaths + 1"
                + " WHERE uuid = ? AND is_dead = FALSE";
        try (Connection conn = getDataSource().getConnection();
                PreparedStatement ps = SqlSafety.prepareStatement(conn, sql)) {
            ps.setLong(1, deathTimeMs);
            ps.setString(2, uuid.toString());
            if (ps.executeUpdate() == 0) {
                return -1; // no row, or already dead/revived concurrently
            }
        } catch (SQLException e) {
            plugin.getLogger().log(Level.WARNING, e, () -> "Failed to decrement life for " + uuid);
            return -1;
        }
        String select = "SELECT lives FROM " + tableName + " WHERE uuid = ?";
        try (Connection conn = getDataSource().getConnection();
                PreparedStatement ps = SqlSafety.prepareStatement(conn, select)) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    int lives = rs.getInt(1);
                    deathStatusCache.put(uuid, lives <= 0);
                    return lives;
                }
            }
        } catch (SQLException e) {
            plugin.getLogger().log(Level.WARNING, e, () -> "Failed to read lives after decrement for " + uuid);
        }
        return -1;
    }

    @Override
    public void invalidateDeathStatusCache(UUID uuid) {
        deathStatusCache.remove(uuid);
    }

    // -------------------------------------------------------------------------
    // Shared plugin version metadata
    // -------------------------------------------------------------------------

    @Override
    public String getPluginVersion(String key) {
        String metaTable = "ssoggysouls_meta";
        try (Connection conn = getDataSource().getConnection()) {
            createMetadataTableIfNeeded(conn, metaTable);
            String sql = "SELECT version FROM " + metaTable + " WHERE key_ = ?";
            try (PreparedStatement ps = SqlSafety.prepareStatement(conn, sql)) {
                ps.setString(1, key);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return rs.getString("version");
                    }
                }
            }
        } catch (SQLException e) {
            plugin.getLogger().log(Level.WARNING, e,
                    () -> "Failed to get plugin version from database for key: " + key);
        }
        return null;
    }

    /**
     * Creates the metadata table if it does not already exist.
     * Subclasses provide the CREATE TABLE body via
     * {@link #metadataTableDdl(String)}.
     */
    protected void createMetadataTableIfNeeded(Connection conn, String metaTable) throws SQLException {
        SqlSafety.requireIdentifier(metaTable, "metadata table name");
        String createTableSql = metadataTableDdl(metaTable);
        try (PreparedStatement ps = SqlSafety.prepareStatement(conn, createTableSql)) {
            ps.execute();
        }
    }

    /** Returns the dialect-specific CREATE TABLE DDL for the metadata table. */
    protected abstract String metadataTableDdl(String metaTable);

    // -------------------------------------------------------------------------
    // Shared helpers
    // -------------------------------------------------------------------------

    protected void createTable() throws SQLException {
        String safeTableName = SqlSafety.requireIdentifier(tableName, "table name");
        String sql = getCreateTableSql(safeTableName);

        try (Connection conn = getDataSource().getConnection();
                PreparedStatement ps = SqlSafety.prepareStatement(conn, sql)) {
            ps.executeUpdate();
            ensureLastSeenColumn(conn);
            ensureGraceUntilColumn(conn);
            ensureDeathsColumn(conn);
            ensureUsernameIndex(conn, safeTableName);
            plugin.debug("Table '" + tableName + "' verified/created.");
        }
    }

    /**
     * Indexes the username column so name lookups (/pstatus <name>, /revive <name>, admin
     * commands) don't full-scan the players table. Best-effort: "already exists" errors
     * (e.g. MySQL lacks CREATE INDEX IF NOT EXISTS) are ignored.
     */
    private void ensureUsernameIndex(Connection conn, String safeTableName) {
        String indexSql = "CREATE INDEX IF NOT EXISTS idx_" + safeTableName + "_username ON " + safeTableName + "(username)";
        try (PreparedStatement ps = SqlSafety.prepareStatement(conn, indexSql)) {
            ps.executeUpdate();
        } catch (SQLException e) {
            if (e.getMessage() == null || !e.getMessage().toLowerCase().contains("already exists")) {
                plugin.debug("Could not create username index (continuing without it): " + e.getMessage());
            }
        }
    }

    protected String getCreateTableSql(String safeTableName) {
        throw new UnsupportedOperationException("Table creation SQL not implemented");
    }

    private void ensureLastSeenColumn(Connection conn) {
        ensureColumn(conn, "last_seen", BIGINT_NOT_NULL_DEFAULT_0);
    }

    private void ensureGraceUntilColumn(Connection conn) {
        ensureColumn(conn, "grace_until", BIGINT_NOT_NULL_DEFAULT_0);
    }

    private void ensureDeathsColumn(Connection conn) {
        ensureColumn(conn, "deaths", INT_NOT_NULL_DEFAULT_0);
    }

    protected void ensureColumn(Connection conn, String columnName, String definition) {
        String safeColumnName = SqlSafety.requireIdentifier(columnName, "column name");
        if (definition == null) {
            throw new IllegalArgumentException("Column definition cannot be null");
        }
        String normalizedDefinition = definition.trim().replaceAll("\s+", " ").toUpperCase();
        if (!ALLOWED_COLUMN_DEFINITIONS.contains(normalizedDefinition)) {
            throw new IllegalArgumentException("Column definition is not in allowed whitelist: " + normalizedDefinition);
        }

        String sql = "ALTER TABLE " + tableName + " ADD COLUMN " + safeColumnName + " " + normalizedDefinition;
        try (PreparedStatement ps = SqlSafety.prepareStatement(conn, sql)) {
            ps.executeUpdate();
            plugin.debug("Added " + columnName + " column to '" + tableName + "'.");
        } catch (SQLException e) {
            if (!isDuplicateColumnException(e)) {
                plugin.getLogger().log(Level.WARNING, e, () -> "Failed to ensure " + columnName + " column");
            }
        }
    }

    protected boolean isDuplicateColumnException(SQLException e) {
        return false;
    }

    protected PlayerData mapResultSet(ResultSet rs) throws SQLException {
        return new PlayerData(
                UUID.fromString(rs.getString("uuid")),
                rs.getString("username"),
                rs.getInt("lives"),
                rs.getBoolean(COL_IS_DEAD),
                rs.getLong("first_join"),
                rs.getLong("last_death"),
                rs.getLong("last_seen"),
                rs.getLong("grace_until"),
                rs.getInt("deaths"));
    }
}
