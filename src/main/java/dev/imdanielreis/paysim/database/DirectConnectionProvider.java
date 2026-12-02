package dev.imdanielreis.paysim.database;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

/**
 * Abre uma nova conexão TCP + autenticação no MySQL a cada chamada (sem pool),
 * equivalente ao comportamento original do ConnectionFactory.
 */
public class DirectConnectionProvider implements ConnectionProvider {

    private final String url;
    private final String user;
    private final String password;

    public DirectConnectionProvider(String url, String user, String password) {
        this.url = url;
        this.user = user;
        this.password = password;
    }

    @Override
    public Connection getConnection() throws SQLException {
        return DriverManager.getConnection(url, user, password);
    }

    @Override
    public String name() {
        return "Conexão Direta (DriverManager)";
    }
}
