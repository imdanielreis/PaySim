package dev.imdanielreis.paysim;

import dev.imdanielreis.paysim.benchmark.BenchmarkService;
import dev.imdanielreis.paysim.database.*;
import dev.imdanielreis.paysim.ingestor.CsvTransactionIngestor;
import dev.imdanielreis.paysim.model.BenchmarkResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;

import static dev.imdanielreis.paysim.database.TransactionJdbcRepository.*;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfEnvironmentVariable(named = "PAYSIM_TEST_PORT", matches = "[0-9]+")
class MysqlTest {
    private final Path sample = Path.of("data/paysim_with_bad_data.csv");
    private final DirectConnectionProvider admin = new DirectConnectionProvider(DEFAULT_URL, DEFAULT_USER, DEFAULT_PASSWORD);

    @Test
    void duplicateOnlyAffectsTheScratchTable() throws Exception {
        var original = new TransactionJdbcRepository(admin);
        long before = original.countAll();
        var results = new BenchmarkService(sample).runDuplicateBenchmark();
        assertEquals(List.of(2L, 0L), results.stream().map(BenchmarkResult::itemsProcessed).toList());
        assertEquals(before, original.countAll());
    }

    @Test
    void twoTablesDoNotShareData() throws Exception {
        try (var a = new BenchmarkTable(admin); var b = new BenchmarkTable(admin)) {
            a.writer(admin).saveSingle(new CsvTransactionIngestor().readWithWhile(sample, 1).getFirst());
            assertEquals(1, a.count());
            assertEquals(0, b.count());
        }
    }

    @Test
    void returningTwiceCannotLendTheSameSessionTwice() throws Exception {
        try (var pool = new PooledConnectionProvider(DEFAULT_URL, DEFAULT_USER, DEFAULT_PASSWORD, 2)) {
            var a = pool.getConnection();
            try (var b = pool.getConnection()) {
                a.close();
                a.close();
                assertTrue(a.isClosed());
                assertThrows(SQLException.class, a::createStatement);
            }
            try (var first = pool.getConnection(); var second = pool.getConnection()) {
                first.setAutoCommit(false);
                assertTrue(second.getAutoCommit());
            }
        }
    }

    @Test
    void returningRollsBackPendingWritesAndPreservesJdbcErrors() throws Exception {
        try (var pool = new PooledConnectionProvider(DEFAULT_URL, DEFAULT_USER, DEFAULT_PASSWORD, 1)) {
            try (var connection = pool.getConnection(); var sql = connection.createStatement()) {
                sql.execute("CREATE TEMPORARY TABLE loan_test (id INT) ENGINE=InnoDB");
                connection.setAutoCommit(false);
                sql.execute("INSERT INTO loan_test VALUES (1)");
                assertThrows(SQLException.class, () -> connection.setTransactionIsolation(-1));
            }
            try (var next = pool.getConnection(); var sql = next.createStatement();
                 var rows = sql.executeQuery("SELECT COUNT(*) FROM loan_test")) {
                assertTrue(next.getAutoCommit());
                assertTrue(rows.next());
                assertEquals(0, rows.getLong(1));
            }
        }
    }
}
