package dev.imdanielreis.paysim.database;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicBoolean;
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
    private volatile boolean closed;

    public PooledConnectionProvider(String url, String user, String password, int maxSize) throws SQLException {
        this.maxSize = maxSize;
        this.pool = new ArrayBlockingQueue<>(maxSize);
        try {
            for (int i = 0; i < maxSize; i++) {
                pool.add(DriverManager.getConnection(url, user, password));
            }
        } catch (SQLException e) {
            close();
            throw e;
        }
    }

    @Override
    public Connection getConnection() throws SQLException {
        if (closed) throw new SQLException("Pool fechado");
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
        var returned = new AtomicBoolean();
        return (Connection) Proxy.newProxyInstance(
                Connection.class.getClassLoader(), new Class<?>[]{Connection.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("close")) {
                        if (returned.compareAndSet(false, true)) release(realConn);
                        return null;
                    }
                    if (returned.get()) {
                        if (method.getName().equals("isClosed")) return true;
                        throw new SQLException("Conexão já devolvida ao pool");
                    }
                    try {
                        return method.invoke(realConn, args);
                    } catch (InvocationTargetException e) {
                        throw e.getCause();
                    }
                });
    }

    private void release(Connection realConn) throws SQLException {
        try {
            if (!realConn.getAutoCommit()) {
                realConn.rollback();
                realConn.setAutoCommit(true);
            }
            synchronized (this) {
                if (!closed && pool.offer(realConn)) return;
            }
        } catch (SQLException failure) {
            try {
                realConn.close();
            } catch (SQLException closeFailure) {
                failure.addSuppressed(closeFailure);
            }
            throw failure;
        }
        realConn.close();
    }

    @Override
    public String name() {
        return "Pool de Conexões (size=" + maxSize + ")";
    }

    @Override
    public synchronized void close() {
        closed = true;
        Connection conn;
        while ((conn = pool.poll()) != null) {
            try {
                conn.close();
            } catch (SQLException ignored) {
            }
        }
    }
}
