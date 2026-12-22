package com.pocketiq.parser.core;

import com.pocketiq.parser.model.CanadianBank;
import com.pocketiq.parser.model.ParsedStepResult;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

@Component
public class BankIdentifier {

    private static final int HEADER_SCAN_LIMIT = 4000;
    private final Map<CanadianBank, List<Pattern>> signatures = new LinkedHashMap<>();

    public BankIdentifier() {
        // Subsidiaries first so parent bank legal footers do not misclassify statements
        signatures.put(CanadianBank.TANGERINE, List.of(
                Pattern.compile("\\bTANGERINE\\b"),
                Pattern.compile("TANGERINE\\s+BANK")
        ));
        signatures.put(CanadianBank.SIMPLII, List.of(
                Pattern.compile("SIMPLII\\s+FINANCIAL"),
                Pattern.compile("\\bSIMPLII\\b")
        ));
        signatures.put(CanadianBank.EQ_BANK, List.of(
                Pattern.compile("\\bEQ\\s+BANK\\b"),
                Pattern.compile("EQUITABLE\\s+BANK")
        ));
        signatures.put(CanadianBank.DESJARDINS, List.of(
                Pattern.compile("\\bDESJARDINS\\b"),
                Pattern.compile("CAISSE\\s+DESJARDINS")
        ));
        signatures.put(CanadianBank.NATIONAL_BANK, List.of(
                Pattern.compile("NATIONAL\\s+BANK\\s+OF\\s+CANADA"),
                Pattern.compile("BANQUE\\s+NATIONALE")
        ));
        signatures.put(CanadianBank.RBC, List.of(
                Pattern.compile("ROYAL\\s+BANK\\s+OF\\s+CANADA"),
                Pattern.compile("\\bRBC\\b")
        ));
        signatures.put(CanadianBank.TD, List.of(
                Pattern.compile("TD\\s+CANADA\\s+TRUST"),
                Pattern.compile("TORONTO-DOMINION\\s+BANK"),
                Pattern.compile("\\bTD\\s+BANK\\b")
        ));
        signatures.put(CanadianBank.SCOTIABANK, List.of(
                Pattern.compile("\\bSCOTIABANK\\b"),
                Pattern.compile("BANK\\s+OF\\s+NOVA\\s+SCOTIA")
        ));
        signatures.put(CanadianBank.BMO, List.of(
                Pattern.compile("BANK\\s+OF\\s+MONTREAL"),
                Pattern.compile("\\bBMO\\b")
        ));
        signatures.put(CanadianBank.CIBC, List.of(
                Pattern.compile("CANADIAN\\s+IMPERIAL\\s+BANK\\s+OF\\s+COMMERCE"),
                Pattern.compile("\\bCIBC\\b")
        ));
    }

    public ParsedStepResult<CanadianBank> identify(String rawText) {
        if (rawText == null || rawText.isBlank()) {
            return ParsedStepResult.bypassed("BANK_IDENTIFIER", "EMPTY_TEXT");
        }
        String upper = rawText.toUpperCase(Locale.CANADA);
        String header = upper.length() > HEADER_SCAN_LIMIT ? upper.substring(0, HEADER_SCAN_LIMIT) : upper;

        CanadianBank match = findMatch(header);
        if (match == null && upper.length() > HEADER_SCAN_LIMIT) {
            match = findMatch(upper);
        }
        if (match == null) {
            return ParsedStepResult.bypassed("BANK_IDENTIFIER", "BANK_NOT_RECOGNIZED");
        }
        return ParsedStepResult.success("BANK_IDENTIFIER", match);
    }

    private CanadianBank findMatch(String text) {
        for (Map.Entry<CanadianBank, List<Pattern>> entry : signatures.entrySet()) {
            for (Pattern pattern : entry.getValue()) {
                if (pattern.matcher(text).find()) {
                    return entry.getKey();
                }
            }
        }
        return null;
    }
}