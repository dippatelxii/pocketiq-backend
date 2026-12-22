package com.pocketiq.parser.security;

import com.pocketiq.parser.config.ParserConfig;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

@Component
public class PdfSecurityValidator {

    private static final byte[] PDF_MAGIC = "%PDF-".getBytes(StandardCharsets.US_ASCII);
    private final ParserConfig config;

    public PdfSecurityValidator(ParserConfig config) {
        this.config = config;
    }

    public String validate(byte[] pdfBytes) {
        if (pdfBytes == null || pdfBytes.length == 0) {
            return "EMPTY_OR_NULL_PDF";
        }
        if (pdfBytes.length > config.getMaxFileSizeBytes()) {
            return "PDF_EXCEEDS_MAX_SIZE";
        }
        if (pdfBytes.length < PDF_MAGIC.length) {
            return "INVALID_PDF_HEADER";
        }
        for (int i = 0; i < PDF_MAGIC.length; i++) {
            if (pdfBytes[i] != PDF_MAGIC[i]) {
                return "INVALID_PDF_HEADER";
            }
        }
        return null;
    }
}