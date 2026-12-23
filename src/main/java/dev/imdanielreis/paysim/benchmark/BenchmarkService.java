package dev.imdanielreis.paysim.benchmark;

import dev.imdanielreis.paysim.database.ConnectionProvider;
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
        var direct = new DirectConnectionProvider(
                TransactionJdbcRepository.DEFAULT_URL,
                TransactionJdbcRepository.DEFAULT_USER,
                TransactionJdbcRepository.DEFAULT_PASSWORD
        );
        return new TransactionJdbcRepository(direct).isDatabaseReachable();
    }

    public long getDatabaseCount() {
        var direct = new DirectConnectionProvider(
                TransactionJdbcRepository.DEFAULT_URL,
                TransactionJdbcRepository.DEFAULT_USER,
                TransactionJdbcRepository.DEFAULT_PASSWORD
        );
        try {
            return new TransactionJdbcRepository(direct).countAll();
        } catch (SQLException e) {
            return -1;
        }
    }

    public void setupDatabase() throws SQLException {
        var direct = new DirectConnectionProvider(
                TransactionJdbcRepository.DEFAULT_URL,
                TransactionJdbcRepository.DEFAULT_USER,
                TransactionJdbcRepository.DEFAULT_PASSWORD
        );
        var repo = new TransactionJdbcRepository(direct);
        repo.ensureSchemaAndIndex();
        try {
            repo.createOriginIndex();
        } catch (SQLException ignored) {
            // Índice já existe
        }
    }

    public void truncateDatabase() throws SQLException {
        var direct = new DirectConnectionProvider(
                TransactionJdbcRepository.DEFAULT_URL,
                TransactionJdbcRepository.DEFAULT_USER,
                TransactionJdbcRepository.DEFAULT_PASSWORD
        );
        new TransactionJdbcRepository(direct).truncate();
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


    /**
     * 3. Comparação de conexão com banco: Direta (DriverManager) vs Pool.
     */
    public List<BenchmarkResult> runConnectionBenchmark(int operations) throws SQLException {
        int ops = Math.min(operations, 2_000); // cap seguro para conexão direta não travar
        List<Transaction> sample = loadOrFail(ops);
        List<BenchmarkResult> results = new ArrayList<>();

        // Direta: abre conexão nova a cada saveSingle
        ConnectionProvider direct = new DirectConnectionProvider(
                TransactionJdbcRepository.DEFAULT_URL,
                TransactionJdbcRepository.DEFAULT_USER,
                TransactionJdbcRepository.DEFAULT_PASSWORD
        );
        var directRepo = new TransactionJdbcRepository(direct);
        long startDirect = System.nanoTime();
        for (Transaction tx : sample) {
            directRepo.saveSingle(tx);
        }
        long nsDirect = System.nanoTime() - startDirect;
        results.add(BenchmarkResult.of(
                "db-connection", "Conexão Direta (sem pool)", sample.size(), nsDirect,
                "Abre e fecha " + sample.size() + " conexões TCP/MySQL via DriverManager"
        ));

        // Pool: reutiliza 10 conexões abertas
        try (ConnectionProvider pooled = new PooledConnectionProvider(
                TransactionJdbcRepository.DEFAULT_URL,
                TransactionJdbcRepository.DEFAULT_USER,
                TransactionJdbcRepository.DEFAULT_PASSWORD,
                10
        )) {
            var pooledRepo = new TransactionJdbcRepository(pooled);
            long startPool = System.nanoTime();
            for (Transaction tx : sample) {
                pooledRepo.saveSingle(tx);
            }
            long nsPool = System.nanoTime() - startPool;
            results.add(BenchmarkResult.of(
                    "db-connection", "Pool de Conexões (10 conexões)", sample.size(), nsPool,
                    "Reutiliza conexões pré-abertas; elimina handshake TCP/auth por insert"
            ));
        }

        return results;
    }

    /**
     * 4. Comparação de tipo de inserção SQL: Unitário (1 a 1) vs Batch.
     */
    public List<BenchmarkResult> runInsertStrategyBenchmark(int limit) throws SQLException {
        int singleLimit = Math.min(limit, 2_000);
        List<Transaction> singleSample = loadOrFail(singleLimit);
        List<Transaction> batchSample = loadOrFail(limit);
        List<BenchmarkResult> results = new ArrayList<>();

        try (ConnectionProvider pooled = new PooledConnectionProvider(
                TransactionJdbcRepository.DEFAULT_URL,
                TransactionJdbcRepository.DEFAULT_USER,
                TransactionJdbcRepository.DEFAULT_PASSWORD,
                10
        )) {
            var repo = new TransactionJdbcRepository(pooled);

            long startSingle = System.nanoTime();
            for (Transaction tx : singleSample) {
                repo.saveSingle(tx);
            }
            long nsSingle = System.nanoTime() - startSingle;
            results.add(BenchmarkResult.of(
                    "db-insert", "Inserção Unitária (1 a 1)", singleSample.size(), nsSingle,
                    "1 round-trip + 1 commit por linha (limitado a " + singleLimit + " para segurança)"
            ));

            long startBatch = System.nanoTime();
            int batchSize = CsvTransactionIngestor.DEFAULT_BATCH_SIZE;
            for (int i = 0; i < batchSample.size(); i += batchSize) {
                int end = Math.min(i + batchSize, batchSample.size());
                repo.saveBatch(batchSample.subList(i, end));
            }
            long nsBatch = System.nanoTime() - startBatch;
            results.add(BenchmarkResult.of(
                    "db-insert", "Inserção em Batch (2.500/lote)", batchSample.size(), nsBatch,
                    "addBatch + executeBatch + rewriteBatchedStatements=true + commit por lote"
            ));
        }

        return results;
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
