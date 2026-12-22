package com.pocketiq.parser.persistence;

import java.util.List;

public record SavedStatementSummary(
        boolean inserted,
        Long statementId,
        String bankCode,
        String status,
        int insertedTransactions,
        int skippedActivityRows,
        List<String> warnings,
        boolean duplicate
) {
    public SavedStatementSummary(boolean inserted, Long statementId, String bankCode,
            String status, int insertedTransactions, int skippedActivityRows, List<String> warnings) {
        this(inserted, statementId, bankCode, status, insertedTransactions, skippedActivityRows, warnings, false);
    }
}
