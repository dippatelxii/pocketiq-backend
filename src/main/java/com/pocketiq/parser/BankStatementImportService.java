package com.pocketiq.parser;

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

    public SavedStatementSummary importStatement(byte[] pdfBytes, String userId, String username) {
        if (userId == null || userId.isBlank() || username == null || username.isBlank()) {
            sanitizer.wipe(pdfBytes);
            throw new IllegalArgumentException("Authenticated userId and username are required");
        }

        ParsedBankStatement parsed = parsingService.parsePdf(pdfBytes);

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