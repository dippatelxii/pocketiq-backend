package com.pocketiq.service;

import com.pocketiq.dto.BankAccountRequest;
import com.pocketiq.dto.BankAccountResponse;
import com.pocketiq.entity.BankAccount;
import com.pocketiq.exception.ResourceNotFoundException;
import com.pocketiq.repository.BankAccountRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class BankAccountService {

    private final BankAccountRepository bankAccountRepository;
    private final StudentProfileService studentProfileService;
    private final CurrentUserService currentUserService;

    public BankAccountService(
            BankAccountRepository bankAccountRepository,
            StudentProfileService studentProfileService,
            CurrentUserService currentUserService) {

        this.bankAccountRepository = bankAccountRepository;
        this.studentProfileService = studentProfileService;
        this.currentUserService = currentUserService;
    }

    @Transactional(readOnly = true)
    public List<BankAccountResponse> getAll() {
        return bankAccountRepository
                .findByStudentProfileUserIdOrderByIdAsc(currentUserService.getCurrentUserId())
                .stream()
                .map(BankAccountResponse::from)
                .toList();
    }

    @Transactional
    public BankAccountResponse create(BankAccountRequest request) {
        return save(new BankAccount(studentProfileService.requireCurrentProfile()), request);
    }

    @Transactional
    public BankAccountResponse update(Long id, BankAccountRequest request) {
        return save(findOwned(id), request);
    }

    @Transactional
    public void delete(Long id) {
        bankAccountRepository.delete(findOwned(id));
    }

    private BankAccount findOwned(Long id) {
        return bankAccountRepository
                .findByIdAndStudentProfileUserId(id, currentUserService.getCurrentUserId())
                .orElseThrow(() -> new ResourceNotFoundException("Bank account not found"));
    }

    private BankAccountResponse save(BankAccount account, BankAccountRequest request) {

        account.setAccountName(request.accountName().trim());
        account.setInstitutionName(request.institutionName().trim());
        account.setAccountType(request.accountType());
        account.setCurrentBalance(request.currentBalance());
        account.setCurrency(request.currency());

        // Flushed so that the response carries the new updatedAt
        return BankAccountResponse.from(bankAccountRepository.saveAndFlush(account));
    }
}
