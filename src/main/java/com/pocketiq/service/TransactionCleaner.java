package com.pocketiq.service;

import com.pocketiq.dto.StatementTransaction;
import org.springframework.stereotype.Component;

import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Prepares statement transactions for analysis, in two steps:
 *
 * 1. Duplicates: two uploaded statements can cover the same days, so a transaction found in more
 *    than one statement is kept once. Identical transactions within one statement are real (two
 *    coffees on the same day) and are all kept.
 * 2. Transfers between the student's own accounts, such as chequing to savings, are set aside:
 *    they move money without spending it. A transaction is a transfer when its description says
 *    so, or when the same amount leaves one statement and arrives in another within three days
 *    and one of the two descriptions mentions a transfer. Interac e-Transfers go to other people,
 *    for example a landlord, so they are never treated as transfers.
 */
@Component
public class TransactionCleaner {

    static final int PAIR_WINDOW_DAYS = 3;

    private static final Pattern E_TRANSFER = Pattern.compile(
            "\\bE-?\\s?TRANSFER|\\bE-?\\s?TFR|VIREMENT\\s+INTERAC|AUTODEPOSIT", Pattern.CASE_INSENSITIVE);

    private static final Pattern OWN_ACCOUNT_TRANSFER = Pattern.compile(
            "\\b(?:TRANSFER|TFR|XFER|TRSF)\\s*(?:TO|FROM|FR)\\b"
                    + "|\\b(?:ONLINE|INTERNET|MOBILE)\\s+(?:BANKING\\s+)?(?:TRANSFER|TFR)\\b"
                    + "|\\b(?:MB|WWW|PC)\\s*-?\\s*(?:TRANSFER|TFR)\\b"
                    + "|\\b(?:TO|FROM)\\s+(?:MY\\s+)?(?:SAVINGS|CHEQUING|CHECKING|TFSA)\\b"
                    + "|\\bVIREMENT\\s+ENTRE\\s+COMPTES\\b",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern MENTIONS_TRANSFER = Pattern.compile(
            "\\b(?:TRANSFER|TFR|XFER|TRSF|VIREMENT)\\b", Pattern.CASE_INSENSITIVE);

    /** What is left to analyse, what was set aside as transfers, and how many duplicates were dropped. */
    public record Cleaned(List<StatementTransaction> kept, List<StatementTransaction> transfers, int duplicatesRemoved) {
    }

    public Cleaned clean(List<StatementTransaction> transactions) {
        List<StatementTransaction> unique = removeDuplicates(transactions);
        Set<StatementTransaction> transfers = new HashSet<>();

        for (StatementTransaction tx : unique) {
            if (!isETransfer(tx) && OWN_ACCOUNT_TRANSFER.matcher(tx.description()).find()) {
                transfers.add(tx);
            }
        }
        pairTransfers(unique, transfers);

        List<StatementTransaction> kept = new ArrayList<>();
        List<StatementTransaction> setAside = new ArrayList<>();
        for (StatementTransaction tx : unique) {
            (transfers.contains(tx) ? setAside : kept).add(tx);
        }
        return new Cleaned(List.copyOf(kept), List.copyOf(setAside), transactions.size() - unique.size());
    }

    /** Keeps, for each date, description and amount, the copies from the statement holding the most of them. */
    private static List<StatementTransaction> removeDuplicates(List<StatementTransaction> transactions) {
        Map<String, Map<Long, List<StatementTransaction>>> byKey = new LinkedHashMap<>();
        for (StatementTransaction tx : transactions) {
            String key = tx.date() + "|" + tx.description().toUpperCase(Locale.CANADA).replaceAll("\\s+", " ")
                    + "|" + tx.amount().stripTrailingZeros().toPlainString();
            byKey.computeIfAbsent(key, k -> new LinkedHashMap<>())
                    .computeIfAbsent(tx.statementId(), k -> new ArrayList<>())
                    .add(tx);
        }
        List<StatementTransaction> unique = new ArrayList<>();
        for (Map<Long, List<StatementTransaction>> copiesByStatement : byKey.values()) {
            List<StatementTransaction> most = List.of();
            for (List<StatementTransaction> copies : copiesByStatement.values()) {
                if (copies.size() > most.size()) {
                    most = copies;
                }
            }
            unique.addAll(most);
        }
        unique.sort((a, b) -> a.date().equals(b.date()) ? Long.compare(a.id(), b.id()) : a.date().compareTo(b.date()));
        return unique;
    }

    /**
     * Marks a withdrawal and a deposit of the same amount in different statements, a few days apart.
     * A withdrawal already marked by its description still finds its other half, so the money
     * arriving in savings is not counted as income. Each transaction is paired at most once.
     */
    private static void pairTransfers(List<StatementTransaction> transactions, Set<StatementTransaction> transfers) {
        Set<StatementTransaction> paired = new HashSet<>();
        for (StatementTransaction out : transactions) {
            if (!out.isWithdrawal() || isETransfer(out)) {
                continue;
            }
            for (StatementTransaction in : transactions) {
                if (in.isWithdrawal() || paired.contains(in) || isETransfer(in)
                        || in.statementId().equals(out.statementId())
                        || in.amount().compareTo(out.amount().negate()) != 0
                        || Math.abs(ChronoUnit.DAYS.between(out.date(), in.date())) > PAIR_WINDOW_DAYS) {
                    continue;
                }
                if (transfers.contains(out) || MENTIONS_TRANSFER.matcher(out.description()).find()
                        || MENTIONS_TRANSFER.matcher(in.description()).find()) {
                    transfers.add(out);
                    transfers.add(in);
                    paired.add(in);
                    break;
                }
            }
        }
    }

    static boolean isETransfer(StatementTransaction tx) {
        return isETransfer(tx.description());
    }

    static boolean isETransfer(String description) {
        return E_TRANSFER.matcher(description).find();
    }
}
