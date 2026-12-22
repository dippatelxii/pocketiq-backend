package com.pocketiq.parser.web;

import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.RequestMethod;
import com.pocketiq.parser.BankStatementImportService;
import com.pocketiq.parser.config.ParserConfig;
import com.pocketiq.parser.model.CanadianBank;
import com.pocketiq.parser.persistence.SavedStatementSummary;
import com.pocketiq.parser.security.SensitiveDataSanitizer;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.security.Principal;
import java.util.Locale;
import java.util.Map;

@RestController
@RequestMapping("/api/statements")
@CrossOrigin(
        origins = "http://localhost:4200",
        allowedHeaders = "*",
        methods = { RequestMethod.POST, RequestMethod.OPTIONS },
        allowCredentials = "true"
)
public class StatementUploadController {

    private final BankStatementImportService importService;
    private final ParserConfig config;
    private final SensitiveDataSanitizer sanitizer;

    public StatementUploadController(
            BankStatementImportService importService,
            ParserConfig config,
            SensitiveDataSanitizer sanitizer
    ) {
        this.importService = importService;
        this.config = config;
        this.sanitizer = sanitizer;
    }

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> uploadStatement(
            @RequestParam("bank") String bank,
            @RequestParam("file") MultipartFile file,
            Principal principal
    ) {
        if (principal == null || principal.getName() == null || principal.getName().isBlank()) {
            return ResponseEntity.status(401)
                    .body(Map.of("inserted", false, "message", "Authentication required."));
        }

        CanadianBank selectedBank = resolveBank(bank);
        if (selectedBank == null) {
            return ResponseEntity.badRequest()
                    .body(Map.of("inserted", false, "message", "Please select a supported Canadian bank."));
        }

        if (file == null || file.isEmpty()) {
            return ResponseEntity.badRequest()
                    .body(Map.of("inserted", false, "message", "Please attach a PDF bank statement."));
        }

        if (file.getSize() > config.getMaxFileSizeBytes()) {
            return ResponseEntity.status(413)
                    .body(Map.of("inserted", false, "message", "File exceeds the 10 MB limit."));
        }

        // Swap userId with your UserRepository/JWT ID claim if user_id differs from principal.getName()
        String authenticatedUser = principal.getName();
        byte[] pdfBytes = null;

        try {
            pdfBytes = file.getBytes();
            SavedStatementSummary summary = importService.importStatement(
                    pdfBytes,
                    selectedBank,
                    authenticatedUser,
                    authenticatedUser
            );

            if (!summary.inserted()) {
                return ResponseEntity.status(422).body(summary);
            }
            return ResponseEntity.ok(summary);
        } catch (IOException ex) {
            return ResponseEntity.badRequest()
                    .body(Map.of("inserted", false, "message", "Unable to read the uploaded PDF file."));
        } finally {
            sanitizer.wipe(pdfBytes);
        }
    }

    private CanadianBank resolveBank(String rawBank) {
        if (rawBank == null || rawBank.isBlank()) {
            return null;
        }
        return switch (rawBank.trim().toUpperCase(Locale.CANADA)) {
            case "BMO", "BANK OF MONTREAL (BMO)" -> CanadianBank.BMO;
            case "CIBC" -> CanadianBank.CIBC;
            case "DESJARDINS" -> CanadianBank.DESJARDINS;
            case "EQ_BANK", "EQ BANK" -> CanadianBank.EQ_BANK;
            case "NATIONAL_BANK", "NATIONAL BANK OF CANADA" -> CanadianBank.NATIONAL_BANK;
            case "RBC", "RBC (ROYAL BANK OF CANADA)" -> CanadianBank.RBC;
            case "SCOTIABANK" -> CanadianBank.SCOTIABANK;
            case "SIMPLII", "SIMPLII FINANCIAL" -> CanadianBank.SIMPLII;
            case "TANGERINE" -> CanadianBank.TANGERINE;
            case "TD", "TD CANADA TRUST" -> CanadianBank.TD;
            default -> null;
        };
    }
}
