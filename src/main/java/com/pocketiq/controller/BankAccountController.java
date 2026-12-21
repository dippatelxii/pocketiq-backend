package com.pocketiq.controller;

import com.pocketiq.dto.BankAccountRequest;
import com.pocketiq.dto.BankAccountResponse;
import com.pocketiq.service.BankAccountService;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/onboarding/bank-accounts")
@CrossOrigin(origins = "http://localhost:4200")
public class BankAccountController {

    private final BankAccountService bankAccountService;

    public BankAccountController(BankAccountService bankAccountService) {
        this.bankAccountService = bankAccountService;
    }

    @GetMapping
    public List<BankAccountResponse> getAll() {
        return bankAccountService.getAll();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BankAccountResponse create(@Valid @RequestBody BankAccountRequest request) {
        return bankAccountService.create(request);
    }

    @PutMapping("/{id}")
    public BankAccountResponse update(
            @PathVariable Long id,
            @Valid @RequestBody BankAccountRequest request) {

        return bankAccountService.update(id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        bankAccountService.delete(id);
    }
}
