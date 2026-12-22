package com.pocketiq.parser.banks;

import com.pocketiq.parser.core.AbstractCanadianBankParser;
import com.pocketiq.parser.model.CanadianBank;
import com.pocketiq.parser.security.SensitiveDataSanitizer;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.regex.Pattern;

@Component
public class EqBankStatementParser extends AbstractCanadianBankParser {

    public EqBankStatementParser(SensitiveDataSanitizer sanitizer) { super(sanitizer); }

    @Override public CanadianBank supportedBank() { return CanadianBank.EQ_BANK; }

    @Override protected List<Pattern> openingBalancePatterns() {
        return List.of(Pattern.compile("Opening\\s+Balance\\b.*?(?<amount>" + AMT + ")", Pattern.CASE_INSENSITIVE));
    }
    @Override protected List<Pattern> totalDepositsPatterns() {
        return List.of(Pattern.compile("Total\\s+(?:Deposits|Funds\\s+In)\\b.*?(?<amount>" + AMT + ")", Pattern.CASE_INSENSITIVE));
    }
    @Override protected List<Pattern> totalWithdrawalsPatterns() {
        return List.of(Pattern.compile("Total\\s+(?:Withdrawals|Funds\\s+Out)\\b.*?(?<amount>" + AMT + ")", Pattern.CASE_INSENSITIVE));
    }
    @Override protected List<Pattern> closingBalancePatterns() {
        return List.of(Pattern.compile("Closing\\s+Balance\\b.*?(?<amount>" + AMT + ")", Pattern.CASE_INSENSITIVE));
    }
    @Override protected List<Pattern> transactionLinePatterns() {
        return List.of(
                Pattern.compile("^(?<date>\\d{4}-\\d{2}-\\d{2})\\s+(?<desc>.+?)\\s+(?<amount>" + AMT + ")\\s+(?<balance>" + AMT + ")$"),
                Pattern.compile("^(?<date>[A-Za-z]{3}\\s+\\d{1,2},?\\s+\\d{4})\\s+(?<desc>.+?)\\s+(?<amount>" + AMT + ")\\s+(?<balance>" + AMT + ")$")
        );
    }
}