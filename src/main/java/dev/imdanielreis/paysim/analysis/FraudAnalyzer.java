package dev.imdanielreis.paysim.analysis;

import dev.imdanielreis.paysim.model.Transaction;
import dev.imdanielreis.paysim.model.TransactionType;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

public class FraudAnalyzer {

    public record FraudSummary(
            long fraudCount,
            BigDecimal totalLoss,
            List<BigDecimal> topThreeAmounts,
            List<String> topFiveSuspects,
            Map<TransactionType, Long> fraudsByType
    ) {}

    private final List<Transaction> transactions;

    public FraudAnalyzer(List<Transaction> transactions) {
        this.transactions = Objects.requireNonNull(transactions);
    }

    public FraudSummary analyze() {
        List<Transaction> frauds = transactions.stream()
                .filter(Transaction::isFraud)
                .toList();

        List<BigDecimal> topThree = frauds.stream()
                .map(Transaction::amount)
                .sorted(Comparator.reverseOrder())
                .limit(3)
                .toList();

        List<String> topFiveSuspects = frauds.stream()
                .sorted(Comparator.comparing(Transaction::amount).reversed())
                .map(Transaction::nameOrig)
                .distinct()
                .limit(5)
                .toList();

        BigDecimal totalLoss = frauds.stream()
                .map(Transaction::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        Map<TransactionType, Long> byType = frauds.stream()
                .collect(Collectors.groupingBy(Transaction::type, Collectors.counting()));

        return new FraudSummary(frauds.size(), totalLoss, topThree, topFiveSuspects, byType);
    }
}
