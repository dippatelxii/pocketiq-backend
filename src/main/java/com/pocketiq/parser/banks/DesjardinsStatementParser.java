package com.pocketiq.parser.banks;

import com.pocketiq.parser.core.AbstractCanadianBankParser;
import com.pocketiq.parser.model.CanadianBank;
import com.pocketiq.parser.security.SensitiveDataSanitizer;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.regex.Pattern;

@Component
public class DesjardinsStatementParser extends AbstractCanadianBankParser {

    public DesjardinsStatementParser(SensitiveDataSanitizer sanitizer) { super(sanitizer); }

    @Override public CanadianBank supportedBank() { return CanadianBank.DESJARDINS; }

    @Override protected List<Pattern> openingBalancePatterns() {
        return List.of(Pattern.compile("(?:Opening\\s+balance|Solde\\s+d[eé]but|Solde\\s+report[eé])\\b.*?(?<amount>" + AMT + ")", Pattern.CASE_INSENSITIVE));
    }
    @Override protected List<Pattern> totalDepositsPatterns() {
        return List.of(Pattern.compile("(?:Total\\s+deposits|Total\\s+d[eé]p[oô]ts)\\b.*?(?<amount>" + AMT + ")", Pattern.CASE_INSENSITIVE));
    }
    @Override protected List<Pattern> totalWithdrawalsPatterns() {
        return List.of(Pattern.compile("(?:Total\\s+withdrawals|Total\\s+retraits)\\b.*?(?<amount>" + AMT + ")", Pattern.CASE_INSENSITIVE));
    }
    @Override protected List<Pattern> closingBalancePatterns() {
        return List.of(Pattern.compile("(?:Closing\\s+balance|Nouveau\\s+solde|Solde\\s+fin)\\b.*?(?<amount>" + AMT + ")", Pattern.CASE_INSENSITIVE));
    }
    @Override protected List<Pattern> transactionLinePatterns() {
        return List.of(
                Pattern.compile("^(?<date>\\d{1,2}\\s+[A-Za-zÀ-ÿ.]{3,6})\\s+(?<desc>.+?)\\s+(?<amount>" + AMT + ")\\s+(?<balance>" + AMT + ")$"),
                Pattern.compile("^(?<date>\\d{4}-\\d{2}-\\d{2})\\s+(?<desc>.+?)\\s+(?<amount>" + AMT + ")\\s+(?<balance>" + AMT + ")$")
        );
    }
}