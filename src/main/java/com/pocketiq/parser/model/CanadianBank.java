package com.pocketiq.parser.model;

public enum CanadianBank {
    TANGERINE("TANGERINE", "Tangerine"),
    SIMPLII("SIMPLII", "Simplii Financial"),
    EQ_BANK("EQ_BANK", "EQ Bank"),
    DESJARDINS("DESJARDINS", "Desjardins"),
    NATIONAL_BANK("NATIONAL_BANK", "National Bank of Canada"),
    RBC("RBC", "Royal Bank of Canada"),
    TD("TD", "TD Canada Trust"),
    SCOTIABANK("SCOTIABANK", "Scotiabank"),
    BMO("BMO", "Bank of Montreal"),
    CIBC("CIBC", "Canadian Imperial Bank of Commerce"),
    UNKNOWN("UNKNOWN", "Unknown");

    private final String code;
    private final String displayName;

    CanadianBank(String code, String displayName) {
        this.code = code;
        this.displayName = displayName;
    }

    public String getCode() { return code; }
    public String getDisplayName() { return displayName; }
}
