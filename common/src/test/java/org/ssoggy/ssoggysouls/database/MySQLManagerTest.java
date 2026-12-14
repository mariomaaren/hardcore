package org.ssoggy.ssoggysouls.database;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.ssoggy.ssoggysouls.PluginContext;
import org.ssoggy.ssoggysouls.model.PlayerData;

import java.io.PrintWriter;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Tests for MySQLManager.
 * <p>
 * Uses manual test doubles for JDK module classes (DataSource, Connection, etc.)
 * since Mockito's inline mock maker cannot instrument classes from the java.sql
 * module on Java 21+ without explicit --add-opens / javaagent configuration.
 * Only the PluginContext interface (our own code) is mocked via Mockito.
 */
class MySQLManagerTest {

    private PreparedStatement preparedStatement;
    private ResultSet resultSet;
    private MySQLManager mySQLManager;
    private final UUID testUuid = UUID.randomUUID();

    private static final String TEST_USER = "TestUser";
    private static final String COL_USERNAME = "username";
    private static final String COL_LIVES = "lives";
    private static final String COL_IS_DEAD = "is_dead";
    private static final String MOCK_DB_ERROR = "Mock DB Error";

    @BeforeEach
    void setup() throws Exception {
        // Use Mockito only for our own interfaces (PluginContext)
        PluginContext plugin = mock(PluginContext.class);

        // Use a real anonymous logger
        Logger logger = Logger.getAnonymousLogger();
        logger.setLevel(java.util.logging.Level.OFF);
        when(plugin.getLogger()).thenReturn(logger);

        // Use Mockito for JDBC interfaces via mock() calls instead of @Mock annotations
        // This avoids the MockitoExtension's field injection which triggers module checks
        Connection connection = mock(Connection.class);
        preparedStatement = mock(PreparedStatement.class);
        Statement statement = mock(Statement.class);
        resultSet = mock(ResultSet.class);

        when(connection.prepareStatement(anyString())).thenReturn(preparedStatement);
        when(connection.createStatement()).thenReturn(statement);

        // Create a simple DataSource wrapper that returns our mocked connection
        javax.sql.DataSource dataSource = new SimpleTestDataSource(connection);

        mySQLManager = new MySQLManager(plugin, dataSource, "hardcore_players");
    }

    /**
     * Simple DataSource implementation for tests that always returns the provided Connection.
     * This avoids needing to mock DataSource (which is in the java.sql module).
     */
    private static class SimpleTestDataSource implements javax.sql.DataSource {
        private final Connection connection;

        SimpleTestDataSource(Connection connection) {
            this.connection = connection;
        }

        @Override public Connection getConnection() { return connection; }
        @Override public Connection getConnection(String username, String password) { return connection; }
        @Override public PrintWriter getLogWriter() { return null; }
        @Override public void setLogWriter(PrintWriter out) { throw new UnsupportedOperationException("Not implemented"); }
        @Override public void setLoginTimeout(int seconds) { throw new UnsupportedOperationException("Not implemented"); }
        @Override public int getLoginTimeout() { return 0; }
        @Override public Logger getParentLogger() { return Logger.getAnonymousLogger(); }
        @Override public <T> T unwrap(Class<T> iface) { return null; }
        @Override public boolean isWrapperFor(Class<?> iface) { return false; }
    }

    @Test
    void testClampPort() {
        Logger logger = Logger.getAnonymousLogger();
        org.junit.jupiter.api.Assertions.assertEquals(3306, MySQLManager.clampPort(70000, logger));
        org.junit.jupiter.api.Assertions.assertEquals(3306, MySQLManager.clampPort(0, logger));
        org.junit.jupiter.api.Assertions.assertEquals(3306, MySQLManager.clampPort(-5, logger));
        org.junit.jupiter.api.Assertions.assertEquals(3307, MySQLManager.clampPort(3307, logger));
        org.junit.jupiter.api.Assertions.assertEquals(65535, MySQLManager.clampPort(65535, logger));
    }

