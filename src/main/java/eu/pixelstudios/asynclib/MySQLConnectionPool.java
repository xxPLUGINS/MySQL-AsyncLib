package eu.pixelstudios.asynclib;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * Manages one HikariCP pool per database name, so that
 * submitMySQLAsyncTask("db1", ...) and submitMySQLAsyncTask("db2", ...)
 * each get their own reusable pool instead of opening a brand-new
 * connection on every call.
 */
final class MySQLConnectionPool {

    private final MySQLConfig config;
    private final ConcurrentHashMap<String, HikariDataSource> pools = new ConcurrentHashMap<>();

    MySQLConnectionPool(MySQLConfig config) {
        this.config = config;
    }

    Connection getConnection(String database) throws SQLException {
        HikariDataSource ds = pools.computeIfAbsent(database, this::buildDataSource);
        return ds.getConnection();
    }

    private HikariDataSource buildDataSource(String database) {
        HikariConfig hc = new HikariConfig();
        hc.setJdbcUrl(config.jdbcUrl(database));
        hc.setUsername(config.username());
        hc.setPassword(config.password());
        hc.setPoolName("asynclib-" + database);
        hc.setMaximumPoolSize(10);
        hc.setMinimumIdle(1);
        hc.setConnectionTimeout(TimeUnit.SECONDS.toMillis(10));
        hc.setIdleTimeout(TimeUnit.MINUTES.toMillis(5));
        return new HikariDataSource(hc);
    }

    void shutdown() {
        pools.values().forEach(HikariDataSource::close);
        pools.clear();
    }
}
