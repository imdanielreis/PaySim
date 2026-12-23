package dev.imdanielreis.paysim.benchmark;

import dev.imdanielreis.paysim.database.ConnectionProvider;
import dev.imdanielreis.paysim.database.BenchmarkTable;
import dev.imdanielreis.paysim.database.DirectConnectionProvider;
import dev.imdanielreis.paysim.database.PooledConnectionProvider;
import dev.imdanielreis.paysim.database.TransactionJdbcRepository;
import dev.imdanielreis.paysim.ingestor.CsvTransactionIngestor;
import dev.imdanielreis.paysim.model.BenchmarkResult;
import dev.imdanielreis.paysim.model.Transaction;
import dev.imdanielreis.paysim.repository.ArrayListTransactionRepository;
import dev.imdanielreis.paysim.repository.LinkedListTransactionRepository;
import dev.imdanielreis.paysim.repository.MapTransactionRepository;
import dev.imdanielreis.paysim.repository.TransactionSearchRepository;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

public class BenchmarkService {

    private static final String DEFAULT_CSV = "PS_20174392719_1491204439457_log.csv";
    private final CsvTransactionIngestor ingestor = new CsvTransactionIngestor();
    private final Path csvPath;

    public BenchmarkService() {
        this(resolveCsvPath());
    }

    public BenchmarkService(Path csvPath) {
        this.csvPath = csvPath;
    }

    public Path getCsvPath() {
        return csvPath;
    }

    public boolean isCsvAvailable() {
        return Files.exists(csvPath);
    }

    public boolean isDatabaseAvailable() {
        var direct = direct();
        return new TransactionJdbcRepository(direct).isDatabaseReachable();
    }

    public long getDatabaseCount() {
        var direct = direct();
        try {
            return new TransactionJdbcRepository(direct).countAll();
        } catch (SQLException e) {
            return -1;
        }
    }

    public void setupDatabase() throws SQLException {
        var direct = direct();
        var repo = new TransactionJdbcRepository(direct);
        repo.ensureSchemaAndIndex();
        try {
            repo.createOriginIndex();
        } catch (SQLException e) {
            if (e.getErrorCode() != 1061) throw e;
        }
    }

    /**
     * 1. Comparação de leitura de CSV: while vs Stream vs Parallel Stream.
     */
    public List<BenchmarkResult> runCsvReadBenchmark(int limit) throws IOException {
        return readCsv(csvPath, limit);
    }

    public List<BenchmarkResult> runInvalidCsvBenchmark(int limit) throws IOException {
        if (limit != 3 && limit != 5 && limit != 10) throw new IllegalArgumentException("Escolha 3, 5 ou 10");
        return readCsv(Path.of("data", "paysim_with_bad_data.csv"), limit);
    }

    private List<BenchmarkResult> readCsv(Path csvPath, int limit) throws IOException {
        long startWhile = System.nanoTime();
        List<Transaction> whileList = ingestor.readWithWhile(csvPath, limit);
        long nsWhile = System.nanoTime() - startWhile;

        long startStream = System.nanoTime();
        List<Transaction> streamList = ingestor.readWithStream(csvPath, limit);
        long nsStream = System.nanoTime() - startStream;

        long startParallel = System.nanoTime();
        List<Transaction> parallelList = ingestor.readWithParallelStream(csvPath, limit);
        long nsParallel = System.nanoTime() - startParallel;

        boolean same = whileList.equals(streamList) && whileList.equals(parallelList);
        String category = same ? "csv-read" : "csv-divergent";
        return List.of(
                csvResult(category, "while (BufferedReader)", whileList, nsWhile, "Conta transações válidas"),
                csvResult(category, "Stream Sequencial", streamList, nsStream, "Filtra antes do limit"),
                csvResult(category, "Parallel Stream", parallelList, nsParallel, "Aplica limit antes de filtrar")
        );
    }

