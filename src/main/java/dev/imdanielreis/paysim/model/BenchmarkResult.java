package dev.imdanielreis.paysim.model;

public record BenchmarkResult(
        String category,
        String variant,
        long itemsProcessed,
        double durationMs,
        double throughputPerSec,
        String details
) {
    public static BenchmarkResult of(String category, String variant, long itemsProcessed, long durationNs, String details) {
        double durationMs = durationNs / 1_000_000.0;
        double seconds = durationNs / 1_000_000_000.0;
        double throughput = seconds > 0 ? itemsProcessed / seconds : 0.0;
        return new BenchmarkResult(category, variant, itemsProcessed, durationMs, throughput, details);
    }
}
