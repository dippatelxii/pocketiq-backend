package com.pocketiq.service;

import com.pocketiq.dto.FundingSourceRequest;
import com.pocketiq.dto.FundingSourceResponse;
import com.pocketiq.entity.FundingSource;
import com.pocketiq.enums.FundingFrequency;
import com.pocketiq.exception.InvalidRequestException;
import com.pocketiq.exception.ResourceNotFoundException;
import com.pocketiq.repository.FundingSourceRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class FundingSourceService {

    private final FundingSourceRepository fundingSourceRepository;
    private final StudentProfileService studentProfileService;
    private final CurrentUserService currentUserService;

    public FundingSourceService(
            FundingSourceRepository fundingSourceRepository,
            StudentProfileService studentProfileService,
            CurrentUserService currentUserService) {

        this.fundingSourceRepository = fundingSourceRepository;
        this.studentProfileService = studentProfileService;
        this.currentUserService = currentUserService;
    }

    @Transactional(readOnly = true)
    public List<FundingSourceResponse> getAll() {
        return fundingSourceRepository
                .findByStudentProfileUserIdOrderByIdAsc(currentUserService.getCurrentUserId())
                .stream()
                .map(FundingSourceResponse::from)
                .toList();
    }

    @Transactional
    public FundingSourceResponse create(FundingSourceRequest request) {
        return save(new FundingSource(studentProfileService.requireCurrentProfile()), request);
    }

    @Transactional
    public FundingSourceResponse update(Long id, FundingSourceRequest request) {
        return save(findOwned(id), request);
    }

    @Transactional
    public void delete(Long id) {
        fundingSourceRepository.delete(findOwned(id));
    }

    private FundingSource findOwned(Long id) {
        return fundingSourceRepository
                .findByIdAndStudentProfileUserId(id, currentUserService.getCurrentUserId())
                .orElseThrow(() -> new ResourceNotFoundException("Funding source not found"));
    }

    private FundingSourceResponse save(FundingSource source, FundingSourceRequest request) {

        DateRules.requireNotPast("nextExpectedDate", request.nextExpectedDate(), source.getNextExpectedDate());

        if (request.isRecurring() && request.frequency() == FundingFrequency.ONE_TIME) {
            throw new InvalidRequestException("frequency", "A recurring funding source cannot be one-time");
        }

        source.setSourceType(request.sourceType());
        source.setDescription(request.description());
        source.setEstimatedAmount(request.estimatedAmount());
        source.setCurrency(request.currency());
        source.setFrequency(request.frequency());
        source.setNextExpectedDate(request.nextExpectedDate());
        source.setRecurring(request.isRecurring());
        source.setNotes(request.notes());

        // Flushed so that the response carries the new updatedAt
        return FundingSourceResponse.from(fundingSourceRepository.saveAndFlush(source));
    }
}