    private BenchmarkResult csvResult(String category, String variant, List<Transaction> rows, long ns, String note) {
        String last = rows.isEmpty() ? "—" : rows.getLast().nameOrig();
        return BenchmarkResult.of(category, variant, rows.size(), ns, note + " · Última origem: " + last);
    }

    public List<BenchmarkResult> runCollectionsBenchmark(int limit) throws IOException {
        return runCollectionsBenchmark(limit, "last");
    }

    public List<BenchmarkResult> runCollectionsBenchmark(int limit, String target) throws IOException {
        return runCollectionsBenchmark(limit, target, 200);
    }

    public List<BenchmarkResult> runCollectionsBenchmark(int limit, String target, int searches) throws IOException {
        if (searches < 1 || searches > 200) throw new IllegalArgumentException("Escolha de 1 a 200 buscas");
        List<Transaction> baseData = ingestor.readWithWhile(csvPath, limit);
        if (baseData.isEmpty()) throw new IllegalStateException("Dataset vazio.");
        String targetName = switch (target) {
            case "first" -> baseData.getFirst().nameOrig();
            case "last" -> baseData.getLast().nameOrig();
            case "missing" -> "__paysim_missing__";
            default -> throw new IllegalArgumentException("Alvo inválido");
        };
        int position = 0;
        for (Transaction tx : baseData) {
            position++;
            if (tx.nameOrig().equals(targetName)) break;
        }
        Optional<Transaction> expected = Optional.of(baseData.get(position - 1))
                .filter(tx -> tx.nameOrig().equals(targetName));
        if (target.equals("missing") && expected.isPresent()) {
            throw new IllegalStateException("A chave de controle existe no arquivo");
        }
        String note = (expected.isPresent() ? "Primeiro acerto na posição " + position : "Chave ausente")
                + " de " + baseData.size() + " · " + searches + " consulta(s)";
        return List.of(
                measureCollection("ArrayList", () -> new ArrayListTransactionRepository(baseData), targetName, expected, note, searches),
                measureCollection("LinkedList", () -> new LinkedListTransactionRepository(baseData), targetName, expected, note, searches),
                measureCollection("HashMap", () -> new MapTransactionRepository(baseData), targetName, expected, note, searches)
        );
    }

    private BenchmarkResult measureCollection(String variant,
            java.util.function.Supplier<TransactionSearchRepository> builder,
            String targetName, Optional<Transaction> expected, String note, int searches) {
        long start = System.nanoTime();
        var repo = builder.get();
        long buildNs = System.nanoTime() - start;

        start = System.nanoTime();
        for (int i = 0; i < searches; i++) {
            if (!repo.findByName(targetName).equals(expected)) {
                throw new IllegalStateException("Resultado divergente em " + variant);
            }
        }
        long searchNs = System.nanoTime() - start;
        return BenchmarkResult.of("collections", variant, searches, searchNs, note).withSetup(buildNs);
    }

    private DirectConnectionProvider direct() {
        return new DirectConnectionProvider(TransactionJdbcRepository.DEFAULT_URL,
                TransactionJdbcRepository.DEFAULT_USER, TransactionJdbcRepository.DEFAULT_PASSWORD);
    }

    private PooledConnectionProvider pool(int size) throws SQLException {
        return new PooledConnectionProvider(TransactionJdbcRepository.DEFAULT_URL,
                TransactionJdbcRepository.DEFAULT_USER, TransactionJdbcRepository.DEFAULT_PASSWORD, size);
    }

    public List<BenchmarkResult> runConnectionBenchmark(int operations) throws SQLException {
        var sample = loadOrFail(Math.min(operations, 2_000));
        var direct = direct();
        try (var table = new BenchmarkTable(direct)) {
            var writer = table.writer(direct);
            long start = System.nanoTime();
            sample.forEach(writer::saveSingle);
            var single = BenchmarkResult.of("db-connection", "Conexão direta", sample.size(),
                    System.nanoTime() - start, "Uma conexão por INSERT");
            table.checkAndReset(sample.size());

            long setup = System.nanoTime();
            try (var pooled = pool(10)) {
                long setupNs = System.nanoTime() - setup;
                var reused = table.writer(pooled);
                start = System.nanoTime();
                sample.forEach(reused::saveSingle);
                var result = BenchmarkResult.of("db-connection", "Pool JDBC", sample.size(),
                        System.nanoTime() - start, "10 conexões pré-abertas, INSERTs sequenciais").withSetup(setupNs);
                table.checkAndReset(sample.size());
                return List.of(single, result);
            }
        }
    }

