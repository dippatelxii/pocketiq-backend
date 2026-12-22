package com.pocketiq.parser;

import com.pocketiq.parser.model.CanadianBank;
import com.pocketiq.parser.model.ParseStatus;
import java.util.List;
import com.pocketiq.parser.config.ParserConfig;
import com.pocketiq.parser.core.BankStatementParsingService;
import com.pocketiq.parser.model.ParsedBankStatement;
import com.pocketiq.parser.persistence.BankStatementPersistenceService;
import com.pocketiq.parser.persistence.SavedStatementSummary;
import com.pocketiq.parser.security.SensitiveDataSanitizer;
import org.springframework.stereotype.Service;

@Service
public class BankStatementImportService {

    private final BankStatementParsingService parsingService;
    private final BankStatementPersistenceService persistenceService;
    private final SensitiveDataSanitizer sanitizer;
    private final ParserConfig config;

    public BankStatementImportService(
            BankStatementParsingService parsingService,
            BankStatementPersistenceService persistenceService,
            SensitiveDataSanitizer sanitizer,
            ParserConfig config
    ) {
        this.parsingService = parsingService;
        this.persistenceService = persistenceService;
        this.sanitizer = sanitizer;
        this.config = config;
    }

    public SavedStatementSummary importStatement(
            byte[] pdfBytes,
            CanadianBank selectedBank,
            String userId,
            String username
    ) {
        if (userId == null || userId.isBlank() || username == null || username.isBlank()) {
            sanitizer.wipe(pdfBytes);
            throw new IllegalArgumentException("Authenticated userId and username are required");
        }

        if (selectedBank == null || selectedBank == CanadianBank.UNKNOWN) {
            sanitizer.wipe(pdfBytes);
            return new SavedStatementSummary(
                    false,
                    null,
                    CanadianBank.UNKNOWN.getCode(),
                    ParseStatus.BYPASSED.name(),
                    0,
                    0,
                    List.of("BANK_NOT_SELECTED")
            );
        }

        ParsedBankStatement parsed = parsingService.parsePdf(pdfBytes, selectedBank);
        
        if (parsed.getStatus() == ParseStatus.INCORRECT_BANK) {
            return new SavedStatementSummary(
                    false,
                    null,
                    parsed.getBank().getCode(),
                    "Incorrect Bank & Statement Configuration",
                    0,
                    0,
                    parsed.getWarnings()
            );
        }
        
        if (!parsed.isReadyForInsert(config.isAllowPartialInsert())) {
            return new SavedStatementSummary(
                    false,
                    null,
                    parsed.getBank().getCode(),
                    parsed.getStatus().name(),
                    0,
                    parsed.getSkippedActivityRows(),
                    parsed.getWarnings()
            );
        }

        return persistenceService.insertParsedStatement(parsed, userId, username);
    }
}