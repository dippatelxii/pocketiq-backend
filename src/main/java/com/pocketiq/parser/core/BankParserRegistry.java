package com.pocketiq.parser.core;

import com.pocketiq.parser.model.CanadianBank;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Component
public class BankParserRegistry {

    private final Map<CanadianBank, BankStatementParser> parsers = new EnumMap<>(CanadianBank.class);

    public BankParserRegistry(List<BankStatementParser> availableParsers) {
        if (availableParsers != null) {
            for (BankStatementParser parser : availableParsers) {
                if (parser != null && parser.supportedBank() != null && parser.supportedBank() != CanadianBank.UNKNOWN) {
                    parsers.put(parser.supportedBank(), parser);
                }
            }
        }
    }

    public Optional<BankStatementParser> findParser(CanadianBank bank) {
        if (bank == null || bank == CanadianBank.UNKNOWN) {
            return Optional.empty();
        }
        return Optional.ofNullable(parsers.get(bank));
    }
}