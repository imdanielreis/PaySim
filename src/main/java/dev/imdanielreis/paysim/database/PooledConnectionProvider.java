package dev.imdanielreis.paysim.database;

import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Pool simples de conexões JDBC para demonstrar o ganho de reutilização
 * de conexões sem depender de bibliotecas externas. Em produção, recomenda-se HikariCP.
 */
public class PooledConnectionProvider implements ConnectionProvider {

    private final BlockingQueue<Connection> pool;
    private final int maxSize;

    public PooledConnectionProvider(String url, String user, String password, int maxSize) throws SQLException {
        this.maxSize = maxSize;
        this.pool = new ArrayBlockingQueue<>(maxSize);
        for (int i = 0; i < maxSize; i++) {
            pool.add(DriverManager.getConnection(url, user, password));
        }
    }

    @Override
    public Connection getConnection() throws SQLException {
        try {
            Connection realConn = pool.poll(10, TimeUnit.SECONDS);
            if (realConn == null) {
                throw new SQLException("Timeout aguardando conexão disponível no pool (" + maxSize + ")");
            }
            return wrapConnection(realConn);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new SQLException("Interrompido aguardando conexão no pool", e);
        }
    }

    private Connection wrapConnection(Connection realConn) {
        return (Connection) Proxy.newProxyInstance(
                Connection.class.getClassLoader(),
                new Class<?>[]{Connection.class},
                (proxy, method, args) -> {
                    if ("close".equals(method.getName())) {
                        // Garante autoCommit limpo ao devolver ao pool
                        if (!realConn.getAutoCommit()) {
                            realConn.setAutoCommit(true);
                        }
                        pool.offer(realConn);
                        return null;
                    }
                    return method.invoke(realConn, args);
                }
        );
    }

    @Override
    public String name() {
        return "Pool de Conexões (size=" + maxSize + ")";
    }

    @Override
    public void close() {
        for (Connection conn : pool) {
            try {
                conn.close();
            } catch (SQLException ignored) {
            }
        }
        pool.clear();
    }
}
