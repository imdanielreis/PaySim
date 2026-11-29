package br.com.danielreis.infra;

import br.com.danielreis.model.Transaction;

import java.io.BufferedReader;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.function.Consumer;
import java.util.stream.Stream;

public class EfficientTransactionIngestor {

    private static final int LINE_BATCH_SIZE = 2_500;
    private final Semaphore semaphore = new Semaphore(140);

    public void readStreamBatchRealThreads(String fileName,
                                           long limit,
                                           Consumer<List<Transaction>> batchConsumer)
            throws Exception {

        Path path = Path.of("data", fileName).toAbsolutePath();

        try (ExecutorService executor = Executors.newFixedThreadPool(10);
             Stream<String> lines = Files.lines(path).skip(1).limit(limit)) {

            var iterator = lines.iterator();

            List<String> lineBatch = new ArrayList<>(LINE_BATCH_SIZE);

            while (iterator.hasNext()) {

                String line = iterator.next();
                lineBatch.add(line);

                if (lineBatch.size() >= LINE_BATCH_SIZE) {
                    List<String> lineBatchCopy = List.copyOf(lineBatch);
                    executor.submit(() -> executeBatch(lineBatchCopy, batchConsumer));
                    lineBatch.clear();
                }
            }

            if (!lineBatch.isEmpty()) {
                executor.submit(() -> executeBatch(lineBatch, batchConsumer));
            }
        } catch (Exception e) {
            throw new Exception("Erro: Arquivo não encontrado.");
        }
    }

    public void readStreamBatchVirtualThreads(String fileName,
                                              long limit,
                                              Consumer<List<Transaction>> batchConsumer)
            throws Exception {

        Path path = Path.of("data", fileName).toAbsolutePath();

        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
             Stream<String> lines = Files.lines(path).skip(1).limit(limit).parallel()) {

            var iterator = lines.iterator();

            List<String> lineBatch = new ArrayList<>(LINE_BATCH_SIZE);

            while (iterator.hasNext()) {

                String line = iterator.next();
                lineBatch.add(line);

                if (lineBatch.size() >= LINE_BATCH_SIZE) {
                    List<String> lineBatchCopy = List.copyOf(lineBatch);
                    executor.submit(() -> executeBatchWithSemaphore(lineBatchCopy, batchConsumer));
                    lineBatch.clear();
                }
            }

            if (!lineBatch.isEmpty()) {
                executor.submit(() -> executeBatchWithSemaphore(lineBatch, batchConsumer));
            }
        } catch (Exception e) {
            throw new Exception("Erro: Arquivo não encontrado.");
        }
    }

    private void executeBatch(List<String> lineBatch, Consumer<List<Transaction>> batchConsumer) {

        List<Transaction> transactionsBatch = getTransactionsBatch(lineBatch);

        batchConsumer.accept(transactionsBatch);
    }

    private void executeBatchWithSemaphore(List<String> lineBatch, Consumer<List<Transaction>> batchConsumer) {

        List<Transaction> transactionsBatch = getTransactionsBatch(lineBatch);

        try {

            semaphore.acquire();

            try {
                batchConsumer.accept(transactionsBatch);
            } finally {
                semaphore.release();
            }
        } catch (InterruptedException e) {
            throw new RuntimeException(e);
        }
    }

    private static List<Transaction> getTransactionsBatch(List<String> lineBatch) {
        return lineBatch.stream()
                .map(line -> {
                    try {
                        return TransactionIngestor.parseToTransactionItem(line.split(",", -1));
                    } catch (IllegalArgumentException e) {
                        IO.println("Erro: " + line + " " + e.getClass().getName() + " " + e.getMessage());
                        return null;
                    }
                })
                .filter(Objects::nonNull)
                .toList();
    }
}
