package dev.imdanielreis.paysim.model;

import java.math.BigDecimal;

public record StatisticsReport(long totalTransactions, long totalFrauds, BigDecimal totalAmount) {

    public static final StatisticsReport ZERO = new StatisticsReport(0, 0, BigDecimal.ZERO);

    public StatisticsReport add(Transaction tx) {
        return new StatisticsReport(
                totalTransactions + 1,
                totalFrauds + (tx.isFraud() ? 1 : 0),
                totalAmount.add(tx.amount())
        );
    }

    public StatisticsReport merge(StatisticsReport other) {
        return new StatisticsReport(
                totalTransactions + other.totalTransactions,
                totalFrauds + other.totalFrauds,
                totalAmount.add(other.totalAmount)
        );
    }
}
