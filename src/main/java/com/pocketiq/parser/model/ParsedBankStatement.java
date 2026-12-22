package com.pocketiq.parser.model;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.List;

public class ParsedBankStatement {

    private final ParsedStepResult<CanadianBank> bankResult;
    private final String parserUsed;
    private final ParsedStepResult<BigDecimal> openingBalanceResult;
    private final ParsedStepResult<BigDecimal> totalDepositsResult;
    private final ParsedStepResult<BigDecimal> totalWithdrawalsResult;
    private final ParsedStepResult<BigDecimal> closingBalanceResult;
    private final ParsedStepResult<List<TransactionActivity>> detailedActivityResult;
    private final int skippedActivityRows;
    private final ParseStatus status;
    private final List<String> warnings;

    public ParsedBankStatement(
            ParsedStepResult<CanadianBank> bankResult,
            String parserUsed,
            ParsedStepResult<BigDecimal> openingBalanceResult,
            ParsedStepResult<BigDecimal> totalDepositsResult,
            ParsedStepResult<BigDecimal> totalWithdrawalsResult,
            ParsedStepResult<BigDecimal> closingBalanceResult,
            ParsedStepResult<List<TransactionActivity>> detailedActivityResult,
            int skippedActivityRows,
            ParseStatus status,
            List<String> warnings
    ) {
        this.bankResult = bankResult;
        this.parserUsed = parserUsed;
        this.openingBalanceResult = openingBalanceResult;
        this.totalDepositsResult = totalDepositsResult;
        this.totalWithdrawalsResult = totalWithdrawalsResult;
        this.closingBalanceResult = closingBalanceResult;
        this.detailedActivityResult = detailedActivityResult;
        this.skippedActivityRows = skippedActivityRows;
        this.status = status;
        this.warnings = warnings == null ? List.of() : Collections.unmodifiableList(warnings);
    }

    public static ParsedBankStatement failed(String warningCode) {
        return new ParsedBankStatement(
                ParsedStepResult.bypassed("BANK_IDENTIFIER", warningCode),
                null,
                ParsedStepResult.bypassed("OPENING_BALANCE", warningCode),
                ParsedStepResult.bypassed("TOTAL_DEPOSITS", warningCode),
                ParsedStepResult.bypassed("TOTAL_WITHDRAWALS", warningCode),
                ParsedStepResult.bypassed("CLOSING_BALANCE", warningCode),
                ParsedStepResult.bypassed("DETAILED_ACTIVITY", warningCode),
                0,
                ParseStatus.FAILED,
                List.of(warningCode)
        );
    }

    public static ParsedBankStatement bypassed(CanadianBank bank, String warningCode) {
        ParsedStepResult<CanadianBank> bankStep = (bank == null || bank == CanadianBank.UNKNOWN)
                ? ParsedStepResult.bypassed("BANK_IDENTIFIER", warningCode)
                : ParsedStepResult.success("BANK_IDENTIFIER", bank);

        return new ParsedBankStatement(
                bankStep,
                null,
                ParsedStepResult.bypassed("OPENING_BALANCE", warningCode),
                ParsedStepResult.bypassed("TOTAL_DEPOSITS", warningCode),
                ParsedStepResult.bypassed("TOTAL_WITHDRAWALS", warningCode),
                ParsedStepResult.bypassed("CLOSING_BALANCE", warningCode),
                ParsedStepResult.bypassed("DETAILED_ACTIVITY", warningCode),
                0,
                ParseStatus.BYPASSED,
                List.of(warningCode)
        );
    }

    public boolean isReadyForInsert(boolean allowPartial) {
        if (bankResult == null || !bankResult.isPresent() || bankResult.value() == CanadianBank.UNKNOWN) {
            return false;
        }
        boolean hasAnyData = openingBalanceResult.isPresent()
                || totalDepositsResult.isPresent()
                || totalWithdrawalsResult.isPresent()
                || closingBalanceResult.isPresent()
                || (detailedActivityResult.isPresent() && !detailedActivityResult.value().isEmpty());

        if (!hasAnyData) {
            return false;
        }
        return allowPartial
                ? (status == ParseStatus.SUCCESS || status == ParseStatus.PARTIAL_SUCCESS)
                : status == ParseStatus.SUCCESS;
    }

    public ParsedStepResult<CanadianBank> getBankResult() { return bankResult; }
    public CanadianBank getBank() {
        return bankResult != null && bankResult.value() != null ? bankResult.value() : CanadianBank.UNKNOWN;
    }
    public String getParserUsed() { return parserUsed; }
    public ParsedStepResult<BigDecimal> getOpeningBalanceResult() { return openingBalanceResult; }
    public ParsedStepResult<BigDecimal> getTotalDepositsResult() { return totalDepositsResult; }
    public ParsedStepResult<BigDecimal> getTotalWithdrawalsResult() { return totalWithdrawalsResult; }
    public ParsedStepResult<BigDecimal> getClosingBalanceResult() { return closingBalanceResult; }
    public ParsedStepResult<List<TransactionActivity>> getDetailedActivityResult() { return detailedActivityResult; }
    public List<TransactionActivity> getTransactions() {
        return (detailedActivityResult != null && detailedActivityResult.value() != null)
                ? detailedActivityResult.value()
                : List.of();
    }
    public int getSkippedActivityRows() { return skippedActivityRows; }
    public ParseStatus getStatus() { return status; }
    public List<String> getWarnings() { return warnings; }

    @Override
    public String toString() {
        return "ParsedBankStatement[bank=" + getBank().getCode()
                + ", status=" + status
                + ", txCount=" + getTransactions().size()
                + ", skippedRows=" + skippedActivityRows
                + ", warnings=" + warnings.size() + "]";
    }
}