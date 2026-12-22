package com.pocketiq.repository;

import com.pocketiq.dto.StatementTransaction;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.List;

/**
 * Reads the transactions saved by the statement upload. The upload stores the user as the login
 * name, which is the email, so transactions are looked up by email. Rows without a date or an
 * amount cannot be placed in time or counted, so they are not returned.
 */
@Repository
public class StatementTransactionReader {

    private final JdbcTemplate jdbcTemplate;

    public StatementTransactionReader(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<StatementTransaction> findForUser(String email) {
        return jdbcTemplate.query(
                """
                SELECT id, statement_id, tx_date, description, withdrawals, deposits
                FROM bank_statement_transactions
                WHERE user_id = ? AND tx_date IS NOT NULL
                ORDER BY tx_date ASC, id ASC
                """,
                (rs, rowNum) -> {
                    BigDecimal deposit = rs.getBigDecimal("deposits");
                    BigDecimal withdrawal = rs.getBigDecimal("withdrawals");
                    BigDecimal amount = (deposit == null ? BigDecimal.ZERO : deposit)
                            .subtract(withdrawal == null ? BigDecimal.ZERO : withdrawal);
                    String description = rs.getString("description");
                    return new StatementTransaction(
                            rs.getLong("id"),
                            rs.getLong("statement_id"),
                            rs.getDate("tx_date").toLocalDate(),
                            description == null || description.isBlank() ? "(No description)" : description.trim(),
                            amount);
                },
                email
        ).stream().filter(tx -> tx.amount().signum() != 0).toList();
    }
}
