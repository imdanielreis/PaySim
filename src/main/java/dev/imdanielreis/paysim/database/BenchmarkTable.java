package dev.imdanielreis.paysim.database;

import java.sql.SQLException;
import java.util.UUID;

public final class BenchmarkTable implements AutoCloseable {
    private final String name = "paysim_" + UUID.randomUUID().toString().replace("-", "");
    private final ConnectionProvider admin;

    public BenchmarkTable(ConnectionProvider admin) throws SQLException {
        this.admin = admin;
        execute("CREATE TABLE " + name + " LIKE transactions");
    }

    public TransactionJdbcRepository writer(ConnectionProvider provider) {
        return new TransactionJdbcRepository(provider, name);
    }

    public void requireUniqueOrigin() throws SQLException {
        execute("CREATE UNIQUE INDEX one_origin ON " + name + " (name_orig)");
    }

    public long count() throws SQLException {
        try (var connection = admin.getConnection();
             var statement = connection.createStatement();
             var result = statement.executeQuery("SELECT COUNT(*) FROM " + name)) {
            result.next();
            return result.getLong(1);
        }
    }

    public long checkAndReset(long expected) throws SQLException {
        long actual = count();
        if (actual != expected) {
            throw new SQLException("Esperava " + expected + " registros, encontrei " + actual);
        }
        execute("TRUNCATE TABLE " + name);
        return actual;
    }

    private void execute(String sql) throws SQLException {
        try (var connection = admin.getConnection(); var statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    @Override
    public void close() throws SQLException {
        execute("DROP TABLE " + name);
    }
}
