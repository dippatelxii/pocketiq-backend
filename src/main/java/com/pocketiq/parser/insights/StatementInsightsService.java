package com.pocketiq.parser.insights;

import com.pocketiq.parser.insights.StatementInsightsResponse.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.regex.Pattern;

@Service
public class StatementInsightsService {

    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final long MAX_DENSE_DAYS = 400;

    private static final Pattern PAYROLL_PATTERN = Pattern.compile(
            "(?:PAYROLL|DIRECT\\s*DEP|SALARY|WAGE|EI\\s+PAYMENT|CPP|OAS|CCB|GST|BENEFIT|AUTODEPOSIT|E-TRANSFER\\s*(?:RCVD|RECEIVED))",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern ETRANSFER_PATTERN = Pattern.compile(
            "(?:e-?transfer|interac\\s+e-?tfr|virement\\s+interac)",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern VISA_CARD_PATTERN = Pattern.compile(
            "(?:visa\\s+debit|mastercard|card\\s+purchase)",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern INTERAC_DEBIT_PATTERN = Pattern.compile(
            "(?:contactless\\s+interac|interac\\s+purchase|debit\\s+purchase|pos\\s+purchase)",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern BILL_PAD_PATTERN = Pattern.compile(
            "(?:bill\\s+payment|pre-?auth|\\bpad\\b|hydro|utility|rent|insurance|phone|internet|tuition)",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern ATM_PATTERN = Pattern.compile(
            "(?:\\batm\\b|\\babm\\b|cash\\s+withdrawal)",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern FEE_PATTERN = Pattern.compile(
            "(?:\\bfee\\b|service\\s+charge|overdraft|\\bnsf\\b|monthly\\s+plan)",
            Pattern.CASE_INSENSITIVE
    );

    // Description normalization patterns for recurring merchant/recipient grouping
    private static final Pattern REF_CODE_PATTERN = Pattern.compile("\\s*-\\s*\\d{3,6}\\b");
    private static final Pattern TEMP_AUTH_PATTERN = Pattern.compile("\\*Temp\\s+Auth", Pattern.CASE_INSENSITIVE);
    private static final Pattern STORE_NUM_PATTERN = Pattern.compile("#\\d+\\b");
    private static final Pattern ETRANSFER_TOKEN_PATTERN = Pattern.compile("\\s+[A-Z0-9]{6}$");
    private static final Pattern MIXED_TOKEN_PATTERN = Pattern.compile("\\s+(?=[A-Z0-9]*\\d)(?=[A-Z0-9]*[A-Z])[A-Z0-9]{5,12}$");

    private final JdbcTemplate jdbcTemplate;

    public StatementInsightsService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public Optional<StatementInsightsResponse> buildInsights(String userId, Long requestedStatementId) {
        List<StatementRow> statements = jdbcTemplate.query(
                """
                SELECT s.id, s.bank_code, s.parse_status AS status, s.opening_balance, s.total_deposits,
                    s.total_withdrawals, s.closing_balance,
                    MIN(a.tx_date) AS min_date, MAX(a.tx_date) AS max_date
                FROM bank_statements s
                LEFT JOIN bank_statement_transactions a ON a.statement_id = s.id AND a.user_id = s.user_id
                WHERE s.user_id = ?
                GROUP BY s.id, s.bank_code, s.parse_status, s.opening_balance, s.total_deposits,
                    s.total_withdrawals, s.closing_balance, s.created_at
                ORDER BY s.created_at DESC, s.id DESC
                """,
                (rs, rowNum) -> {
                    Date minD = rs.getDate("min_date");
                    Date maxD = rs.getDate("max_date");
                    return new StatementRow(
                            rs.getLong("id"),
                            rs.getString("bank_code"),
                            rs.getString("status"),
                            rs.getBigDecimal("opening_balance"),
                            rs.getBigDecimal("total_deposits"),
                            rs.getBigDecimal("total_withdrawals"),
                            rs.getBigDecimal("closing_balance"),
                            minD != null ? minD.toLocalDate() : null,
                            maxD != null ? maxD.toLocalDate() : null
                    );
                },
                userId
        );

        if (statements.isEmpty()) {
            return Optional.of(StatementInsightsResponse.empty());
        }

        StatementRow selected;
        if (requestedStatementId != null) {
            selected = statements.stream()
                    .filter(s -> s.id().equals(requestedStatementId))
                    .findFirst()
                    .orElse(null);
            if (selected == null) {
                return Optional.empty();
            }
        } else {
            selected = statements.get(0);
        }

        List<StatementOption> options = statements.stream()
                .map(s -> new StatementOption(
                        s.id(), s.bankCode(), s.status(), s.minDate(), s.maxDate(), s.closingBalance()
                ))
                .toList();

        List<ActivityRow> rows = jdbcTemplate.query(
                """
                SELECT id,
                    tx_date AS transaction_date,
                    description,
                    withdrawals AS withdrawal,
                    deposits AS deposit,
                    balance
                FROM bank_statement_transactions
                WHERE statement_id = ? AND user_id = ?
                ORDER BY tx_date ASC, id ASC
                """,
                (rs, rowNum) -> {
                    Date txDate = rs.getDate("transaction_date");
                    String desc = rs.getString("description");
                    return new ActivityRow(
                            rs.getLong("id"),
                            txDate != null ? txDate.toLocalDate() : null,
                            (desc == null || desc.isBlank()) ? "(No description)" : desc.trim(),
                            rs.getBigDecimal("withdrawal"),
                            rs.getBigDecimal("deposit"),
                            rs.getBigDecimal("balance")
                    );
                },
                selected.id(),
                userId
        );

        // 1. Totals, Net Cash Flow & Savings Rate
        BigDecimal totalDeposits = BigDecimal.ZERO;
        BigDecimal totalWithdrawals = BigDecimal.ZERO;
        int depositCount = 0;
        int withdrawalCount = 0;

        List<ActivityRow> deposits = new ArrayList<>();
        List<ActivityRow> withdrawals = new ArrayList<>();

        for (ActivityRow r : rows) {
            if (isPositive(r.deposit())) {
                totalDeposits = totalDeposits.add(r.deposit());
                depositCount++;
                deposits.add(r);
            }
            if (isPositive(r.withdrawal())) {
                totalWithdrawals = totalWithdrawals.add(r.withdrawal());
                withdrawalCount++;
                withdrawals.add(r);
            }
        }

        BigDecimal netCashFlow = totalDeposits.subtract(totalWithdrawals);
        BigDecimal savingsRatePct = pct(netCashFlow, totalDeposits, 1);
        CashFlowSummary cashFlow = new CashFlowSummary(
                scale2(totalDeposits), scale2(totalWithdrawals), scale2(netCashFlow), savingsRatePct
        );

        // 2. Statement Reconciliation Check
        boolean canReconcile = selected.openingBalance() != null && selected.closingBalance() != null;
        BigDecimal calcClosing = canReconcile
                ? scale2(selected.openingBalance().add(totalDeposits).subtract(totalWithdrawals))
                : null;
        BigDecimal variance = canReconcile
                ? scale2(selected.closingBalance().subtract(calcClosing))
                : null;
        Boolean reconciled = canReconcile
                ? variance.compareTo(BigDecimal.ZERO) == 0
                : null;
        ReconciliationCheck reconciliation = new ReconciliationCheck(
                canReconcile,
                reconciled,
                scaleNullable2(selected.openingBalance()),
                scaleNullable2(selected.closingBalance()),
                calcClosing,
                variance
        );

        // Period dates
        LocalDate periodStart = rows.stream()
                .map(ActivityRow::date).filter(d -> d != null)
                .min(Comparator.naturalOrder()).orElse(null);
        LocalDate periodEnd = rows.stream()
                .map(ActivityRow::date).filter(d -> d != null)
                .max(Comparator.naturalOrder()).orElse(null);

        // 3. Running Balance Trajectory
        BalanceTrajectory trajectory = buildBalanceTrajectory(selected, rows);

        // 4. Income Breakdown (Payroll/Recurring vs Other)
        IncomeBreakdown incomeBreakdown = buildIncomeBreakdown(deposits, totalDeposits);

        // 5. Spending by Payment Method / Type
        List<PaymentTypeBreakdown> spendingByType = buildSpendingByType(withdrawals, totalWithdrawals);

        // 6. Largest Single Inflow & Outflow
        ExtremeTransactions extremes = buildExtremes(deposits, totalDeposits, withdrawals, totalWithdrawals);

        // 7. Concentration (Top 3 Withdrawals & Peak Spending Day)
        ConcentrationSummary concentration = buildConcentration(withdrawals, totalWithdrawals);

        // 8. Daily Burn Rate, Coverage Ratio & Cash Runway
        long periodDays = (periodStart != null && periodEnd != null)
                ? ChronoUnit.DAYS.between(periodStart, periodEnd) + 1
                : 0;
        BigDecimal avgDailySpend = periodDays > 0
                ? totalWithdrawals.divide(BigDecimal.valueOf(periodDays), 2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal avgWithdrawalSize = withdrawalCount > 0
                ? totalWithdrawals.divide(BigDecimal.valueOf(withdrawalCount), 2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        BigDecimal inflowToOutflowRatio = isPositive(totalWithdrawals)
                ? totalDeposits.divide(totalWithdrawals, 2, RoundingMode.HALF_UP)
                : null;
        BigDecimal closingRef = trajectory.closingBalance() != null ? trajectory.closingBalance() : selected.closingBalance();
        Integer runwayDays = (closingRef != null && isPositive(closingRef) && isPositive(avgDailySpend))
                ? closingRef.divide(avgDailySpend, 0, RoundingMode.DOWN).intValue()
                : null;
        BurnRateSummary burnRate = new BurnRateSummary(
                periodDays, avgDailySpend, avgWithdrawalSize, inflowToOutflowRatio, runwayDays
        );

        // 9. Recurring Merchants / Recipients (2+ withdrawals)
        List<RecurringCounterparty> recurring = buildRecurringCounterparties(withdrawals);

        // 10. Activity Cadence & Daily Net Cash Flow
        ActivityCadence cadence = buildActivityCadence(rows, periodStart, periodEnd, periodDays);

        StatementMeta meta = new StatementMeta(
                selected.id(), selected.bankCode(), selected.status(),
                periodStart, periodEnd, rows.size(), depositCount, withdrawalCount
        );

        return Optional.of(new StatementInsightsResponse(
                true, options, meta, cashFlow, reconciliation, trajectory,
                incomeBreakdown, spendingByType, extremes, concentration,
                burnRate, recurring, cadence
        ));
    }

    private BalanceTrajectory buildBalanceTrajectory(StatementRow selected, List<ActivityRow> rows) {
        BigDecimal startBal = selected.openingBalance();
        if (startBal == null && !rows.isEmpty()) {
            ActivityRow first = rows.get(0);
            if (first.balance() != null) {
                startBal = first.balance()
                        .subtract(nz(first.deposit()))
                        .add(nz(first.withdrawal()));
            }
        }

        BigDecimal running = startBal;
        BigDecimal high = startBal;
        LocalDate highDate = (startBal != null && !rows.isEmpty()) ? rows.get(0).date() : null;
        BigDecimal low = startBal;
        LocalDate lowDate = (startBal != null && !rows.isEmpty()) ? rows.get(0).date() : null;

        Map<LocalDate, BigDecimal> endOfDay = new TreeMap<>();
        for (ActivityRow r : rows) {
            if (r.balance() != null) {
                running = r.balance();
            } else if (running != null) {
                running = running.add(nz(r.deposit())).subtract(nz(r.withdrawal()));
            }
            if (running != null && r.date() != null) {
                endOfDay.put(r.date(), scale2(running));
                if (high == null || running.compareTo(high) > 0) {
                    high = running;
                    highDate = r.date();
                }
                if (low == null || running.compareTo(low) < 0) {
                    low = running;
                    lowDate = r.date();
                }
            }
        }

        List<BalancePoint> series = new ArrayList<>();
        endOfDay.forEach((d, b) -> series.add(new BalancePoint(d, b)));

        BigDecimal closing = selected.closingBalance() != null ? selected.closingBalance() : running;
        BigDecimal netChange = (startBal != null && closing != null) ? scale2(closing.subtract(startBal)) : null;

        return new BalanceTrajectory(
                scaleNullable2(startBal),
                scaleNullable2(closing),
                scaleNullable2(high),
                highDate,
                scaleNullable2(low),
                lowDate,
                netChange,
                series
        );
    }

    private IncomeBreakdown buildIncomeBreakdown(List<ActivityRow> deposits, BigDecimal totalDeposits) {
        int payrollCount = 0;
        BigDecimal payrollTotal = BigDecimal.ZERO;
        int otherCount = 0;
        BigDecimal otherTotal = BigDecimal.ZERO;

        for (ActivityRow r : deposits) {
            if (PAYROLL_PATTERN.matcher(r.description()).find()) {
                payrollCount++;
                payrollTotal = payrollTotal.add(r.deposit());
            } else {
                otherCount++;
                otherTotal = otherTotal.add(r.deposit());
            }
        }

        return new IncomeBreakdown(
                new IncomeGroup(
                        "Payroll / Recurring Deposits",
                        payrollCount,
                        scale2(payrollTotal),
                        payrollCount > 0 ? payrollTotal.divide(BigDecimal.valueOf(payrollCount), 2, RoundingMode.HALF_UP) : scale2(BigDecimal.ZERO),
                        pct(payrollTotal, totalDeposits, 1)
                ),
                new IncomeGroup(
                        "Other Deposits & Transfers",
                        otherCount,
                        scale2(otherTotal),
                        otherCount > 0 ? otherTotal.divide(BigDecimal.valueOf(otherCount), 2, RoundingMode.HALF_UP) : scale2(BigDecimal.ZERO),
                        pct(otherTotal, totalDeposits, 1)
                )
        );
    }

    private List<PaymentTypeBreakdown> buildSpendingByType(List<ActivityRow> withdrawals, BigDecimal totalWithdrawals) {
        Map<String, List<BigDecimal>> grouped = new LinkedHashMap<>();
        for (ActivityRow r : withdrawals) {
            String type = classifyPaymentType(r.description());
            grouped.computeIfAbsent(type, k -> new ArrayList<>()).add(r.withdrawal());
        }

        List<PaymentTypeBreakdown> result = new ArrayList<>();
        for (Map.Entry<String, List<BigDecimal>> entry : grouped.entrySet()) {
            BigDecimal sum = entry.getValue().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
            result.add(new PaymentTypeBreakdown(
                    entry.getKey(),
                    entry.getValue().size(),
                    scale2(sum),
                    pct(sum, totalWithdrawals, 1)
            ));
        }
        result.sort(Comparator.comparing(PaymentTypeBreakdown::total).reversed());
        return result;
    }

    private String classifyPaymentType(String desc) {
        if (ETRANSFER_PATTERN.matcher(desc).find()) return "Interac e-Transfer";
        if (VISA_CARD_PATTERN.matcher(desc).find()) return "Visa / Card Purchase";
        if (INTERAC_DEBIT_PATTERN.matcher(desc).find()) return "Contactless / Interac Debit";
        if (BILL_PAD_PATTERN.matcher(desc).find()) return "Bill / Pre-Authorized";
        if (ATM_PATTERN.matcher(desc).find()) return "ATM / Cash";
        if (FEE_PATTERN.matcher(desc).find()) return "Fees & Charges";
        return "Other Withdrawal";
    }

    private ExtremeTransactions buildExtremes(
            List<ActivityRow> deposits, BigDecimal totalDeposits,
            List<ActivityRow> withdrawals, BigDecimal totalWithdrawals
    ) {
        TransactionHighlight largestDep = deposits.stream()
                .max(Comparator.comparing(ActivityRow::deposit))
                .map(r -> new TransactionHighlight(
                        r.date(), r.description(), scale2(r.deposit()), pct(r.deposit(), totalDeposits, 1)
                ))
                .orElse(null);

        TransactionHighlight largestWdr = withdrawals.stream()
                .max(Comparator.comparing(ActivityRow::withdrawal))
                .map(r -> new TransactionHighlight(
                        r.date(), r.description(), scale2(r.withdrawal()), pct(r.withdrawal(), totalWithdrawals, 1)
                ))
                .orElse(null);

        return new ExtremeTransactions(largestDep, largestWdr);
    }

    private ConcentrationSummary buildConcentration(List<ActivityRow> withdrawals, BigDecimal totalWithdrawals) {
        BigDecimal top3Sum = withdrawals.stream()
                .map(ActivityRow::withdrawal)
                .sorted(Comparator.reverseOrder())
                .limit(3)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        Map<LocalDate, BigDecimal> spendByDay = new TreeMap<>();
        Map<LocalDate, Integer> countByDay = new TreeMap<>();
        for (ActivityRow r : withdrawals) {
            if (r.date() == null) continue;
            spendByDay.merge(r.date(), r.withdrawal(), BigDecimal::add);
            countByDay.merge(r.date(), 1, Integer::sum);
        }

        LocalDate peakDate = null;
        BigDecimal peakAmount = BigDecimal.ZERO;
        int peakCount = 0;
        for (Map.Entry<LocalDate, BigDecimal> entry : spendByDay.entrySet()) {
            if (entry.getValue().compareTo(peakAmount) > 0) {
                peakAmount = entry.getValue();
                peakDate = entry.getKey();
                peakCount = countByDay.getOrDefault(peakDate, 0);
            }
        }

        return new ConcentrationSummary(
                scale2(top3Sum),
                pct(top3Sum, totalWithdrawals, 1),
                peakDate,
                scale2(peakAmount),
                peakCount,
                pct(peakAmount, totalWithdrawals, 1)
        );
    }

    private List<RecurringCounterparty> buildRecurringCounterparties(List<ActivityRow> withdrawals) {
        record Group(String displayName, List<BigDecimal> amounts) {}
        Map<String, Group> groups = new LinkedHashMap<>();

        for (ActivityRow r : withdrawals) {
            String cleaned = normalizeCounterparty(r.description());
            String key = cleaned.toLowerCase(Locale.CANADA);
            groups.computeIfAbsent(key, k -> new Group(cleaned, new ArrayList<>())).amounts().add(r.withdrawal());
        }

        return groups.values().stream()
                .filter(g -> g.amounts().size() >= 2)
                .map(g -> {
                    BigDecimal sum = g.amounts().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
                    int count = g.amounts().size();
                    BigDecimal avg = sum.divide(BigDecimal.valueOf(count), 2, RoundingMode.HALF_UP);
                    return new RecurringCounterparty(g.displayName(), count, scale2(sum), avg);
                })
                .sorted(Comparator.comparing(RecurringCounterparty::totalAmount).reversed()
                        .thenComparing(Comparator.comparing(RecurringCounterparty::count).reversed()))
                .limit(10)
                .toList();
    }

    private String normalizeCounterparty(String description) {
        String s = description;
        boolean isETransfer = ETRANSFER_PATTERN.matcher(s).find();
        s = REF_CODE_PATTERN.matcher(s).replaceAll("");
        s = TEMP_AUTH_PATTERN.matcher(s).replaceAll("");
        s = STORE_NUM_PATTERN.matcher(s).replaceAll("");
        if (isETransfer) {
            s = ETRANSFER_TOKEN_PATTERN.matcher(s).replaceAll("");
        } else {
            s = MIXED_TOKEN_PATTERN.matcher(s).replaceAll("");
        }
        s = s.replaceAll("\\s+", " ").trim();
        return s.isEmpty() ? description : s;
    }

    private ActivityCadence buildActivityCadence(
            List<ActivityRow> rows, LocalDate periodStart, LocalDate periodEnd, long periodDays
    ) {
        Map<LocalDate, BigDecimal> depByDay = new TreeMap<>();
        Map<LocalDate, BigDecimal> wdrByDay = new TreeMap<>();

        for (ActivityRow r : rows) {
            if (r.date() == null) continue;
            if (isPositive(r.deposit())) {
                depByDay.merge(r.date(), r.deposit(), BigDecimal::add);
            }
            if (isPositive(r.withdrawal())) {
                wdrByDay.merge(r.date(), r.withdrawal(), BigDecimal::add);
            }
        }

        List<DailyCashFlow> series = new ArrayList<>();
        if (periodStart != null && periodEnd != null && periodDays > 0 && periodDays <= MAX_DENSE_DAYS) {
            for (LocalDate d = periodStart; !d.isAfter(periodEnd); d = d.plusDays(1)) {
                BigDecimal dep = scale2(depByDay.getOrDefault(d, BigDecimal.ZERO));
                BigDecimal wdr = scale2(wdrByDay.getOrDefault(d, BigDecimal.ZERO));
                series.add(new DailyCashFlow(d, dep, wdr, scale2(dep.subtract(wdr))));
            }
        } else {
            TreeMap<LocalDate, Boolean> allDates = new TreeMap<>();
            depByDay.keySet().forEach(d -> allDates.put(d, Boolean.TRUE));
            wdrByDay.keySet().forEach(d -> allDates.put(d, Boolean.TRUE));
            for (LocalDate d : allDates.keySet()) {
                BigDecimal dep = scale2(depByDay.getOrDefault(d, BigDecimal.ZERO));
                BigDecimal wdr = scale2(wdrByDay.getOrDefault(d, BigDecimal.ZERO));
                series.add(new DailyCashFlow(d, dep, wdr, scale2(dep.subtract(wdr))));
            }
        }

        int activeDays = 0;
        int spendDays = 0;
        int depositDays = 0;
        LocalDate bestDate = null;
        BigDecimal bestNet = BigDecimal.ZERO;
        LocalDate worstDate = null;
        BigDecimal worstNet = BigDecimal.ZERO;

        for (DailyCashFlow day : series) {
            boolean hasDep = isPositive(day.deposits());
            boolean hasWdr = isPositive(day.withdrawals());
            if (hasDep || hasWdr) activeDays++;
            if (hasDep) depositDays++;
            if (hasWdr) spendDays++;
            if (day.net().compareTo(bestNet) > 0) {
                bestNet = day.net();
                bestDate = day.date();
            }
            if (day.net().compareTo(worstNet) < 0) {
                worstNet = day.net();
                worstDate = day.date();
            }
        }

        int noSpendDays = periodDays > 0 ? (int) Math.max(0, periodDays - spendDays) : 0;

        return new ActivityCadence(
                activeDays,
                spendDays,
                depositDays,
                noSpendDays,
                bestDate,
                bestDate != null ? bestNet : null,
                worstDate,
                worstDate != null ? worstNet : null,
                series
        );
    }

    private BigDecimal pct(BigDecimal part, BigDecimal whole, int scale) {
        if (whole == null || !isPositive(whole) || part == null) {
            return null;
        }
        return part.multiply(HUNDRED).divide(whole, scale, RoundingMode.HALF_UP);
    }

    private boolean isPositive(BigDecimal v) {
        return v != null && v.compareTo(BigDecimal.ZERO) > 0;
    }

    private BigDecimal nz(BigDecimal v) {
        return v != null ? v : BigDecimal.ZERO;
    }

    private BigDecimal scale2(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP);
    }

    private BigDecimal scaleNullable2(BigDecimal v) {
        return v != null ? scale2(v) : null;
    }

    private record StatementRow(
            Long id, String bankCode, String status,
            BigDecimal openingBalance, BigDecimal totalDeposits,
            BigDecimal totalWithdrawals, BigDecimal closingBalance,
            LocalDate minDate, LocalDate maxDate
    ) {}

    private record ActivityRow(
            Long id, LocalDate date, String description,
            BigDecimal withdrawal, BigDecimal deposit, BigDecimal balance
    ) {}
}