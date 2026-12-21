package com.pocketiq.service;

import com.pocketiq.dto.UpcomingPaymentRequest;
import com.pocketiq.dto.UpcomingPaymentResponse;
import com.pocketiq.entity.UpcomingPayment;
import com.pocketiq.exception.ResourceNotFoundException;
import com.pocketiq.repository.UpcomingPaymentRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class UpcomingPaymentService {

    private final UpcomingPaymentRepository upcomingPaymentRepository;
    private final StudentProfileService studentProfileService;
    private final CurrentUserService currentUserService;

    public UpcomingPaymentService(
            UpcomingPaymentRepository upcomingPaymentRepository,
            StudentProfileService studentProfileService,
            CurrentUserService currentUserService) {

        this.upcomingPaymentRepository = upcomingPaymentRepository;
        this.studentProfileService = studentProfileService;
        this.currentUserService = currentUserService;
    }

    @Transactional(readOnly = true)
    public List<UpcomingPaymentResponse> getAll() {
        return upcomingPaymentRepository
                .findByStudentProfileUserIdOrderByIdAsc(currentUserService.getCurrentUserId())
                .stream()
                .map(UpcomingPaymentResponse::from)
                .toList();
    }

    @Transactional
    public UpcomingPaymentResponse create(UpcomingPaymentRequest request) {
        return save(new UpcomingPayment(studentProfileService.requireCurrentProfile()), request);
    }

    @Transactional
    public UpcomingPaymentResponse update(Long id, UpcomingPaymentRequest request) {
        return save(findOwned(id), request);
    }

    @Transactional
    public void delete(Long id) {
        upcomingPaymentRepository.delete(findOwned(id));
    }

    private UpcomingPayment findOwned(Long id) {
        return upcomingPaymentRepository
                .findByIdAndStudentProfileUserId(id, currentUserService.getCurrentUserId())
                .orElseThrow(() -> new ResourceNotFoundException("Upcoming payment not found"));
    }

    private UpcomingPaymentResponse save(UpcomingPayment payment, UpcomingPaymentRequest request) {

        DateRules.requireNotPast("dueDate", request.dueDate(), payment.getDueDate());

        payment.setPaymentName(request.paymentName().trim());
        payment.setAmount(request.amount());
        payment.setDueDate(request.dueDate());
        payment.setCurrency(request.currency());
        payment.setPaid(request.isPaid());
        payment.setNotes(request.notes());

        // Flushed so that the response carries the new updatedAt
        return UpcomingPaymentResponse.from(upcomingPaymentRepository.saveAndFlush(payment));
    }
}
