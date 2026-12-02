package dev.imdanielreis.paysim;

import dev.imdanielreis.paysim.analysis.FraudAnalyzer;
import dev.imdanielreis.paysim.benchmark.BenchmarkService;
import dev.imdanielreis.paysim.database.ConnectionProvider;
import dev.imdanielreis.paysim.database.DirectConnectionProvider;
import dev.imdanielreis.paysim.database.PooledConnectionProvider;
import dev.imdanielreis.paysim.database.TransactionJdbcRepository;
import dev.imdanielreis.paysim.ingestor.CsvTransactionIngestor;
import dev.imdanielreis.paysim.model.BenchmarkResult;
import dev.imdanielreis.paysim.model.StatisticsReport;
import dev.imdanielreis.paysim.model.Transaction;
import dev.imdanielreis.paysim.web.WebBenchmarkApp;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.List;

/**
 * Ponto de entrada experimental no estilo "begin / end":
 * descomente o bloco desejado para executar e testar cada rotina isoladamente na IDE.
 */
public class Main {

    public static void main(String[] args) throws Exception {
        BenchmarkService service = new BenchmarkService();
        Path csvPath = service.getCsvPath();
        CsvTransactionIngestor ingestor = new CsvTransactionIngestor();
        int limit = 10_000;

        // begin Análise de Fraudes (ativo por padrão)
//        List<Transaction> transactions = ingestor.readWithWhile(csvPath, limit);
//        FraudAnalyzer.FraudSummary summary = new FraudAnalyzer(transactions).analyze();
//        System.out.println("=== Resumo de Fraudes (" + transactions.size() + " transações) ===");
//        System.out.println("Fraudes encontradas: " + summary.fraudCount());
//        System.out.println("Prejuízo total:      " + summary.totalLoss().toPlainString());
//        System.out.println("Top 3 valores:       " + summary.topThreeAmounts().stream().map(BigDecimal::toPlainString).toList());
//        System.out.println("Top 5 suspeitos:     " + summary.topFiveSuspects());
//        System.out.println("Por tipo:            " + summary.fraudsByType());
        // end Análise de Fraudes

        // begin Leitura de CSV (while vs Stream vs Parallel Stream)
        /*
        printResults("Leitura CSV", service.runCsvReadBenchmark(limit));
        */
        // end Leitura de CSV

        // begin Estruturas em Memória (ArrayList vs LinkedList vs HashMap)
        /*
        printResults("Collections", service.runCollectionsBenchmark(limit));
        */
        // end Estruturas em Memória

        // begin Relatório Estatístico no CSV completo (Stream vs Parallel)
        /*
        StatisticsReport report = ingestor.generateReport(csvPath, true);
        System.out.println("Relatório: " + report);
        */
        // end Relatório Estatístico

        // begin Conexão JDBC: Direta vs Pool (requer MySQL ativo via docker compose up -d)
        /*
        service.setupDatabase();
        printResults("Conexão JDBC", service.runConnectionBenchmark(2_000));
        */
        // end Conexão JDBC

        // begin Inserção SQL: Unitária vs Batch (requer MySQL ativo)
        /*
        service.setupDatabase();
        printResults("Inserção SQL", service.runInsertStrategyBenchmark(limit));
        */
        // end Inserção SQL

        // begin Busca por name_orig direto no MySQL (requer MySQL ativo)
        /*
        try (ConnectionProvider pool = new PooledConnectionProvider(
                TransactionJdbcRepository.DEFAULT_URL,
                TransactionJdbcRepository.DEFAULT_USER,
                TransactionJdbcRepository.DEFAULT_PASSWORD,
                5
        )) {
            TransactionJdbcRepository repo = new TransactionJdbcRepository(pool);
            System.out.println(repo.findByName("C1231006815"));
        }
        */
        // end Busca por name_orig

        // begin Concorrência: Sequencial vs Platform Threads vs Virtual Threads
        /*
        boolean useMysql = false; // mude para true para gravar no MySQL
        int semaphoreLimit = 80;
        printResults("Concorrência", service.runConcurrencyBenchmark(limit, useMysql, semaphoreLimit));
        */
        // end Concorrência

        // begin Subir Painel Web (http://localhost:8080)
        /*
        WebBenchmarkApp.main(args);
        */
        // end Subir Painel Web
    }

    private static void printResults(String title, List<BenchmarkResult> results) {
        System.out.println("\n=== " + title + " ===");
        for (BenchmarkResult r : results) {
            System.out.printf("  %-35s | %6d ops | %9.2f ms | %10.0f ops/s | %s%n",
                    r.variant(), r.itemsProcessed(), r.durationMs(), r.throughputPerSec(), r.details());
        }
    }
}
