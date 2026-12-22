package com.pocketiq.service;

import com.pocketiq.dto.StatementTransaction;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.pocketiq.service.StatementTestData.date;
import static com.pocketiq.service.StatementTestData.tx;
import static org.assertj.core.api.Assertions.assertThat;

class TransactionCleanerTest {

    private final TransactionCleaner cleaner = new TransactionCleaner();

    @Test
    void countsATransactionFoundInTwoStatementsOnce() {
        TransactionCleaner.Cleaned cleaned = cleaner.clean(List.of(
                tx(1, date(1, 5), "NETFLIX.COM", "-16.99"),
                tx(2, date(1, 5), "Netflix.com", "-16.99")));

        assertThat(cleaned.kept()).hasSize(1);
        assertThat(cleaned.duplicatesRemoved()).isEqualTo(1);
    }

    @Test
    void keepsIdenticalTransactionsWithinOneStatement() {
        // Two coffees on the same day are real; the copy in the overlapping statement is not
        TransactionCleaner.Cleaned cleaned = cleaner.clean(List.of(
                tx(1, date(1, 5), "TIM HORTONS", "-2.50"),
                tx(1, date(1, 5), "TIM HORTONS", "-2.50"),
                tx(2, date(1, 5), "TIM HORTONS", "-2.50")));

        assertThat(cleaned.kept()).hasSize(2);
        assertThat(cleaned.duplicatesRemoved()).isEqualTo(1);
    }

    @Test
    void setsAsideTransfersNamedInTheDescription() {
        TransactionCleaner.Cleaned cleaned = cleaner.clean(List.of(
                tx(1, date(1, 3), "ONLINE BANKING TRANSFER - 4521", "-200.00"),
                tx(1, date(1, 4), "Transfer to savings", "-50.00"),
                tx(2, date(1, 4), "TFR FR 00123 CHEQUING", "50.00"),
                tx(1, date(1, 6), "WALMART #1234", "-45.00")));

        assertThat(cleaned.transfers()).extracting(StatementTransaction::description)
                .containsExactly("ONLINE BANKING TRANSFER - 4521", "Transfer to savings", "TFR FR 00123 CHEQUING");
        assertThat(cleaned.kept()).extracting(StatementTransaction::description).containsExactly("WALMART #1234");
    }

    @Test
    void neverTreatsAnETransferToSomeoneAsATransfer() {
        // Rent is often paid by e-Transfer: that is real spending
        TransactionCleaner.Cleaned cleaned = cleaner.clean(List.of(
                tx(1, date(1, 1), "E-TRANSFER SENT JOHN SMITH", "-900.00"),
                tx(1, date(1, 2), "INTERAC e-Transfer to Jane", "-40.00"),
                tx(2, date(1, 1), "E-TRANSFER RECEIVED JOHN SMITH TRANSFER", "900.00")));

        assertThat(cleaned.transfers()).isEmpty();
        assertThat(cleaned.kept()).hasSize(3);
    }

    @Test
    void pairsTheSameAmountMovingBetweenTwoStatements() {
        TransactionCleaner.Cleaned cleaned = cleaner.clean(List.of(
                tx(1, date(1, 10), "TRANSFER 7731", "-300.00"),
                tx(2, date(1, 12), "DEPOSIT", "300.00"),
                // Same amount, but neither mentions a transfer: a purchase and a paycheque
                tx(1, date(1, 10), "WALMART", "-50.00"),
                tx(2, date(1, 10), "PAYROLL", "50.00"),
                // Too far apart
                tx(1, date(1, 20), "TRANSFER 8812", "-75.00"),
                tx(2, date(1, 25), "DEPOSIT", "75.00")));

        assertThat(cleaned.transfers()).extracting(StatementTransaction::description)
                .containsExactly("TRANSFER 7731", "DEPOSIT");
        assertThat(cleaned.kept()).hasSize(4);
    }

    @Test
    void doesNotPairWithinTheSameStatement() {
        TransactionCleaner.Cleaned cleaned = cleaner.clean(List.of(
                tx(1, date(1, 10), "TRANSFER 7731", "-300.00"),
                tx(1, date(1, 11), "DEPOSIT", "300.00")));

        assertThat(cleaned.transfers()).isEmpty();
    }
}