    @Test
    void testClampPoolSize() {
        Logger logger = Logger.getAnonymousLogger();
        org.junit.jupiter.api.Assertions.assertEquals(1, MySQLManager.clampPoolSize(0, logger));
        org.junit.jupiter.api.Assertions.assertEquals(1, MySQLManager.clampPoolSize(-3, logger));
        org.junit.jupiter.api.Assertions.assertEquals(8, MySQLManager.clampPoolSize(8, logger));
    }

    @Test
    void testGetPlayerFound() throws SQLException {
        when(preparedStatement.executeQuery()).thenReturn(resultSet);
        when(resultSet.next()).thenReturn(true);

        when(resultSet.getString("uuid")).thenReturn(testUuid.toString());
        when(resultSet.getString(COL_USERNAME)).thenReturn(TEST_USER);
        when(resultSet.getInt(COL_LIVES)).thenReturn(3);
        when(resultSet.getBoolean(COL_IS_DEAD)).thenReturn(false);
        when(resultSet.getLong("first_join")).thenReturn(1000L);
        when(resultSet.getLong("last_death")).thenReturn(2000L);
        when(resultSet.getLong("last_seen")).thenReturn(3000L);
        when(resultSet.getLong("grace_until")).thenReturn(4000L);

        PlayerData data = mySQLManager.getPlayer(testUuid);

        assertNotNull(data);
        assertEquals(testUuid, data.getUuid());
        assertEquals(TEST_USER, data.getUsername());
        assertEquals(3, data.getLives());
        assertFalse(data.isDead());
        assertEquals(1000L, data.getFirstJoin());
        assertEquals(2000L, data.getLastDeath());
        assertEquals(3000L, data.getLastSeen());
        assertEquals(4000L, data.getGraceUntil());

        verify(preparedStatement).setString(1, testUuid.toString());
    }

    @Test
    void testGetPlayerNotFound() throws SQLException {
        when(preparedStatement.executeQuery()).thenReturn(resultSet);
        when(resultSet.next()).thenReturn(false);

        PlayerData data = mySQLManager.getPlayer(testUuid);

        assertNull(data);
        verify(preparedStatement).setString(1, testUuid.toString());
    }

    @Test
    void testSavePlayer() throws SQLException {
        PlayerData data = new PlayerData(testUuid, TEST_USER, 3, false, 1000L, 2000L, 3000L, 4000L);

        mySQLManager.savePlayer(data);

        verify(preparedStatement).setString(1, testUuid.toString());
        verify(preparedStatement).setString(2, TEST_USER);
        verify(preparedStatement).setInt(3, 3);
        verify(preparedStatement).setBoolean(4, false);
        verify(preparedStatement).setLong(5, 1000L);
        verify(preparedStatement).setLong(6, 2000L);
        verify(preparedStatement).setLong(7, 3000L);
        verify(preparedStatement).setLong(8, 4000L);
        verify(preparedStatement).executeUpdate();
    }

    @Test
    void testIsPlayerDeadCacheMiss() throws SQLException {
        when(preparedStatement.executeQuery()).thenReturn(resultSet);
        when(resultSet.next()).thenReturn(true);
        when(resultSet.getBoolean(COL_IS_DEAD)).thenReturn(true);

        boolean isDead = mySQLManager.isPlayerDead(testUuid);

        assertTrue(isDead);
        verify(preparedStatement).setString(1, testUuid.toString());
        verify(preparedStatement).executeQuery();
    }

    @Test
    void testIsPlayerDeadCacheHit() throws SQLException {
        // First call to populate cache
        when(preparedStatement.executeQuery()).thenReturn(resultSet);
        when(resultSet.next()).thenReturn(true);
        when(resultSet.getBoolean(COL_IS_DEAD)).thenReturn(true);

        assertTrue(mySQLManager.isPlayerDead(testUuid));

        // Reset mock
        reset(preparedStatement);

        // Second call should use cache
        assertTrue(mySQLManager.isPlayerDead(testUuid));
        verify(preparedStatement, never()).executeQuery();
    }

    @Test
    void testRevivePlayerSuccess() throws SQLException {
        when(preparedStatement.executeUpdate()).thenReturn(1);

        boolean result = mySQLManager.revivePlayer(testUuid, 3);

        assertTrue(result);
        verify(preparedStatement).setInt(1, 3);
        verify(preparedStatement).setString(2, testUuid.toString());
    }

