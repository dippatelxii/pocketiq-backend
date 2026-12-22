package com.pocketiq.parser.persistence;

import java.util.List;

public record SavedStatementSummary(
        boolean inserted,
        Long statementId,
        String bankCode,
        String status,
        int insertedTransactions,
        int skippedActivityRows,
        List<String> warnings
) {}