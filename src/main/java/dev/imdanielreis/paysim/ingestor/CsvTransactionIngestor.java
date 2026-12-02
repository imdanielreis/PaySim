package dev.imdanielreis.paysim.ingestor;

import dev.imdanielreis.paysim.model.StatisticsReport;
import dev.imdanielreis.paysim.model.Transaction;
import dev.imdanielreis.paysim.model.TransactionType;

import java.io.BufferedReader;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.function.Consumer;
import java.util.stream.Stream;

public class CsvTransactionIngestor {

    public static final int DEFAULT_BATCH_SIZE = 2_500;

    public List<Transaction> readWithWhile(Path csvPath, int limit) throws IOException {
        List<Transaction> transactions = new ArrayList<>(Math.min(limit, 100_000));

        try (BufferedReader reader = Files.newBufferedReader(csvPath)) {
            reader.readLine(); // pula cabeçalho

            String line;
            while (transactions.size() < limit && (line = reader.readLine()) != null) {
                Transaction tx = tryParseLine(line);
                if (tx != null) {
                    transactions.add(tx);
                }
            }
        }
        return transactions;
    }

    public List<Transaction> readWithStream(Path csvPath, int limit) throws IOException {
        try (BufferedReader reader = Files.newBufferedReader(csvPath)) {
            return reader.lines()
                    .skip(1)
                    .map(CsvTransactionIngestor::tryParseLine)
                    .filter(Objects::nonNull)
                    .limit(limit)
                    .toList();
        }
    }

    public List<Transaction> readWithParallelStream(Path csvPath, int limit) throws IOException {
        try (Stream<String> lines = Files.lines(csvPath)) {
            return lines.skip(1)
                    .limit(limit)
                    .parallel()
                    .map(CsvTransactionIngestor::tryParseLine)
                    .filter(Objects::nonNull)
                    .toList();
        }
    }

    public StatisticsReport generateReport(Path csvPath, boolean parallel) throws IOException {
        try (Stream<String> lines = Files.lines(csvPath)) {
            Stream<String> stream = lines.skip(1);
            if (parallel) {
                stream = stream.parallel();
            }
            return stream
                    .map(CsvTransactionIngestor::tryParseLine)
                    .filter(Objects::nonNull)
                    .reduce(StatisticsReport.ZERO, StatisticsReport::add, StatisticsReport::merge);
        }
    }

    /**
     * Lê o CSV em lotes e processa sequencialmente na mesma thread (fluxo unitário/sequencial).
     */
    public long processBatchesSequential(
            Path csvPath,
            int limit,
            int batchSize,
            Consumer<List<Transaction>> batchConsumer
    ) throws IOException {
        long processed = 0;
        try (BufferedReader reader = Files.newBufferedReader(csvPath)) {
            reader.readLine();
            List<String> batch = new ArrayList<>(batchSize);
            String line;
            int readCount = 0;

            while (readCount < limit && (line = reader.readLine()) != null) {
                batch.add(line);
                readCount++;

                if (batch.size() >= batchSize) {
                    List<Transaction> parsed = parseBatch(batch);
                    batchConsumer.accept(parsed);
                    processed += parsed.size();
                    batch.clear();
                }
            }

            if (!batch.isEmpty()) {
                List<Transaction> parsed = parseBatch(batch);
                batchConsumer.accept(parsed);
                processed += parsed.size();
            }
        }
        return processed;
    }

    /**
     * Lê o CSV em lotes e submete para um pool fixo de Platform Threads.
     */
    public long processBatchesWithPlatformThreads(
            Path csvPath,
            int limit,
            int batchSize,
            int poolSize,
            Consumer<List<Transaction>> batchConsumer
    ) throws IOException {
        try (ExecutorService executor = Executors.newFixedThreadPool(poolSize)) {
            return submitBatches(csvPath, limit, batchSize, executor, null, batchConsumer);
        }
    }

    /**
     * Lê o CSV em lotes e submete para Virtual Threads (Java 21+),
     * usando Semaphore opcional para limitar pressão sobre o banco/recurso externo.
     */
    public long processBatchesWithVirtualThreads(
            Path csvPath,
            int limit,
            int batchSize,
            int maxConcurrent,
            Consumer<List<Transaction>> batchConsumer
    ) throws IOException {
        Semaphore semaphore = maxConcurrent > 0 ? new Semaphore(maxConcurrent) : null;
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            return submitBatches(csvPath, limit, batchSize, executor, semaphore, batchConsumer);
        }
    }

    private long submitBatches(
            Path csvPath,
            int limit,
            int batchSize,
            ExecutorService executor,
            Semaphore semaphore,
            Consumer<List<Transaction>> batchConsumer
    ) throws IOException {
        List<Future<Integer>> futures = new ArrayList<>();

        try (BufferedReader reader = Files.newBufferedReader(csvPath)) {
            reader.readLine(); // pula cabeçalho
            List<String> batch = new ArrayList<>(batchSize);
            String line;
            int readCount = 0;

            while (readCount < limit && (line = reader.readLine()) != null) {
                batch.add(line);
                readCount++;

                if (batch.size() >= batchSize) {
                    List<String> batchCopy = List.copyOf(batch);
                    futures.add(executor.submit(() -> executeBatch(batchCopy, semaphore, batchConsumer)));
                    batch.clear();
                }
            }

            if (!batch.isEmpty()) {
                List<String> lastBatch = List.copyOf(batch);
                futures.add(executor.submit(() -> executeBatch(lastBatch, semaphore, batchConsumer)));
            }
        }

        long totalProcessed = 0;
        for (Future<Integer> future : futures) {
            try {
                totalProcessed += future.get();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new RuntimeException("Processamento interrompido", e);
            } catch (ExecutionException e) {
                throw new RuntimeException("Falha em lote assíncrono: " + e.getCause().getMessage(), e.getCause());
            }
        }
        return totalProcessed;
    }

    private int executeBatch(
            List<String> lineBatch,
            Semaphore semaphore,
            Consumer<List<Transaction>> batchConsumer
    ) {
        List<Transaction> parsed = parseBatch(lineBatch);
        if (semaphore == null) {
            batchConsumer.accept(parsed);
            return parsed.size();
        }

        try {
            semaphore.acquire();
            try {
                batchConsumer.accept(parsed);
                return parsed.size();
            } finally {
                semaphore.release();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("Thread interrompida aguardando semáforo", e);
        }
    }

    private static List<Transaction> parseBatch(List<String> lines) {
        List<Transaction> result = new ArrayList<>(lines.size());
        for (String line : lines) {
            Transaction tx = tryParseLine(line);
            if (tx != null) {
                result.add(tx);
            }
        }
        return result;
    }

    public static Transaction tryParseLine(String line) {
        try {
            return parseLine(line);
        } catch (RuntimeException e) {
            return null;
        }
    }

    public static Transaction parseLine(String line) {
        String[] fields = line.split(",", -1);
        if (fields.length < 11) {
            throw new IllegalArgumentException("Linha CSV incompleta: " + line);
        }
        return new Transaction(
                Integer.parseInt(fields[0].trim()),
                TransactionType.valueOf(fields[1].trim()),
                new BigDecimal(fields[2].trim()),
                fields[3].trim(),
                new BigDecimal(fields[4].trim()),
                new BigDecimal(fields[5].trim()),
                fields[6].trim(),
                new BigDecimal(fields[7].trim()),
                new BigDecimal(fields[8].trim()),
                "1".equals(fields[9].trim()),
                "1".equals(fields[10].trim())
        );
    }
}