    @Test
    void testRevivePlayerFailure() throws SQLException {
        when(preparedStatement.executeUpdate()).thenReturn(0);

        boolean result = mySQLManager.revivePlayer(testUuid, 3);

        assertFalse(result);
        verify(preparedStatement).setInt(1, 3);
        verify(preparedStatement).setString(2, testUuid.toString());
    }

    @Test
    void testGetPlayerByNameFound() throws SQLException {
        when(preparedStatement.executeQuery()).thenReturn(resultSet);
        when(resultSet.next()).thenReturn(true);

        when(resultSet.getString("uuid")).thenReturn(testUuid.toString());
        when(resultSet.getString(COL_USERNAME)).thenReturn(TEST_USER);
        when(resultSet.getInt(COL_LIVES)).thenReturn(3);
        when(resultSet.getBoolean(COL_IS_DEAD)).thenReturn(false);
        when(resultSet.getLong("first_join")).thenReturn(1000L);
        when(resultSet.getLong("last_death")).thenReturn(2000L);
        when(resultSet.getLong("last_seen")).thenReturn(3000L);
        when(resultSet.getLong("grace_until")).thenReturn(4000L);

        PlayerData data = mySQLManager.getPlayerByName(TEST_USER);

        assertNotNull(data);
        assertEquals(TEST_USER, data.getUsername());
        verify(preparedStatement).setString(1, TEST_USER);
    }

    @Test
    void testGetPlayerByNameNotFound() throws SQLException {
        when(preparedStatement.executeQuery()).thenReturn(resultSet);
        when(resultSet.next()).thenReturn(false);

        PlayerData data = mySQLManager.getPlayerByName("UnknownUser");

        assertNull(data);
        verify(preparedStatement).setString(1, "UnknownUser");
    }

    @Test
    void testSetLives() throws SQLException {
        mySQLManager.setLives(testUuid, 5);

        verify(preparedStatement).setInt(1, 5);
        verify(preparedStatement).setBoolean(2, false);
        verify(preparedStatement).setInt(3, 0); // not dead: no death counted
        verify(preparedStatement).setString(4, testUuid.toString());
        verify(preparedStatement).executeUpdate();
    }

    @Test
    void testSetLivesDead() throws SQLException {
        mySQLManager.setLives(testUuid, 0);

        verify(preparedStatement).setInt(1, 0);
        verify(preparedStatement).setBoolean(2, true);
        verify(preparedStatement).setInt(3, 1); // dead: death counted
        verify(preparedStatement).setString(4, testUuid.toString());
        verify(preparedStatement).executeUpdate();
    }

    @Test
    void testSetFirstJoin() throws SQLException {
        mySQLManager.setFirstJoin(testUuid, 12345L);

        verify(preparedStatement).setLong(1, 12345L);
        verify(preparedStatement).setString(2, testUuid.toString());
        verify(preparedStatement).executeUpdate();
    }

    @Test
    void testSetLastSeen() throws SQLException {
        mySQLManager.setLastSeen(testUuid, 54321L);

        verify(preparedStatement).setLong(1, 54321L);
        verify(preparedStatement).setString(2, testUuid.toString());
        verify(preparedStatement).executeUpdate();
    }

    @Test
    void testSetGraceUntil() throws SQLException {
        mySQLManager.setGraceUntil(testUuid, 99999L);

        verify(preparedStatement).setLong(1, 99999L);
        verify(preparedStatement).setString(2, testUuid.toString());
        verify(preparedStatement).executeUpdate();
    }

    @Test
    void testInvalidateDeathStatusCache() throws SQLException {
        // First make them dead to put them in cache
        when(preparedStatement.executeQuery()).thenReturn(resultSet);
        when(resultSet.next()).thenReturn(true);
        when(resultSet.getBoolean(COL_IS_DEAD)).thenReturn(true);

        mySQLManager.isPlayerDead(testUuid); // should cache

        // Invalidate
        mySQLManager.invalidateDeathStatusCache(testUuid);

        // Next check should query again
        mySQLManager.isPlayerDead(testUuid);

        verify(preparedStatement, times(2)).executeQuery();
    }

