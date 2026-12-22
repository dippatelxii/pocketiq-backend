package com.pocketiq.parser.banks;

import com.pocketiq.parser.core.AbstractCanadianBankParser;
import com.pocketiq.parser.model.CanadianBank;
import com.pocketiq.parser.security.SensitiveDataSanitizer;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.regex.Pattern;

@Component
public class BmoStatementParser extends AbstractCanadianBankParser {

    public BmoStatementParser(SensitiveDataSanitizer sanitizer) { super(sanitizer); }

    @Override public CanadianBank supportedBank() { return CanadianBank.BMO; }

    @Override protected List<Pattern> openingBalancePatterns() {
        return List.of(Pattern.compile("Opening\\s+balance\\b.*?(?<amount>" + AMT + ")", Pattern.CASE_INSENSITIVE));
    }
    @Override protected List<Pattern> totalDepositsPatterns() {
        return List.of(Pattern.compile("Total\\s+(?:amounts\\s+added|deposits)\\b.*?(?<amount>" + AMT + ")", Pattern.CASE_INSENSITIVE));
    }
    @Override protected List<Pattern> totalWithdrawalsPatterns() {
        return List.of(Pattern.compile("Total\\s+(?:amounts\\s+deducted|withdrawals)\\b.*?(?<amount>" + AMT + ")", Pattern.CASE_INSENSITIVE));
    }
    @Override protected List<Pattern> closingBalancePatterns() {
        return List.of(Pattern.compile("Closing\\s+balance\\b.*?(?<amount>" + AMT + ")", Pattern.CASE_INSENSITIVE));
    }
    @Override protected List<Pattern> transactionLinePatterns() {
        return List.of(
                Pattern.compile("^(?<date>[A-Za-z]{3}\\s+\\d{1,2})\\s+(?<desc>.+?)\\s+(?<amount>" + AMT + ")\\s+(?<balance>" + AMT + ")$"),
                Pattern.compile("^(?<date>[A-Za-z]{3}\\s+\\d{1,2})\\s+(?<desc>.+?)\\s+(?<amount>" + AMT + ")$")
        );
    }
}