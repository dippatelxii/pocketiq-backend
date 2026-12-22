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
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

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

        String fileHash = sha256(pdfBytes);
        if (persistenceService.isDuplicate(userId, fileHash)) {
            sanitizer.wipe(pdfBytes);
            return new SavedStatementSummary(
                    false, null, selectedBank.getCode(), "DUPLICATE",
                    0, 0, List.of("This exact statement has already been uploaded."), true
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

        return persistenceService.insertParsedStatement(parsed, userId, username, fileHash);
    }

    /** Returns a stable SHA-256 fingerprint of the exact uploaded PDF bytes. */
    private String sha256(byte[] content) {
        if (content == null || content.length == 0) {
            throw new IllegalArgumentException("Statement file is empty.");
        }
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(content));
        } catch (NoSuchAlgorithmException ex) {
            // SHA-256 is required by every Java implementation; this indicates a broken runtime.
            throw new IllegalStateException("SHA-256 is not available in this Java runtime.", ex);
        }
    }
}