    @Test
    void testGetDeadPlayers() throws SQLException {
        when(preparedStatement.executeQuery()).thenReturn(resultSet);
        // Two rows
        when(resultSet.next()).thenReturn(true).thenReturn(true).thenReturn(false);

        when(resultSet.getString("uuid")).thenReturn(testUuid.toString()).thenReturn(UUID.randomUUID().toString());
        when(resultSet.getString(COL_USERNAME)).thenReturn("Dead1").thenReturn("Dead2");
        when(resultSet.getInt(COL_LIVES)).thenReturn(0);
        when(resultSet.getBoolean(COL_IS_DEAD)).thenReturn(true);

        java.util.List<PlayerData> deadPlayers = mySQLManager.getDeadPlayers();

        assertEquals(2, deadPlayers.size());
        assertEquals("Dead1", deadPlayers.get(0).getUsername());
        assertEquals("Dead2", deadPlayers.get(1).getUsername());
    }

    @Test
    void testGetPluginVersionFound() throws SQLException {
        when(preparedStatement.executeQuery()).thenReturn(resultSet);
        when(resultSet.next()).thenReturn(true);
        when(resultSet.getString("version")).thenReturn("1.0.0");

        String version = mySQLManager.getPluginVersion("main");

        assertEquals("1.0.0", version);
        verify(preparedStatement).setString(1, "main");
        // Verify metadata table was created
        verify(preparedStatement).execute();
    }

    @Test
    void testGetPluginVersionNotFound() throws SQLException {
        when(preparedStatement.executeQuery()).thenReturn(resultSet);
        when(resultSet.next()).thenReturn(false);

        String version = mySQLManager.getPluginVersion("main");

        assertNull(version);
        verify(preparedStatement).setString(1, "main");
    }

    @Test
    void testSavePluginVersion() throws SQLException {
        mySQLManager.savePluginVersion("main", "2.0.0");

        verify(preparedStatement).setString(1, "main");
        verify(preparedStatement).setString(2, "2.0.0");
        verify(preparedStatement).executeUpdate();
        // Verify metadata table was created
        verify(preparedStatement).execute();
    }

    @Test
    void testGetPlayerSQLException() throws SQLException {
        when(preparedStatement.executeQuery()).thenThrow(new SQLException(MOCK_DB_ERROR));

        PlayerData data = mySQLManager.getPlayer(testUuid);

        assertNull(data); // Graceful error handling: returns null instead of throwing
    }

    @Test
    void testSavePlayerSQLException() throws SQLException {
        PlayerData data = new PlayerData(testUuid, TEST_USER, 3, false, 1000L, 2000L, 3000L, 4000L);
        when(preparedStatement.executeUpdate()).thenThrow(new SQLException(MOCK_DB_ERROR));

        // Should not throw — error is logged and swallowed
        assertDoesNotThrow(() -> mySQLManager.savePlayer(data));
    }

    @Test
    void testIsPlayerDeadSQLException() throws SQLException {
        when(preparedStatement.executeQuery()).thenThrow(new SQLException(MOCK_DB_ERROR));

        boolean isDead = mySQLManager.isPlayerDead(testUuid);

        assertTrue(isDead); // Should default to true on error (fail-safe)
    }

    @Test
    void testGetPluginVersionSQLException() throws SQLException {
        when(preparedStatement.executeQuery()).thenThrow(new SQLException(MOCK_DB_ERROR));

        String version = mySQLManager.getPluginVersion("main");

        assertNull(version); // Graceful error handling: returns null
    }

    @Test
    void testArePlayersDeadEmptyInput() {
        java.util.Map<UUID, Boolean> result = mySQLManager.arePlayersDead(java.util.Collections.emptySet());
        assertTrue(result.isEmpty());

        // Passing null should be handled safely by the implementation without throwing exceptions
        result = mySQLManager.arePlayersDead(null);
        assertTrue(result.isEmpty());
    }

