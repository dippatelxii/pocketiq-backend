package com.pocketiq.parser.banks;

import com.pocketiq.parser.core.AbstractCanadianBankParser;
import com.pocketiq.parser.model.CanadianBank;
import com.pocketiq.parser.security.SensitiveDataSanitizer;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.regex.Pattern;

@Component
public class TdStatementParser extends AbstractCanadianBankParser {

    public TdStatementParser(SensitiveDataSanitizer sanitizer) { super(sanitizer); }

    @Override public CanadianBank supportedBank() { return CanadianBank.TD; }

    @Override protected List<Pattern> openingBalancePatterns() {
        return List.of(Pattern.compile("(?:Starting|Opening)\\s+Balance\\b.*?(?<amount>" + AMT + ")", Pattern.CASE_INSENSITIVE));
    }
    @Override protected List<Pattern> totalDepositsPatterns() {
        return List.of(Pattern.compile("Deposits\\b.*?(?<amount>" + AMT + ")", Pattern.CASE_INSENSITIVE));
    }
    @Override protected List<Pattern> totalWithdrawalsPatterns() {
        return List.of(Pattern.compile("Withdrawals\\b.*?(?<amount>" + AMT + ")", Pattern.CASE_INSENSITIVE));
    }
    @Override protected List<Pattern> closingBalancePatterns() {
        return List.of(Pattern.compile("(?:Ending|Closing)\\s+Balance\\b.*?(?<amount>" + AMT + ")", Pattern.CASE_INSENSITIVE));
    }
    @Override protected List<Pattern> transactionLinePatterns() {
        return List.of(
                Pattern.compile("^(?<desc>.+?)\\s+(?<amount>" + AMT + ")\\s+(?<date>[A-Za-z]{3}\\s*\\d{1,2})\\s+(?<balance>" + AMT + ")$"),
                Pattern.compile("^(?<date>[A-Za-z]{3}\\s+\\d{1,2})\\s+(?<desc>.+?)\\s+(?<amount>" + AMT + ")\\s+(?<balance>" + AMT + ")$"),
                Pattern.compile("^(?<date>[A-Za-z]{3}\\s+\\d{1,2})\\s+(?<desc>.+?)\\s+(?<amount>" + AMT + ")$")
        );
    }
}