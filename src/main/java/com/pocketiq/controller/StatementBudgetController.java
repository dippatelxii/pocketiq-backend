package com.pocketiq.controller;

import com.pocketiq.dto.RecurringBillsResponse;
import com.pocketiq.dto.StatementSpendingSummary;
import com.pocketiq.service.StatementBudgetService;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/statements")
@CrossOrigin(origins = "http://localhost:4200")
public class StatementBudgetController {

    private final StatementBudgetService statementBudgetService;

    public StatementBudgetController(StatementBudgetService statementBudgetService) {
        this.statementBudgetService = statementBudgetService;
    }

    /** Bills that repeat in the uploaded statements, marked when the student already entered them. */
    @GetMapping("/recurring-bills")
    public RecurringBillsResponse recurringBills() {
        return statementBudgetService.recurringBills();
    }

    /** Average monthly income and spending per category, without transfers between own accounts. */
    @GetMapping("/spending")
    public StatementSpendingSummary spending() {
        return statementBudgetService.spending();
    }
}
