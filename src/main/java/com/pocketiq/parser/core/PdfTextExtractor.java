package com.pocketiq.parser.core;

import com.pocketiq.parser.config.ParserConfig;
import com.pocketiq.parser.security.SensitiveDataSanitizer;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.IOUtils;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;

import java.io.IOException;

@Component
public class PdfTextExtractor {

    private final ParserConfig config;
    private final SensitiveDataSanitizer sanitizer;

    public PdfTextExtractor(ParserConfig config, SensitiveDataSanitizer sanitizer) {
        this.config = config;
        this.sanitizer = sanitizer;
    }

    /**
     * Loads and extracts text strictly in RAM (no disk temp files) and zeros pdfBytes in finally.
     * Note: JVM Strings are immutable, so callers must never log, cache, or serialize the returned text.
     */
    public String extractTextAndWipeBuffer(byte[] pdfBytes) {
        if (pdfBytes == null || pdfBytes.length == 0) {
            return null;
        }
        try (PDDocument document = Loader.loadPDF(
                pdfBytes, "", null, null, IOUtils.createMemoryOnlyStreamCache())) {

            if (document.getNumberOfPages() <= 0 || document.getNumberOfPages() > config.getMaxPages()) {
                return null;
            }
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            stripper.setLineSeparator("\n");
            String text = stripper.getText(document);
            return (text == null || text.isBlank()) ? null : text;
        } catch (InvalidPasswordException ex) {
            throw new IllegalStateException("PDF_PASSWORD_PROTECTED");
        } catch (IOException ex) {
            throw new IllegalStateException("PDF_EXTRACTION_FAILED");
        } finally {
            sanitizer.wipe(pdfBytes);
        }
    }
}