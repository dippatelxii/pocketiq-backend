package com.pocketiq.parser.core;

import com.pocketiq.parser.model.ParseStatus;
import java.util.List;
import com.pocketiq.parser.config.ParserConfig;
import com.pocketiq.parser.model.CanadianBank;
import com.pocketiq.parser.model.ParsedBankStatement;
import com.pocketiq.parser.model.ParsedStepResult;
import com.pocketiq.parser.security.PdfSecurityValidator;
import com.pocketiq.parser.security.SensitiveDataSanitizer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Optional;

@Service
public class BankStatementParsingService {

    private static final Logger log = LoggerFactory.getLogger(BankStatementParsingService.class);

    private final PdfSecurityValidator securityValidator;
    private final PdfTextExtractor textExtractor;
    private final BankIdentifier bankIdentifier;
    private final BankParserRegistry parserRegistry;
    private final SensitiveDataSanitizer sanitizer;
    private final ParserConfig config;

    public BankStatementParsingService(
            PdfSecurityValidator securityValidator,
            PdfTextExtractor textExtractor,
            BankIdentifier bankIdentifier,
            BankParserRegistry parserRegistry,
            SensitiveDataSanitizer sanitizer,
            ParserConfig config
    ) {
        this.securityValidator = securityValidator;
        this.textExtractor = textExtractor;
        this.bankIdentifier = bankIdentifier;
        this.parserRegistry = parserRegistry;
        this.sanitizer = sanitizer;
        this.config = config;
    }

    public ParsedBankStatement parsePdf(byte[] pdfBytes, CanadianBank selectedBank) {
        String validationError = securityValidator.validate(pdfBytes);
        if (validationError != null) {
            sanitizer.wipe(pdfBytes);
            log.warn("Statement PDF rejected: code={}", validationError);
            return ParsedBankStatement.failed(validationError);
        }

        String rawText;
        try {
            rawText = textExtractor.extractTextAndWipeBuffer(pdfBytes);
        } catch (IllegalStateException ex) {
            log.warn("Statement PDF extraction failed: code={}", ex.getMessage());
            return ParsedBankStatement.failed(ex.getMessage());
        }

        if (rawText == null || rawText.isBlank()) {
            log.warn("Statement PDF contained no extractable text");
            return ParsedBankStatement.bypassed(
                    selectedBank != null ? selectedBank : CanadianBank.UNKNOWN,
                    "NO_EXTRACTABLE_TEXT"
            );
        }

        // Step 1: Identify the uploaded statement's bank and reject mismatches
        ParsedStepResult<CanadianBank> detectedStep = bankIdentifier.identify(rawText);
        if (selectedBank != null && selectedBank != CanadianBank.UNKNOWN
                && detectedStep.isPresent()
                && detectedStep.value() != CanadianBank.UNKNOWN
                && detectedStep.value() != selectedBank) {
            log.warn("Bank mismatch: selected={}, detected={}",
                    selectedBank.getCode(), detectedStep.value().getCode());
            return new ParsedBankStatement(
                    ParsedStepResult.success("BANK_IDENTIFIER", selectedBank),
                    "BANK_IDENTIFIER",
                    ParsedStepResult.bypassed("OPENING_BALANCE", "INCORRECT_BANK"),
                    ParsedStepResult.bypassed("TOTAL_DEPOSITS", "INCORRECT_BANK"),
                    ParsedStepResult.bypassed("TOTAL_WITHDRAWALS", "INCORRECT_BANK"),
                    ParsedStepResult.bypassed("CLOSING_BALANCE", "INCORRECT_BANK"),
                    ParsedStepResult.bypassed("DETAILED_ACTIVITY", "INCORRECT_BANK"),
                    0,
                    ParseStatus.INCORRECT_BANK,
                    List.of("Incorrect Bank & Statement Configuration")
            );
        }

        ParsedStepResult<CanadianBank> bankStep = (selectedBank != null && selectedBank != CanadianBank.UNKNOWN)
                ? ParsedStepResult.success("BANK_IDENTIFIER", selectedBank)
                : detectedStep;

        // Step 2: Trigger the bank-specific parser
        Optional<BankStatementParser> parserOpt = parserRegistry.findParser(bankStep.value());
        if (parserOpt.isEmpty()) {
            log.info("No parser available for bank={}", bankStep.value().getCode());
            return ParsedBankStatement.bypassed(bankStep.value(), "PARSER_NOT_AVAILABLE");
        }

        // Steps 3–7
        ParsedBankStatement result = parserOpt.get().parse(
                rawText,
                config.getMaxLineLength(),
                config.getMaxTransactions(),
                config.getMaxDescriptionLength()
        );

        log.info("Statement parse completed: {}", result);
        return result;
    }
}