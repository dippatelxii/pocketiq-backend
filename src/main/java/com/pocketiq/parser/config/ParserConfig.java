package com.pocketiq.parser.config;

import org.springframework.stereotype.Component;

@Component
public class ParserConfig {

    private final long maxFileSizeBytes = 10L * 1024 * 1024; // 10 MB
    private final int maxPages = 50;
    private final int maxLineLength = 500;
    private final int maxTransactions = 5000;
    private final int maxDescriptionLength = 255;
    private final boolean allowPartialInsert = true;

    public long getMaxFileSizeBytes() { return maxFileSizeBytes; }
    public int getMaxPages() { return maxPages; }
    public int getMaxLineLength() { return maxLineLength; }
    public int getMaxTransactions() { return maxTransactions; }
    public int getMaxDescriptionLength() { return maxDescriptionLength; }
    public boolean isAllowPartialInsert() { return allowPartialInsert; }
}