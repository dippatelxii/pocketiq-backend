package com.pocketiq.dto;

import java.math.BigDecimal;
import java.util.List;

public record ScenarioContextResponse(List<AccountOption> accounts) {
    public record AccountOption(Long id, String accountName, String institutionName, String accountType, BigDecimal balance, String currency) {}
}