    @Test
    void testArePlayersDeadAllCached() throws SQLException {
        // Populate cache first
        when(preparedStatement.executeQuery()).thenReturn(resultSet);
        when(resultSet.next()).thenReturn(true);
        when(resultSet.getBoolean(COL_IS_DEAD)).thenReturn(true);

        mySQLManager.isPlayerDead(testUuid);
        reset(preparedStatement);

        // Now test arePlayersDead
        java.util.Set<UUID> uuids = new java.util.HashSet<>();
        uuids.add(testUuid);

        java.util.Map<UUID, Boolean> result = mySQLManager.arePlayersDead(uuids);

        assertEquals(1, result.size());
        assertTrue(result.get(testUuid));
        verify(preparedStatement, never()).executeQuery();
    }

    @Test
    void testArePlayersDeadMixedCacheAndDb() throws SQLException {
        UUID uuid2 = UUID.randomUUID();

        // Populate cache for testUuid
        when(preparedStatement.executeQuery()).thenReturn(resultSet);
        when(resultSet.next()).thenReturn(true);
        when(resultSet.getBoolean(COL_IS_DEAD)).thenReturn(true);

        mySQLManager.isPlayerDead(testUuid);
        reset(preparedStatement);

        // Mock DB fetch for uuid2
        when(preparedStatement.executeQuery()).thenReturn(resultSet);
        // Only one element to fetch
        when(resultSet.next()).thenReturn(true).thenReturn(false);
        when(resultSet.getString("uuid")).thenReturn(uuid2.toString());
        when(resultSet.getBoolean(COL_IS_DEAD)).thenReturn(false);

        java.util.Set<UUID> uuids = new java.util.HashSet<>();
        uuids.add(testUuid);
        uuids.add(uuid2);

        java.util.Map<UUID, Boolean> result = mySQLManager.arePlayersDead(uuids);

        assertEquals(2, result.size());
        assertTrue(result.get(testUuid));
        assertFalse(result.get(uuid2));

        verify(preparedStatement, times(1)).executeQuery();
    }

    @Test
    void testArePlayersDeadAllDb() throws SQLException {
        UUID uuid1 = UUID.randomUUID();
        UUID uuid2 = UUID.randomUUID();

        // Mock DB fetch for uuid1 and uuid2
        when(preparedStatement.executeQuery()).thenReturn(resultSet);
        when(resultSet.next()).thenReturn(true).thenReturn(true).thenReturn(false);
        when(resultSet.getString("uuid")).thenReturn(uuid1.toString()).thenReturn(uuid2.toString());
        when(resultSet.getBoolean(COL_IS_DEAD)).thenReturn(true).thenReturn(false);

        java.util.Set<UUID> uuids = new java.util.HashSet<>();
        uuids.add(uuid1);
        uuids.add(uuid2);

        java.util.Map<UUID, Boolean> result = mySQLManager.arePlayersDead(uuids);

        assertEquals(2, result.size());
        assertTrue(result.get(uuid1));
        assertFalse(result.get(uuid2));

        verify(preparedStatement, times(1)).executeQuery();
    }

    @Test
    void testArePlayersDeadDbError() throws SQLException {
        UUID uuid1 = UUID.randomUUID();

        // Mock DB fetch throwing exception
        when(preparedStatement.executeQuery()).thenThrow(new SQLException(MOCK_DB_ERROR));

        java.util.Set<UUID> uuids = new java.util.HashSet<>();
        uuids.add(uuid1);

        java.util.Map<UUID, Boolean> result = mySQLManager.arePlayersDead(uuids);

        assertEquals(1, result.size());
        assertTrue(result.get(uuid1)); // Fail-safe default is true
    }

    @Test
    void testLoadMultipleSuccess() throws SQLException {
        UUID uuid1 = UUID.randomUUID();
        UUID uuid2 = UUID.randomUUID();

        when(preparedStatement.executeQuery()).thenReturn(resultSet);
        when(resultSet.next()).thenReturn(true, true, false);
        when(resultSet.getString("uuid")).thenReturn(uuid1.toString(), uuid2.toString());
        when(resultSet.getString(COL_USERNAME)).thenReturn("PlayerOne", "PlayerTwo");
        when(resultSet.getInt(COL_LIVES)).thenReturn(3, 1);
        when(resultSet.getBoolean(COL_IS_DEAD)).thenReturn(false, true);
        when(resultSet.getLong("first_join")).thenReturn(100L, 200L);
        when(resultSet.getLong("last_death")).thenReturn(0L, 300L);
        when(resultSet.getLong("last_seen")).thenReturn(400L, 500L);
        when(resultSet.getLong("grace_until")).thenReturn(0L, 0L);

        java.util.Set<UUID> uuids = new java.util.HashSet<>();
        uuids.add(uuid1);
        uuids.add(uuid2);

        java.util.Map<UUID, PlayerData> result = mySQLManager.loadMultiple(uuids);

        assertEquals(2, result.size());
        assertEquals("PlayerOne", result.get(uuid1).getUsername());
        assertEquals("PlayerTwo", result.get(uuid2).getUsername());
        assertFalse(result.get(uuid1).isDead());
        assertTrue(result.get(uuid2).isDead());
    }

