package dev.imdanielreis.paysim;

import dev.imdanielreis.paysim.benchmark.BenchmarkService;
import dev.imdanielreis.paysim.ingestor.CsvTransactionIngestor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class BenchmarkTest {
    @TempDir Path dir;

    private Path sample() throws IOException {
        return Files.writeString(dir.resolve("sample.csv"), """
                header
                1,PAYMENT,30,Alice,120,90,Bruno,0,30,0,0
                1,PAYMENT,50,Bruno,50,0,Alice,90,140,0,0
                1,PAYMENT,90,Alice,140,50,Bruno,0,90,0,0
                """);
    }

    @Test
    void lastOriginCanMatchFirstRow() throws Exception {
        var service = new BenchmarkService(sample());
        for (var result : service.runCollectionsBenchmark(3, "last")) {
            assertTrue(result.details().contains("posição 1 de 3"));
            assertEquals(200, result.itemsProcessed());
        }
        for (var result : service.runCollectionsBenchmark(3, "missing")) {
            assertTrue(result.details().contains("Chave ausente"));
        }
    }

    @Test
    void countsPartialBatchAndCapsConcurrency() throws Exception {
        var file = sample();
        var service = new BenchmarkService(file);
        for (var result : service.runConcurrencyBenchmark(3, false, 140)) {
            assertEquals(3, result.itemsProcessed());
            assertFalse(result.variant().contains("140"));
        }
        var ingestor = new CsvTransactionIngestor();
        var batches = new AtomicInteger();
        assertEquals(3, ingestor.processBatchesWithPlatformThreads(file, 10, 2, 2,
                batch -> batches.incrementAndGet()));
        assertEquals(2, batches.get());
        assertEquals(3, ingestor.processBatchesWithVirtualThreads(file, 10, 2, 2,
                batch -> batches.incrementAndGet()));
        assertEquals(4, batches.get());
    }

    @Test
    void stopsBeforeNextSubmissionAfterFailureAtLimitOne() throws Exception {
        var ingestor = new CsvTransactionIngestor();
        var started = new AtomicInteger();
        var file = sample();
        var error = assertThrows(IOException.class, () ->
                ingestor.processBatchesWithVirtualThreads(file, 3, 1, 1, batch -> {
                    started.incrementAndGet();
                    throw new IllegalStateException("falha");
                }));
        assertInstanceOf(IllegalStateException.class, error.getCause());
        assertEquals(1, started.get());
    }
}
