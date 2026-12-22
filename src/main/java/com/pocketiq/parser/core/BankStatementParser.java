package com.pocketiq.parser.core;

import com.pocketiq.parser.model.CanadianBank;
import com.pocketiq.parser.model.ParsedBankStatement;

public interface BankStatementParser {
    CanadianBank supportedBank();
    ParsedBankStatement parse(String rawText, int maxLineLength, int maxTransactions, int maxDescriptionLength);
}