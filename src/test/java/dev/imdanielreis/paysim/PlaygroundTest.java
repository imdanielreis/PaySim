package dev.imdanielreis.paysim;

import dev.imdanielreis.paysim.benchmark.BenchmarkService;
import dev.imdanielreis.paysim.model.BenchmarkResult;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PlaygroundTest {
    private final BenchmarkService service = new BenchmarkService(Path.of("data/paysim_with_bad_data.csv"));

    @Test
    void invalidRowsChangeTheMeaningOfLimit() throws IOException {
        var first = service.runInvalidCsvBenchmark(3);
        assertTrue(first.stream().allMatch(r -> r.category().equals("csv-read") && r.itemsProcessed() == 3));
        var five = service.runInvalidCsvBenchmark(5);
        assertEquals(List.of(5L, 5L, 3L), five.stream().map(BenchmarkResult::itemsProcessed).toList());
        assertTrue(five.stream().allMatch(r -> r.category().equals("csv-divergent")));
        assertTrue(five.getFirst().details().endsWith("C1000005"));
        assertTrue(five.getLast().details().endsWith("C1000003"));
    }

    @Test
    void searchesCanBeRepeatedWithoutRebuildingTheIndex() throws IOException {
        for (int n : List.of(1, 3, 4, 5, 200)) {
            var results = service.runCollectionsBenchmark(5, "last", n);
            assertTrue(results.stream().allMatch(r -> r.itemsProcessed() == n));
        }
        assertThrows(IllegalArgumentException.class, () -> service.runCollectionsBenchmark(5, "last", 0));
    }
}
