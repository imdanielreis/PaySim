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
import java.util.concurrent.ExecutorCompletionService;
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
            return submitBatches(csvPath, limit, batchSize, executor, poolSize, batchConsumer);
        }
    }

    public long processBatchesWithVirtualThreads(
            Path csvPath,
            int limit,
            int batchSize,
            int maxConcurrent,
            Consumer<List<Transaction>> batchConsumer
    ) throws IOException {
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            return submitBatches(csvPath, limit, batchSize, executor, maxConcurrent, batchConsumer);
        }
    }

    private long submitBatches(
            Path csvPath,
            int limit,
            int batchSize,
            ExecutorService executor,
            int maxConcurrent,
            Consumer<List<Transaction>> batchConsumer
    ) throws IOException {
        if (maxConcurrent < 1 || batchSize < 1) {
            throw new IllegalArgumentException("O limite de lotes e o tamanho do lote precisam ser positivos.");
        }
        var completed = new ExecutorCompletionService<Integer>(executor);
        long processed = 0;
        int pending = 0;
        try (BufferedReader reader = Files.newBufferedReader(csvPath)) {
            reader.readLine();
            int read = 0;
            while (read < limit) {
                if (pending == maxConcurrent) {
                    processed += completed.take().get();
                    pending--;
                }
                var lines = new ArrayList<String>(batchSize);
                while (read < limit && lines.size() < batchSize) {
                    String line = reader.readLine();
                    if (line == null) break;
                    lines.add(line);
                    read++;
                }
                if (lines.isEmpty()) break;
                completed.submit(() -> {
                    var parsed = parseBatch(lines);
                    batchConsumer.accept(parsed);
                    return parsed.size();
                });
                pending++;
            }
            while (pending > 0) {
                processed += completed.take().get();
                pending--;
            }
            return processed;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Processamento interrompido", e);
        } catch (ExecutionException e) {
            throw new IOException("Falha ao processar lote", e.getCause());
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
