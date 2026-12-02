package dev.imdanielreis.paysim.database;

import java.sql.Connection;
import java.sql.SQLException;

public interface ConnectionProvider extends AutoCloseable {
    Connection getConnection() throws SQLException;
    String name();

    @Override
    default void close() {
        // Sem recursos persistentes por padrão
    }
}
