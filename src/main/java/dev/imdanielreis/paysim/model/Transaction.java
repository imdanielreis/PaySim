package dev.imdanielreis.paysim.model;

import java.math.BigDecimal;
import java.util.Objects;

public record Transaction(
        int step,
        TransactionType type,
        BigDecimal amount,
        String nameOrig,
        BigDecimal oldBalanceOrg,
        BigDecimal newBalanceOrig,
        String nameDest,
        BigDecimal oldBalanceDest,
        BigDecimal newBalanceDest,
        boolean isFraud,
        boolean isFlaggedFraud
) {
    public Transaction {
        Objects.requireNonNull(type, "type cannot be null");
        Objects.requireNonNull(amount, "amount cannot be null");
        Objects.requireNonNull(nameOrig, "nameOrig cannot be null");
        Objects.requireNonNull(oldBalanceOrg, "oldBalanceOrg cannot be null");
        Objects.requireNonNull(newBalanceOrig, "newBalanceOrig cannot be null");
        Objects.requireNonNull(nameDest, "nameDest cannot be null");
        Objects.requireNonNull(oldBalanceDest, "oldBalanceDest cannot be null");
        Objects.requireNonNull(newBalanceDest, "newBalanceDest cannot be null");

        if (step < 1) {
            throw new IllegalArgumentException("step must be >= 1: " + step);
        }
        if (nameOrig.isEmpty()) {
            throw new IllegalArgumentException("nameOrig cannot be empty");
        }

        validateNonNegative(amount, "amount");
        validateNonNegative(oldBalanceOrg, "oldBalanceOrg");
        validateNonNegative(newBalanceOrig, "newBalanceOrig");
        validateNonNegative(oldBalanceDest, "oldBalanceDest");
        validateNonNegative(newBalanceDest, "newBalanceDest");
    }

    private static void validateNonNegative(BigDecimal value, String field) {
        if (value.signum() < 0) {
            throw new IllegalArgumentException(field + " must be non-negative: " + value);
        }
    }
}
