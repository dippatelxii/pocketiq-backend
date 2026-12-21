package com.pocketiq.service;

import com.pocketiq.dto.RecurringExpenseRequest;
import com.pocketiq.dto.RecurringExpenseResponse;
import com.pocketiq.entity.RecurringExpense;
import com.pocketiq.exception.ResourceNotFoundException;
import com.pocketiq.repository.RecurringExpenseRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class RecurringExpenseService {

    private final RecurringExpenseRepository recurringExpenseRepository;
    private final StudentProfileService studentProfileService;
    private final CurrentUserService currentUserService;

    public RecurringExpenseService(
            RecurringExpenseRepository recurringExpenseRepository,
            StudentProfileService studentProfileService,
            CurrentUserService currentUserService) {

        this.recurringExpenseRepository = recurringExpenseRepository;
        this.studentProfileService = studentProfileService;
        this.currentUserService = currentUserService;
    }

    @Transactional(readOnly = true)
    public List<RecurringExpenseResponse> getAll() {
        return recurringExpenseRepository
                .findByStudentProfileUserIdOrderByIdAsc(currentUserService.getCurrentUserId())
                .stream()
                .map(RecurringExpenseResponse::from)
                .toList();
    }

    @Transactional
    public RecurringExpenseResponse create(RecurringExpenseRequest request) {
        return save(new RecurringExpense(studentProfileService.requireCurrentProfile()), request);
    }

    @Transactional
    public RecurringExpenseResponse update(Long id, RecurringExpenseRequest request) {
        return save(findOwned(id), request);
    }

    @Transactional
    public void delete(Long id) {
        recurringExpenseRepository.delete(findOwned(id));
    }

    private RecurringExpense findOwned(Long id) {
        return recurringExpenseRepository
                .findByIdAndStudentProfileUserId(id, currentUserService.getCurrentUserId())
                .orElseThrow(() -> new ResourceNotFoundException("Recurring expense not found"));
    }

    private RecurringExpenseResponse save(RecurringExpense expense, RecurringExpenseRequest request) {

        DateRules.requireNotPast("nextDueDate", request.nextDueDate(), expense.getNextDueDate());

        expense.setExpenseName(request.expenseName().trim());
        expense.setCategory(request.category());
        expense.setAmount(request.amount());
        expense.setFrequency(request.frequency());
        expense.setNextDueDate(request.nextDueDate());
        expense.setExpenseType(request.expenseType());
        expense.setCurrency(request.currency());

        // Flushed so that the response carries the new updatedAt
        return RecurringExpenseResponse.from(recurringExpenseRepository.saveAndFlush(expense));
    }
}