    @Test
    void testLoadMultipleEmptyAndNull() {
        assertTrue(mySQLManager.loadMultiple(null).isEmpty());
        assertTrue(mySQLManager.loadMultiple(java.util.Collections.emptySet()).isEmpty());
    }

    @Test
    void testLoadMultipleDbError() throws SQLException {
        UUID uuid1 = UUID.randomUUID();
        when(preparedStatement.executeQuery()).thenThrow(new SQLException(MOCK_DB_ERROR));

        java.util.Set<UUID> uuids = new java.util.HashSet<>();
        uuids.add(uuid1);

        java.util.Map<UUID, PlayerData> result = mySQLManager.loadMultiple(uuids);
        assertNotNull(result);
        assertTrue(result.isEmpty());
    }

    @Test
    void testInvalidTableNameInConstructorThrowsException() {
        PluginContext plugin = mock(PluginContext.class);
        assertThrows(IllegalArgumentException.class, () ->
                new MySQLManager(plugin, new SimpleTestDataSource(null), "invalid;table--"));
    }

    @Test
    void testInitializeSuccess() throws Exception {
        PluginContext plugin = mock(PluginContext.class);
        Logger logger = Logger.getAnonymousLogger();
        logger.setLevel(java.util.logging.Level.OFF);
        when(plugin.getLogger()).thenReturn(logger);

        when(plugin.getConfigString(eq("database.host"), anyString())).thenReturn("127.0.0.1");
        when(plugin.getConfigInt(eq("database.port"), anyInt())).thenReturn(3306);
        when(plugin.getConfigString(eq("database.name"), anyString())).thenReturn("test_db");
        when(plugin.getConfigString(eq("database.username"), anyString())).thenReturn("db_user");
        when(plugin.getConfigString(eq("database.password"), anyString())).thenReturn("secret_pass");
        when(plugin.getConfigInt(eq("database.pool-size"), anyInt())).thenReturn(5);
        when(plugin.getConfigString(eq("database.table-name"), anyString())).thenReturn("custom_table");
        when(plugin.getConfigString(eq("database.ssl-mode"), anyString())).thenReturn("DISABLED");
        when(plugin.getDefaultLives()).thenReturn(3);

        Connection connection = mock(Connection.class);
        PreparedStatement ps = mock(PreparedStatement.class);
        when(connection.prepareStatement(anyString())).thenReturn(ps);

        com.zaxxer.hikari.HikariDataSource mockHikari = mock(com.zaxxer.hikari.HikariDataSource.class);
        when(mockHikari.getConnection()).thenReturn(connection);

        MySQLManager manager = new MySQLManager(plugin) {
            @Override
            void createHikariDataSource(com.zaxxer.hikari.HikariConfig config) {
                try {
                    java.lang.reflect.Field field = MySQLManager.class.getDeclaredField("hikariDataSource");
                    field.setAccessible(true);
                    field.set(this, mockHikari);
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            }
        };

        assertDoesNotThrow(() -> manager.initialize());
        assertEquals("custom_table", manager.tableName);
        verify(ps, atLeastOnce()).executeUpdate();
    }

    @Test
    void testInitializeEmptyPassword() {
        PluginContext plugin = mock(PluginContext.class);
        Logger logger = Logger.getAnonymousLogger();
        logger.setLevel(java.util.logging.Level.OFF);
        when(plugin.getLogger()).thenReturn(logger);

        when(plugin.getConfigString(eq("database.host"), anyString())).thenReturn("localhost");
        when(plugin.getConfigInt(eq("database.port"), anyInt())).thenReturn(3306);
        when(plugin.getConfigString(eq("database.name"), anyString())).thenReturn("minecraft");
        when(plugin.getConfigString(eq("database.username"), anyString())).thenReturn("minecraft");
        when(plugin.getConfigString(eq("database.password"), anyString())).thenReturn("");

        MySQLManager manager = new MySQLManager(plugin);

        DatabaseInitializationException ex = assertThrows(DatabaseInitializationException.class, manager::initialize);
        assertTrue(ex.getMessage().contains("password is empty"));
    }

    @Test
    void testInitializeInvalidTableName() {
        PluginContext plugin = mock(PluginContext.class);
        Logger logger = Logger.getAnonymousLogger();
        logger.setLevel(java.util.logging.Level.OFF);
        when(plugin.getLogger()).thenReturn(logger);

        when(plugin.getConfigString(eq("database.host"), anyString())).thenReturn("localhost");
        when(plugin.getConfigInt(eq("database.port"), anyInt())).thenReturn(3306);
        when(plugin.getConfigString(eq("database.name"), anyString())).thenReturn("minecraft");
        when(plugin.getConfigString(eq("database.username"), anyString())).thenReturn("minecraft");
        when(plugin.getConfigString(eq("database.password"), anyString())).thenReturn("password123");
        when(plugin.getConfigInt(eq("database.pool-size"), anyInt())).thenReturn(5);
        when(plugin.getConfigString(eq("database.table-name"), anyString())).thenReturn("invalid_table; DROP TABLE users;");
        when(plugin.getConfigString(eq("database.ssl-mode"), anyString())).thenReturn("VERIFY_IDENTITY");

        MySQLManager manager = new MySQLManager(plugin);

        DatabaseInitializationException ex = assertThrows(DatabaseInitializationException.class, manager::initialize);
        assertTrue(ex.getMessage().contains("Invalid database.table-name"));
    }

    @Test
    void testInitializeInvalidJdbcParamHost() {
        PluginContext plugin = mock(PluginContext.class);
        Logger logger = Logger.getAnonymousLogger();
        logger.setLevel(java.util.logging.Level.OFF);
        when(plugin.getLogger()).thenReturn(logger);

        when(plugin.getConfigString(eq("database.host"), anyString())).thenReturn("invalid_host; injection");

        MySQLManager manager = new MySQLManager(plugin);

        DatabaseInitializationException ex = assertThrows(DatabaseInitializationException.class, manager::initialize);
        assertTrue(ex.getMessage().contains("MySQL initialization failed"));
    }

    @Test
    void testCreateHikariDataSourceConnectionError() {
        PluginContext plugin = mock(PluginContext.class);
        Logger logger = Logger.getAnonymousLogger();
        logger.setLevel(java.util.logging.Level.OFF);
        when(plugin.getLogger()).thenReturn(logger);

        when(plugin.getConfigString(eq("database.host"), anyString())).thenReturn("localhost");
        when(plugin.getConfigInt(eq("database.port"), anyInt())).thenReturn(3306);
        when(plugin.getConfigString(eq("database.name"), anyString())).thenReturn("minecraft");
        when(plugin.getConfigString(eq("database.username"), anyString())).thenReturn("minecraft");
        when(plugin.getConfigString(eq("database.password"), anyString())).thenReturn("password123");
        when(plugin.getConfigInt(eq("database.pool-size"), anyInt())).thenReturn(5);
        when(plugin.getConfigString(eq("database.table-name"), anyString())).thenReturn("valid_table");
        when(plugin.getConfigString(eq("database.ssl-mode"), anyString())).thenReturn("VERIFY_IDENTITY");

        MySQLManager manager = new MySQLManager(plugin) {
            @Override
            void createHikariDataSource(com.zaxxer.hikari.HikariConfig config) throws DatabaseInitializationException {
                super.createHikariDataSource(config);
            }
        };

        DatabaseInitializationException ex = assertThrows(DatabaseInitializationException.class, manager::initialize);
        assertTrue(ex.getMessage().contains("Could not connect to MySQL database") || ex.getMessage().contains("MySQL initialization failed"));
    }
}
