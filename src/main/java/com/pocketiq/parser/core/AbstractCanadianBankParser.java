package com.pocketiq.parser.core;

import com.pocketiq.parser.model.CanadianBank;
import com.pocketiq.parser.model.ParseStatus;
import com.pocketiq.parser.model.ParsedBankStatement;
import com.pocketiq.parser.model.ParsedStepResult;
import com.pocketiq.parser.model.TransactionActivity;
import com.pocketiq.parser.security.SensitiveDataSanitizer;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Month;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public abstract class AbstractCanadianBankParser implements BankStatementParser {

    // Matches both comma-formatted (1,234.56) and plain (1234.56) amounts, optional sign/$/()/CR/DR
    protected static final String AMT =
            "(?<![\\d.,])[+-]?\\$?\\(?(?:\\d{1,3}(?:,\\d{3})+|\\d+)\\.\\d{2}\\)?(?:\\s?(?i:CR|DR)\\b)?-?";

    private static final Pattern STATEMENT_YEAR_PATTERN = Pattern.compile("\\b(20\\d{2})\\b");
    private static final Pattern DATE_ISO = Pattern.compile("^(\\d{4})-(\\d{2})-(\\d{2})$");
    private static final Pattern DATE_DMY_NUM = Pattern.compile("^(\\d{1,2})/(\\d{1,2})/(\\d{4})$");
    private static final Pattern DATE_DAY_MONTH = Pattern.compile("^(\\d{1,2})\\s+([A-Za-zÀ-ÿ.]{3,9})(?:,?\\s+(\\d{4}))?$");
    private static final Pattern DATE_MONTH_DAY = Pattern.compile("^([A-Za-zÀ-ÿ.]{3,9})\\s*(\\d{1,2})(?:,?\\s+(\\d{4}))?$");

    private static final Map<String, Month> MONTHS = Map.ofEntries(
            Map.entry("JAN", Month.JANUARY), Map.entry("JANV", Month.JANUARY),
            Map.entry("FEB", Month.FEBRUARY), Map.entry("FEV", Month.FEBRUARY), Map.entry("FEVR", Month.FEBRUARY),
            Map.entry("MAR", Month.MARCH), Map.entry("MARS", Month.MARCH),
            Map.entry("APR", Month.APRIL), Map.entry("AVR", Month.APRIL),
            Map.entry("MAY", Month.MAY), Map.entry("MAI", Month.MAY),
            Map.entry("JUN", Month.JUNE), Map.entry("JUIN", Month.JUNE),
            Map.entry("JUL", Month.JULY), Map.entry("JUIL", Month.JULY),
            Map.entry("AUG", Month.AUGUST), Map.entry("AOU", Month.AUGUST), Map.entry("AOUT", Month.AUGUST),
            Map.entry("SEP", Month.SEPTEMBER), Map.entry("SEPT", Month.SEPTEMBER),
            Map.entry("OCT", Month.OCTOBER),
            Map.entry("NOV", Month.NOVEMBER),
            Map.entry("DEC", Month.DECEMBER)
    );

    private static final Pattern DEPOSIT_HINTS = Pattern.compile(
            "DEPOSIT|PAYROLL|DIRECT\\s*DEP|E-TRANSFER\\s*(?:RCVD|RECEIVED)|AUTODEPOSIT|REFUND|INTEREST|REBATE|CREDIT|DEPOT|VIREMENT\\s+RECU",
            Pattern.CASE_INSENSITIVE
    );

    protected final SensitiveDataSanitizer sanitizer;

    protected AbstractCanadianBankParser(SensitiveDataSanitizer sanitizer) {
        this.sanitizer = sanitizer;
    }

    protected abstract List<Pattern> openingBalancePatterns();
    protected abstract List<Pattern> totalDepositsPatterns();
    protected abstract List<Pattern> totalWithdrawalsPatterns();
    protected abstract List<Pattern> closingBalancePatterns();
    protected abstract List<Pattern> transactionLinePatterns();

    private static final String MONTH_TOKEN =
            "(?:Jan(?:uary|v(?:ier)?)?|F(?:eb(?:ruary)?|[eé]v(?:r(?:ier)?)?)|Mar(?:ch|s)?|A(?:pr(?:il)?|vr(?:il)?)|Ma[iy]"
            + "|Jun(?:e)?|Juin|Juil(?:let)?|Jul(?:y)?|A(?:ug(?:ust)?|o[uû]t?)"
            + "|Sep(?:t(?:ember|embre)?)?|Oct(?:ober|obre)?|Nov(?:ember|embre)?|D[eé]c(?:ember|embre)?)\\.?";

    private static final String DATE_TOKEN =
            "(?:\\d{1,2}\\s+" + MONTH_TOKEN + "(?:\\s+(?:19|20)\\d{2})?"
            + "|" + MONTH_TOKEN + "\\s+\\d{1,2}(?:,?\\s+(?:19|20)\\d{2})?"
            + "|\\d{4}-\\d{2}-\\d{2}"
            + "|\\d{1,2}/\\d{1,2}(?:/\\d{2,4})?)";

    private static final Pattern LEADING_DATE_PATTERN =
            Pattern.compile("^(?<date>" + DATE_TOKEN + ")(?:\\s+(?<rest>.*))?$", Pattern.CASE_INSENSITIVE);

    private static final Pattern DATE_RANGE_LINE_PATTERN =
            Pattern.compile("^" + DATE_TOKEN + "\\s+(?:to|through|-)\\s+" + DATE_TOKEN, Pattern.CASE_INSENSITIVE);

    private static final Pattern TRAILING_AMOUNT_PATTERN =
            Pattern.compile("(?:^|\\s)" + AMT + "(?:\\s+" + AMT + ")?$", Pattern.CASE_INSENSITIVE);

    private static final Pattern NON_TX_BOUNDARY_PATTERN = Pattern.compile(
            "^(?:(?:details\\s+of\\s+your\\s+account\\s+activity"
            + "|date\\s+(?:description|transactions?|details)"
            + "|opening\\s+balance"
            + "|closing\\s+balance"
            + "|previous\\s+balance"
            + "|balance\\s+forward"
            + "|brought\\s+forward"
            + "|carried\\s+forward"
            + "|subtotal"
            + "|total\\s+(?:deposits|withdrawals|credits|debits)"
            + "|account\\s+(?:number|summary|activity)"
            + "|statement\\s+(?:period|date))\\b.*"
            + "|page\\s+\\d+(?:\\s+of\\s+\\d+)?"
            + "|\\d+\\s+of\\s+\\d+"
            + "|[-_=*–—\\s]{3,})$",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern ACTIVITY_END_PATTERN = Pattern.compile(
            "^(?:closing\\s+balance|total\\s+(?:deposits|withdrawals|credits|debits)|opening\\s+balance|previous\\s+balance)\\b",
            Pattern.CASE_INSENSITIVE
    );

    private static final Pattern BOILERPLATE_LINE_PATTERN = Pattern.compile(
            "^(?:please\\s+review|for\\s+more\\s+information|important\\s+notice|branch\\s+address"
            + "|transit\\s+number|customer\\s+service|continued\\s+on\\s+next\\s+page"
            + "|www\\.|https?://|1-\\d{3}-\\d{3}-\\d{4})\\b",
            Pattern.CASE_INSENSITIVE
    );

    protected List<String> normalizeTransactionLines(String rawText) {
        if (rawText == null || rawText.isBlank()) {
            return List.of();
        }

        List<String> normalized = new ArrayList<>();
        List<String> pending = new ArrayList<>();
        String currentDate = null;

        for (String rawLine : rawText.split("\\R")) {
            String trimmed = rawLine
                    .replace('\u00A0', ' ')
                    .replace('\u2007', ' ')
                    .replace('\u202F', ' ')
                    .trim();
            if (trimmed.isEmpty()) {
                continue;
            }

            if (NON_TX_BOUNDARY_PATTERN.matcher(trimmed).matches()) {
                if (!pending.isEmpty()) {
                    normalized.addAll(pending);
                    pending.clear();
                }
                normalized.add(trimmed);
                if (ACTIVITY_END_PATTERN.matcher(trimmed).find()) {
                    currentDate = null;
                }
                continue;
            }

            if (DATE_RANGE_LINE_PATTERN.matcher(trimmed).find()) {
                if (!pending.isEmpty()) {
                    normalized.addAll(pending);
                    pending.clear();
                }
                normalized.add(trimmed);
                continue;
            }

            Matcher dateMatcher = LEADING_DATE_PATTERN.matcher(trimmed);
            if (dateMatcher.matches()) {
                if (!pending.isEmpty()) {
                    normalized.addAll(pending);
                    pending.clear();
                }
                currentDate = dateMatcher.group("date").trim();
                String rest = dateMatcher.group("rest");
                if (rest == null || rest.isBlank()) {
                    continue; // Date-only line; keep currentDate for the next line
                }
                rest = rest.trim();
                if (TRAILING_AMOUNT_PATTERN.matcher(rest).find()) {
                    normalized.add(currentDate + " " + rest);
                } else {
                    pending.add(rest);
                }
                continue;
            }

            if (currentDate == null) {
                normalized.add(trimmed);
                continue;
            }

            if (TRAILING_AMOUNT_PATTERN.matcher(trimmed).find()) {
                String prefix = pending.isEmpty() ? "" : String.join(" ", pending) + " ";
                normalized.add(currentDate + " " + prefix + trimmed);
                pending.clear();
            } else if (BOILERPLATE_LINE_PATTERN.matcher(trimmed).find()) {
                if (!pending.isEmpty()) {
                    normalized.addAll(pending);
                    pending.clear();
                }
                normalized.add(trimmed);
            } else {
                if (pending.size() >= 3) {
                    normalized.addAll(pending);
                    pending.clear();
                }
                pending.add(trimmed);
            }
        }

        if (!pending.isEmpty()) {
            normalized.addAll(pending);
        }
        return normalized;
    }

    @Override
    public ParsedBankStatement parse(String rawText, int maxLineLength, int maxTransactions, int maxDescriptionLength) {
        CanadianBank bank = supportedBank();
        if (rawText == null || rawText.isBlank()) {
            return ParsedBankStatement.bypassed(bank, "EMPTY_TEXT");
        }

        List<String> warnings = new ArrayList<>();
        ParsedStepResult<CanadianBank> bankStep = ParsedStepResult.success("BANK_IDENTIFIER", bank);

        // Step 3: Opening Balance
        ParsedStepResult<BigDecimal> openingStep = executeStep(
                "OPENING_BALANCE",
                () -> extractSummaryAmount(rawText, openingBalancePatterns(), maxLineLength),
                warnings
        );

        // Step 4: Total Deposits
        ParsedStepResult<BigDecimal> depositsStep = executeStep(
                "TOTAL_DEPOSITS",
                () -> extractSummaryAmount(rawText, totalDepositsPatterns(), maxLineLength),
                warnings
        );

        // Step 5: Total Withdrawals
        ParsedStepResult<BigDecimal> withdrawalsStep = executeStep(
                "TOTAL_WITHDRAWALS",
                () -> extractSummaryAmount(rawText, totalWithdrawalsPatterns(), maxLineLength),
                warnings
        );

        // Step 6: Closing Balance
        ParsedStepResult<BigDecimal> closingStep = executeStep(
                "CLOSING_BALANCE",
                () -> extractSummaryAmount(rawText, closingBalancePatterns(), maxLineLength),
                warnings
        );

        // Step 7: Detailed Activity (Date, Description, Withdrawals, Deposits, Balance)
        AtomicInteger skippedRows = new AtomicInteger(0);
        ParsedStepResult<List<TransactionActivity>> activityStep = executeStep(
                "DETAILED_ACTIVITY",
                () -> {
                    List<TransactionActivity> rows = parseDetailedActivity(
                            rawText,
                            openingStep.value(),
                            maxLineLength,
                            maxTransactions,
                            maxDescriptionLength,
                            skippedRows
                    );
                    return (rows == null || rows.isEmpty()) ? null : rows;
                },
                warnings
        );

        boolean anyBypassed = openingStep.bypassed()
                || depositsStep.bypassed()
                || withdrawalsStep.bypassed()
                || closingStep.bypassed()
                || activityStep.bypassed()
                || skippedRows.get() > 0;

        boolean anyDataFound = openingStep.isPresent()
                || depositsStep.isPresent()
                || withdrawalsStep.isPresent()
                || closingStep.isPresent()
                || activityStep.isPresent();

        ParseStatus status = !anyDataFound
                ? ParseStatus.FAILED
                : (anyBypassed ? ParseStatus.PARTIAL_SUCCESS : ParseStatus.SUCCESS);

        return new ParsedBankStatement(
                bankStep,
                getClass().getSimpleName(),
                openingStep,
                depositsStep,
                withdrawalsStep,
                closingStep,
                activityStep,
                skippedRows.get(),
                status,
                warnings
        );
    }

    protected <T> ParsedStepResult<T> executeStep(String stepName, Supplier<T> action, List<String> warnings) {
        try {
            T result = action.get();
            if (result == null) {
                warnings.add(stepName + ":BYPASSED_NOT_FOUND");
                return ParsedStepResult.bypassed(stepName, "NOT_FOUND");
            }
            return ParsedStepResult.success(stepName, result);
        } catch (Exception ex) {
            // Never copy exception message — it may contain statement text
            warnings.add(stepName + ":BYPASSED_ERROR");
            return ParsedStepResult.bypassed(stepName, "PARSE_ERROR");
        }
    }

    protected BigDecimal extractSummaryAmount(String rawText, List<Pattern> patterns, int maxLineLength) {
        if (patterns == null || patterns.isEmpty()) {
            return null;
        }
        for (String line : rawText.split("\\R")) {
            if (line == null || line.length() > maxLineLength) {
                continue;
            }
            for (Pattern pattern : patterns) {
                Matcher matcher = pattern.matcher(line);
                if (matcher.find()) {
                    String token = safeGroup(matcher, pattern, "amount");
                    if (token == null && matcher.groupCount() >= 1) {
                        token = matcher.group(1);
                    }
                    BigDecimal parsed = parseAmountToken(token);
                    if (parsed != null) {
                        return parsed;
                    }
                }
            }
        }
        return null;
    }

    protected List<TransactionActivity> parseDetailedActivity(
            String rawText,
            BigDecimal openingBalance,
            int maxLineLength,
            int maxTransactions,
            int maxDescriptionLength,
            AtomicInteger skippedRows
    ) {
        List<Pattern> patterns = transactionLinePatterns();
        if (patterns == null || patterns.isEmpty()) {
            return List.of();
        }
        int statementYear = extractStatementYear(rawText);
        BigDecimal previousBalance = openingBalance;
        List<TransactionActivity> activities = new ArrayList<>();

        for (String rawLine : normalizeTransactionLines(rawText)) {
            if (activities.size() >= maxTransactions) {
                skippedRows.incrementAndGet();
                break;
            }
            if (rawLine == null || rawLine.isBlank() || rawLine.length() > maxLineLength) {
                continue;
            }
            String line = rawLine.trim();

            Matcher matched = null;
            Pattern matchedPattern = null;
            for (Pattern p : patterns) {
                Matcher m = p.matcher(line);
                if (m.matches()) {
                    matched = m;
                    matchedPattern = p;
                    break;
                }
            }
            if (matched == null) {
                continue;
            }

            try {
                LocalDate txDate = parseFlexibleDate(safeGroup(matched, matchedPattern, "date"), statementYear);
                String desc = sanitizer.sanitizeDescription(safeGroup(matched, matchedPattern, "desc"), maxDescriptionLength);
                BigDecimal withdrawal = parseAmountToken(safeGroup(matched, matchedPattern, "withdrawal"));
                BigDecimal deposit = parseAmountToken(safeGroup(matched, matchedPattern, "deposit"));
                BigDecimal balance = parseAmountToken(safeGroup(matched, matchedPattern, "balance"));
                String singleAmountRaw = safeGroup(matched, matchedPattern, "amount");

                if (withdrawal == null && deposit == null && singleAmountRaw != null) {
                    BigDecimal amount = parseAmountToken(singleAmountRaw);
                    if (amount != null) {
                        BigDecimal[] split = classifyAmount(singleAmountRaw, amount, desc, previousBalance, balance);
                        withdrawal = split[0];
                        deposit = split[1];
                    }
                }

                if (txDate == null || (withdrawal == null && deposit == null)) {
                    skippedRows.incrementAndGet();
                    continue;
                }

                if (balance != null) {
                    previousBalance = balance;
                    } else if (previousBalance != null) {
                    if (deposit != null) {
                        previousBalance = previousBalance.add(deposit);
                    }
                    if (withdrawal != null) {
                        previousBalance = previousBalance.subtract(withdrawal);
                    }
                }

                activities.add(new TransactionActivity(txDate, desc, withdrawal, deposit, balance));
            } catch (Exception ex) {
                skippedRows.incrementAndGet();
            }
        }
        return activities;
    }

    private BigDecimal[] classifyAmount(
            String rawToken,
            BigDecimal amount,
            String description,
            BigDecimal previousBalance,
            BigDecimal currentBalance
    ) {
        BigDecimal abs = amount.abs();
        String upper = rawToken.toUpperCase(Locale.CANADA);

        if (upper.contains("DR") || upper.startsWith("-") || upper.endsWith("-") || upper.startsWith("(")) {
            return new BigDecimal[]{abs, null};
        }
        if (upper.contains("CR") || upper.startsWith("+")) {
            return new BigDecimal[]{null, abs};
        }
        if (previousBalance != null && currentBalance != null) {
            BigDecimal delta = currentBalance.subtract(previousBalance);
            if (delta.compareTo(BigDecimal.ZERO) > 0) {
                return new BigDecimal[]{null, abs};
            }
            if (delta.compareTo(BigDecimal.ZERO) < 0) {
                return new BigDecimal[]{abs, null};
            }
        }
        if (description != null && DEPOSIT_HINTS.matcher(description).find()) {
            return new BigDecimal[]{null, abs};
        }
        return new BigDecimal[]{abs, null};
    }

    protected BigDecimal parseAmountToken(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String cleaned = raw.trim().toUpperCase(Locale.CANADA)
                .replace("$", "")
                .replace("CAD", "")
                .replace(",", "")
                .replace(" ", "");

        boolean negative = false;
        if (cleaned.startsWith("(") && cleaned.endsWith(")")) {
            negative = true;
            cleaned = cleaned.substring(1, cleaned.length() - 1);
        }
        if (cleaned.endsWith("-")) {
            negative = true;
            cleaned = cleaned.substring(0, cleaned.length() - 1);
        }
        if (cleaned.endsWith("DR")) {
            negative = true;
            cleaned = cleaned.substring(0, cleaned.length() - 2);
        } else if (cleaned.endsWith("CR")) {
            cleaned = cleaned.substring(0, cleaned.length() - 2);
        }
        if (cleaned.startsWith("+")) {
            cleaned = cleaned.substring(1);
        } else if (cleaned.startsWith("-")) {
            negative = true;
            cleaned = cleaned.substring(1);
        }

        if (cleaned.isEmpty()) {
            return null;
        }
        try {
            BigDecimal value = new BigDecimal(cleaned).setScale(2, RoundingMode.HALF_UP);
            return negative ? value.negate() : value;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    protected int extractStatementYear(String rawText) {
        Matcher m = STATEMENT_YEAR_PATTERN.matcher(rawText);
        return m.find() ? Integer.parseInt(m.group(1)) : LocalDate.now().getYear();
    }

    protected LocalDate parseFlexibleDate(String raw, int fallbackYear) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String text = raw.trim().replaceAll("\\s+", " ");
        try {
            Matcher iso = DATE_ISO.matcher(text);
            if (iso.matches()) {
                return LocalDate.of(Integer.parseInt(iso.group(1)),
                        Integer.parseInt(iso.group(2)), Integer.parseInt(iso.group(3)));
            }
            Matcher dmy = DATE_DMY_NUM.matcher(text);
            if (dmy.matches()) {
                return LocalDate.of(Integer.parseInt(dmy.group(3)),
                        Integer.parseInt(dmy.group(2)), Integer.parseInt(dmy.group(1)));
            }
            Matcher dm = DATE_DAY_MONTH.matcher(text);
            if (dm.matches()) {
                Month month = resolveMonth(dm.group(2));
                if (month != null) {
                    int year = dm.group(3) != null ? Integer.parseInt(dm.group(3)) : fallbackYear;
                    return LocalDate.of(year, month, Integer.parseInt(dm.group(1)));
                }
            }
            Matcher md = DATE_MONTH_DAY.matcher(text);
            if (md.matches()) {
                Month month = resolveMonth(md.group(1));
                if (month != null) {
                    int year = md.group(3) != null ? Integer.parseInt(md.group(3)) : fallbackYear;
                    return LocalDate.of(year, month, Integer.parseInt(md.group(2)));
                }
            }
        } catch (Exception ex) {
            return null;
        }
        return null;
    }

    private Month resolveMonth(String rawMonth) {
        if (rawMonth == null) {
            return null;
        }
        String normalized = rawMonth.toUpperCase(Locale.CANADA)
                .replace(".", "")
                .replace("É", "E")
                .replace("Û", "U");
        Month exact = MONTHS.get(normalized);
        if (exact != null) {
            return exact;
        }
        return normalized.length() >= 3 ? MONTHS.get(normalized.substring(0, 3)) : null;
    }

    private String safeGroup(Matcher matcher, Pattern pattern, String name) {
        if (!pattern.pattern().contains("(?<" + name + ">")) {
            return null;
        }
        return matcher.group(name);
    }
}