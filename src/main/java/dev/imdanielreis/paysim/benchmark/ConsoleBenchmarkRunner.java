package dev.imdanielreis.paysim.benchmark;

import dev.imdanielreis.paysim.model.BenchmarkResult;

import java.util.List;

public class ConsoleBenchmarkRunner {

    public static void main(String[] args) throws Exception {
        int limit = args.length > 0 ? Integer.parseInt(args[0]) : 100_000;
        BenchmarkService service = new BenchmarkService();

        System.out.println("=== PaySim Console Benchmark (limit=" + limit + ") ===");
        printGroup("1. Leitura CSV", service.runCsvReadBenchmark(limit));
        printGroup("2. Collections (ArrayList vs LinkedList vs HashMap)", service.runCollectionsBenchmark(limit));
        printGroup("3. Concorrência (I/O simulado 12ms/lote)", service.runConcurrencyBenchmark(limit, false));
    }

    private static void printGroup(String title, List<BenchmarkResult> results) {
        System.out.println("\n--- " + title + " ---");
        for (BenchmarkResult r : results) {
            System.out.printf("  %-35s | %9.2f ms | %12.0f ops/s | montagem %.3f ms | %s%n",
                    r.variant(), r.durationMs(), r.throughputPerSec(), r.setupMs(), r.details());
        }
    }
}