    public List<BenchmarkResult> runInsertStrategyBenchmark(int limit) throws SQLException {
        var sample = loadOrFail(Math.min(limit, 2_000));
        try (var table = new BenchmarkTable(direct()); var pooled = pool(10)) {
            var repo = table.writer(pooled);
            long start = System.nanoTime();
            sample.forEach(repo::saveSingle);
            var single = BenchmarkResult.of("db-insert", "Inserção unitária", sample.size(),
                    System.nanoTime() - start, "Um commit por linha");
            table.checkAndReset(sample.size());

            start = System.nanoTime();
            repo.saveBatch(sample);
            var batch = BenchmarkResult.of("db-insert", "Batch", sample.size(),
                    System.nanoTime() - start, "Um executeBatch e um commit para o mesmo recorte");
            table.checkAndReset(sample.size());
            return List.of(single, batch);
        }
    }

    public List<BenchmarkResult> runDuplicateBenchmark() throws SQLException {
        var rows = loadOrFail(2);
        if (rows.size() < 2 || rows.getFirst().nameOrig().equals(rows.getLast().nameOrig())) {
            throw new IllegalArgumentException("As duas primeiras origens precisam ser diferentes");
        }
        var sample = List.of(rows.getFirst(), rows.getLast(), rows.getFirst());
        try (var table = new BenchmarkTable(direct()); var pooled = pool(1)) {
            table.requireUniqueOrigin();
            var repo = table.writer(pooled);
            return List.of(
                    duplicateResult(table, "Inserção unitária", 2, () -> sample.forEach(repo::saveSingle)),
                    duplicateResult(table, "Batch", 0, () -> repo.saveBatch(sample))
            );
        }
    }

    private BenchmarkResult duplicateResult(BenchmarkTable table, String variant, int expected, Runnable insert)
            throws SQLException {
        long start = System.nanoTime();
        try {
            insert.run();
            throw new IllegalStateException("A terceira linha deveria violar o índice único");
        } catch (RuntimeException e) {
            if (!(e.getCause() instanceof SQLException sql) || sql.getErrorCode() != 1062) throw e;
        }
        long elapsed = System.nanoTime() - start;
        long persisted = table.checkAndReset(expected);
        return BenchmarkResult.of("duplicate", variant, persisted, elapsed, "Erro 1062 na terceira operação");
    }


    /**
     * 5. Comparação de concorrência: Fluxo Sequencial vs Platform Threads vs Virtual Threads.
     * Se useDatabase=true, grava no MySQL via pool; se false, simula I/O (latência de 5ms por lote)
     * para demonstrar o comportamento mesmo sem Docker/MySQL ativo.
     */
    public List<BenchmarkResult> runConcurrencyBenchmark(int limit, boolean useDatabase) throws Exception {
        return runConcurrencyBenchmark(limit, useDatabase, useDatabase ? 80 : 140);
    }

