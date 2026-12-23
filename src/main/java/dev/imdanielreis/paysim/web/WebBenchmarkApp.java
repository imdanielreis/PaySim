package dev.imdanielreis.paysim.web;

import dev.imdanielreis.paysim.benchmark.BenchmarkService;
import dev.imdanielreis.paysim.model.BenchmarkResult;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executors;

public class WebBenchmarkApp {

    private static final int PORT = Integer.parseInt(System.getenv().getOrDefault("PORT", "8080"));

    public static void main(String[] args) throws IOException {
        BenchmarkService service = new BenchmarkService();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", PORT), 0);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());

        server.createContext("/", exchange -> handleIndex(exchange));
        server.createContext("/api/status", exchange -> handleStatus(exchange, service));
        server.createContext("/api/run", exchange -> handleRun(exchange, service));
        server.createContext("/api/db/setup", exchange -> handleDbSetup(exchange, service));

        server.start();
        System.out.println("PaySim Benchmark UI rodando em: http://localhost:" + PORT);
        System.out.println("Dataset CSV: " + service.getCsvPath() + " (disponível=" + service.isCsvAvailable() + ")");
    }

    private static void handleIndex(HttpExchange exchange) throws IOException {
        if (!exchange.getRequestURI().getPath().equals("/")) {
            exchange.sendResponseHeaders(404, -1);
            exchange.close();
            return;
        }
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            sendJson(exchange, 405, "{\"error\":\"Method not allowed\"}");
            return;
        }
        byte[] html = loadIndexHtml();
        exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
        exchange.sendResponseHeaders(200, html.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(html);
        }
    }

    private static byte[] loadIndexHtml() throws IOException {
        try (InputStream is = WebBenchmarkApp.class.getResourceAsStream("/public/index.html")) {
            if (is != null) {
                return is.readAllBytes();
            }
        }
        Path local = Path.of("src/main/resources/public/index.html");
        if (Files.exists(local)) {
            return Files.readAllBytes(local);
        }
        throw new IOException("index.html não encontrado.");
    }

    private static void handleStatus(HttpExchange exchange, BenchmarkService service) throws IOException {
        boolean csvAvailable = service.isCsvAvailable();
        boolean dbAvailable = service.isDatabaseAvailable();
        long dbCount = dbAvailable ? service.getDatabaseCount() : -1;

        String json = String.format(Locale.US,
                "{\"csvAvailable\":%s,\"csvPath\":\"%s\",\"dbAvailable\":%s,\"dbCount\":%d,\"javaVersion\":\"%s\"}",
                csvAvailable,
                escapeJson(service.getCsvPath().toString()),
                dbAvailable,
                dbCount,
                escapeJson(System.getProperty("java.version"))
        );
        sendJson(exchange, 200, json);
    }

    private static void handleRun(HttpExchange exchange, BenchmarkService service) throws IOException {
        Map<String, String> params = parseQuery(exchange.getRequestURI().getRawQuery());
        String type = params.getOrDefault("type", "");
        int limit = parseInt(params.get("limit"), 10_000);
        boolean useDb = Boolean.parseBoolean(params.getOrDefault("useDb", "false"));
        int concurrency = parseInt(params.get("concurrency"), 10);

        try {
            if (limit < 1 || limit > 6_362_620) throw new IllegalArgumentException("Volume inválido");
            List<BenchmarkResult> results = switch (type) {
                case "csv-read" -> "bad".equals(params.get("dataset"))
                        ? service.runInvalidCsvBenchmark(limit) : service.runCsvReadBenchmark(limit);
                case "collections" -> service.runCollectionsBenchmark(limit, params.getOrDefault("target", "last"), parseInt(params.get("searches"), 200));
                case "db-connection" -> service.runConnectionBenchmark(limit);
                case "db-insert" -> "duplicate".equals(params.get("scenario"))
                        ? service.runDuplicateBenchmark() : service.runInsertStrategyBenchmark(limit);
                case "concurrency" -> service.runConcurrencyBenchmark(limit, useDb, concurrency);
                default -> throw new IllegalArgumentException("Tipo de benchmark inválido: " + type);
            };
            sendJson(exchange, 200, toJsonArray(results));
        } catch (IllegalArgumentException e) {
            sendJson(exchange, 400, "{\"error\":\"" + escapeJson(e.getMessage()) + "\"}");
        } catch (Exception e) {
            e.printStackTrace();
            sendJson(exchange, 500, "{\"error\":\"" + escapeJson(e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName()) + "\"}");
        }
    }

    private static void handleDbSetup(HttpExchange exchange, BenchmarkService service) throws IOException {
        if (!exchange.getRequestMethod().equals("POST")) {
            exchange.sendResponseHeaders(405, -1);
            exchange.close();
            return;
        }
        try {
            service.setupDatabase();
            sendJson(exchange, 200, "{\"ok\":true,\"message\":\"Tabela e índice verificados com sucesso.\"}");
        } catch (Exception e) {
            sendJson(exchange, 500, "{\"error\":\"" + escapeJson(e.getMessage()) + "\"}");
        }
    }

    private static String toJsonArray(List<BenchmarkResult> results) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < results.size(); i++) {
            BenchmarkResult r = results.get(i);
            if (i > 0) sb.append(',');
            sb.append(String.format(Locale.US,
                    "{\"category\":\"%s\",\"variant\":\"%s\",\"itemsProcessed\":%d,\"durationMs\":%.6f,\"setupMs\":%.6f,\"throughputPerSec\":%.2f,\"details\":\"%s\"}",
                    escapeJson(r.category()),
                    escapeJson(r.variant()),
                    r.itemsProcessed(),
                    r.durationMs(),
                    r.setupMs(),
                    r.throughputPerSec(),
                    escapeJson(r.details())
            ));
        }
        sb.append("]");
        return sb.toString();
    }

    private static void sendJson(HttpExchange exchange, int status, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private static Map<String, String> parseQuery(String query) {
        Map<String, String> map = new HashMap<>();
        if (query == null || query.isBlank()) return map;
        for (String pair : query.split("&")) {
            String[] kv = pair.split("=", 2);
            if (kv.length == 2) {
                map.put(kv[0], kv[1]);
            }
        }
        return map;
    }

    private static int parseInt(String val, int fallback) {
        if (val == null || val.isBlank()) return fallback;
        try {
            return Math.max(1, Integer.parseInt(val));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static String escapeJson(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r");
    }
}
