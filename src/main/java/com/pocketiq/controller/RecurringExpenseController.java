package com.pocketiq.controller;

import com.pocketiq.dto.RecurringExpenseRequest;
import com.pocketiq.dto.RecurringExpenseResponse;
import com.pocketiq.service.RecurringExpenseService;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/onboarding/recurring-expenses")
@CrossOrigin(origins = "http://localhost:4200")
public class RecurringExpenseController {

    private final RecurringExpenseService recurringExpenseService;

    public RecurringExpenseController(RecurringExpenseService recurringExpenseService) {
        this.recurringExpenseService = recurringExpenseService;
    }

    @GetMapping
    public List<RecurringExpenseResponse> getAll() {
        return recurringExpenseService.getAll();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RecurringExpenseResponse create(@Valid @RequestBody RecurringExpenseRequest request) {
        return recurringExpenseService.create(request);
    }

    @PutMapping("/{id}")
    public RecurringExpenseResponse update(
            @PathVariable Long id,
            @Valid @RequestBody RecurringExpenseRequest request) {

        return recurringExpenseService.update(id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        recurringExpenseService.delete(id);
    }
}