    public List<BenchmarkResult> runConcurrencyBenchmark(int limit, boolean useDatabase, int concurrencyLimit) throws Exception {
        List<BenchmarkResult> results = new ArrayList<>();
        int batchSize = CsvTransactionIngestor.DEFAULT_BATCH_SIZE;
        int effectiveLimit = Math.max(1, concurrencyLimit);

        if (useDatabase) {
            try (ConnectionProvider pooled = new PooledConnectionProvider(
                    TransactionJdbcRepository.DEFAULT_URL,
                    TransactionJdbcRepository.DEFAULT_USER,
                    TransactionJdbcRepository.DEFAULT_PASSWORD,
                    effectiveLimit
            )) {
                var repo = new TransactionJdbcRepository(pooled);

                long startSeq = System.nanoTime();
                long seqCount = ingestor.processBatchesSequential(csvPath, limit, batchSize, repo::saveBatch);
                long nsSeq = System.nanoTime() - startSeq;
                results.add(BenchmarkResult.of("concurrency", "Fluxo Sequencial (1 thread)", seqCount, nsSeq,
                        "Leitura e escrita síncrona em lote no MySQL"));

                long startReal = System.nanoTime();
                long realCount = ingestor.processBatchesWithPlatformThreads(csvPath, limit, batchSize, 10, repo::saveBatch);
                long nsReal = System.nanoTime() - startReal;
                results.add(BenchmarkResult.of("concurrency", "Platform Threads (Pool=10)", realCount, nsReal,
                        "FixedThreadPool(10) concorrendo por conexões do pool JDBC (" + effectiveLimit + ")"));

                long startVirtual = System.nanoTime();
                long virtualCount = ingestor.processBatchesWithVirtualThreads(csvPath, limit, batchSize, effectiveLimit, repo::saveBatch);
                long nsVirtual = System.nanoTime() - startVirtual;
                results.add(BenchmarkResult.of("concurrency", "Virtual Threads (Semaphore=" + effectiveLimit + ")", virtualCount, nsVirtual,
                        "VirtualThreadPerTaskExecutor limitado ao tamanho do pool JDBC (" + effectiveLimit + ")"));
            }
        } else {
            // Simulação realista de I/O (ex: chamada HTTP/banco de 12ms por lote)
            AtomicInteger batchesExecuted = new AtomicInteger();
            java.util.function.Consumer<List<Transaction>> simulatedIo = batch -> {
                try {
                    Thread.sleep(12);
                    batchesExecuted.incrementAndGet();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            };

            long startSeq = System.nanoTime();
            long seqCount = ingestor.processBatchesSequential(csvPath, limit, batchSize, simulatedIo);
            long nsSeq = System.nanoTime() - startSeq;
            results.add(BenchmarkResult.of("concurrency", "Fluxo Sequencial (1 thread)", seqCount, nsSeq,
                    "I/O simulado (12ms/lote) executado 1 lote por vez"));

            long startReal = System.nanoTime();
            long realCount = ingestor.processBatchesWithPlatformThreads(csvPath, limit, batchSize, 10, simulatedIo);
            long nsReal = System.nanoTime() - startReal;
            results.add(BenchmarkResult.of("concurrency", "Platform Threads (Pool=10)", realCount, nsReal,
                    "FixedThreadPool(10) com I/O simulado (12ms/lote)"));

            long startVirtual = System.nanoTime();
            long virtualCount = ingestor.processBatchesWithVirtualThreads(csvPath, limit, batchSize, effectiveLimit, simulatedIo);
            long nsVirtual = System.nanoTime() - startVirtual;
            results.add(BenchmarkResult.of("concurrency", "Virtual Threads (Semaphore=" + effectiveLimit + ")", virtualCount, nsVirtual,
                    "VirtualThreadPerTaskExecutor escalando I/O bloqueante com Semaphore(" + effectiveLimit + ")"));
        }

        return results;
    }

    private List<Transaction> loadOrFail(int limit) {
        try {
            return ingestor.readWithWhile(csvPath, limit);
        } catch (IOException e) {
            throw new RuntimeException("Falha ao ler CSV: " + csvPath, e);
        }
    }

    private static Path resolveCsvPath() {
        String customDir = System.getProperty("paysim.data.dir");
        if (customDir != null && !customDir.isBlank()) {
            return Path.of(customDir, DEFAULT_CSV).toAbsolutePath();
        }
        Path direct = Path.of("data", DEFAULT_CSV).toAbsolutePath();
        if (Files.exists(direct)) {
            return direct;
        }
        return Path.of("..", "data", DEFAULT_CSV).toAbsolutePath().normalize();
    }
}
