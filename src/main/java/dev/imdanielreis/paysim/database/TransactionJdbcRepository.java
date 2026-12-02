package dev.imdanielreis.paysim.database;

import dev.imdanielreis.paysim.model.Transaction;
import dev.imdanielreis.paysim.model.TransactionType;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Optional;

public class TransactionJdbcRepository {

    public static final String DEFAULT_URL =
            "jdbc:mysql://localhost:3306/paysim?allowPublicKeyRetrieval=true&useSSL=false"
            + "&rewriteBatchedStatements=true&cachePrepStmts=true&prepStmtCacheSize=250&prepStmtCacheSqlLimit=2048";
    public static final String DEFAULT_USER = "root";
    public static final String DEFAULT_PASSWORD = "senha123";

    private static final String INSERT_SQL = """
            INSERT INTO transactions (
                step, type, amount, name_orig, old_balance_org, new_balance_orig,
                name_dest, old_balance_dest, new_balance_dest, is_fraud, is_flagged_fraud
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """;

    private final ConnectionProvider connectionProvider;

    public TransactionJdbcRepository(ConnectionProvider connectionProvider) {
        this.connectionProvider = connectionProvider;
    }

    public boolean isDatabaseReachable() {
        try (Connection conn = connectionProvider.getConnection()) {
            return conn.isValid(2);
        } catch (SQLException e) {
            return false;
        }
    }

    public void ensureSchemaAndIndex() throws SQLException {
        String createTable = """
                CREATE TABLE IF NOT EXISTS transactions (
                    id BIGINT AUTO_INCREMENT PRIMARY KEY,
                    step INT NOT NULL,
                    type VARCHAR(30) NOT NULL,
                    amount DECIMAL(20,2) NOT NULL,
                    name_orig VARCHAR(50) NOT NULL,
                    old_balance_org DECIMAL(20,2) NOT NULL,
                    new_balance_orig DECIMAL(20,2) NOT NULL,
                    name_dest VARCHAR(50) NOT NULL,
                    old_balance_dest DECIMAL(20,2) NOT NULL,
                    new_balance_dest DECIMAL(20,2) NOT NULL,
                    is_fraud TINYINT(1) DEFAULT 0,
                    is_flagged_fraud TINYINT(1) DEFAULT 0
                )
                """;
        try (Connection conn = connectionProvider.getConnection();
             Statement st = conn.createStatement()) {
            st.execute(createTable);
        }
    }

    public void createOriginIndex() throws SQLException {
        try (Connection conn = connectionProvider.getConnection();
             Statement st = conn.createStatement()) {
            st.execute("CREATE INDEX idx_transactions_name_orig ON transactions (name_orig)");
        }
    }

    public void truncate() throws SQLException {
        try (Connection conn = connectionProvider.getConnection();
             Statement st = conn.createStatement()) {
            st.execute("TRUNCATE TABLE transactions");
        }
    }

    public long countAll() throws SQLException {
        try (Connection conn = connectionProvider.getConnection();
             Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM transactions")) {
            return rs.next() ? rs.getLong(1) : 0;
        }
    }

    /**
     * Fluxo unitário: 1 conexão + 1 execute() + 1 commit por transação.
     */
    public void saveSingle(Transaction transaction) {
        try (Connection conn = connectionProvider.getConnection();
             PreparedStatement ps = conn.prepareStatement(INSERT_SQL)) {
            bind(transaction, ps);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Erro ao inserir transação unitária: " + e.getMessage(), e);
        }
    }

    /**
     * Fluxo em batch: 1 conexão + autoCommit=false + addBatch/executeBatch + commit único.
     */
    public void saveBatch(List<Transaction> transactions) {
        if (transactions.isEmpty()) {
            return;
        }
        try (Connection conn = connectionProvider.getConnection()) {
            boolean originalAutoCommit = conn.getAutoCommit();
            conn.setAutoCommit(false);
            try (PreparedStatement ps = conn.prepareStatement(INSERT_SQL)) {
                for (Transaction tx : transactions) {
                    bind(tx, ps);
                    ps.addBatch();
                }
                ps.executeBatch();
                conn.commit();
            } catch (SQLException e) {
                try {
                    conn.rollback();
                } catch (SQLException rollbackEx) {
                    e.addSuppressed(rollbackEx);
                }
                throw new RuntimeException("Erro ao executar batch insert: " + e.getMessage(), e);
            } finally {
                try {
                    conn.setAutoCommit(originalAutoCommit);
                } catch (SQLException ignored) {
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Erro de conexão no batch insert: " + e.getMessage(), e);
        }
    }

    public Optional<Transaction> findByName(String nameOrig) {
        String sql = """
                SELECT step, type, amount, name_orig, old_balance_org, new_balance_orig,
                       name_dest, old_balance_dest, new_balance_dest, is_fraud, is_flagged_fraud
                FROM transactions
                WHERE name_orig = ?
                LIMIT 1
                """;
        try (Connection conn = connectionProvider.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, nameOrig);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                return Optional.of(new Transaction(
                        rs.getInt("step"),
                        TransactionType.valueOf(rs.getString("type")),
                        rs.getBigDecimal("amount"),
                        rs.getString("name_orig"),
                        rs.getBigDecimal("old_balance_org"),
                        rs.getBigDecimal("new_balance_orig"),
                        rs.getString("name_dest"),
                        rs.getBigDecimal("old_balance_dest"),
                        rs.getBigDecimal("new_balance_dest"),
                        rs.getBoolean("is_fraud"),
                        rs.getBoolean("is_flagged_fraud")
                ));
            }
        } catch (SQLException e) {
            throw new RuntimeException("Erro ao buscar transação por name_orig: " + e.getMessage(), e);
        }
    }

    private static void bind(Transaction tx, PreparedStatement ps) throws SQLException {
        ps.setInt(1, tx.step());
        ps.setString(2, tx.type().name());
        ps.setBigDecimal(3, tx.amount());
        ps.setString(4, tx.nameOrig());
        ps.setBigDecimal(5, tx.oldBalanceOrg());
        ps.setBigDecimal(6, tx.newBalanceOrig());
        ps.setString(7, tx.nameDest());
        ps.setBigDecimal(8, tx.oldBalanceDest());
        ps.setBigDecimal(9, tx.newBalanceDest());
        ps.setBoolean(10, tx.isFraud());
        ps.setBoolean(11, tx.isFlaggedFraud());
    }
}
