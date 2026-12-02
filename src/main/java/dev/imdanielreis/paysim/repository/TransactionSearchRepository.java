package dev.imdanielreis.paysim.repository;

import dev.imdanielreis.paysim.model.Transaction;

import java.util.Optional;

public interface TransactionSearchRepository {
    void save(Transaction transaction);
    Optional<Transaction> findByName(String nameOrig);
    int size();
}
