package com.pocketiq.controller;

import com.pocketiq.dto.UpcomingPaymentRequest;
import com.pocketiq.dto.UpcomingPaymentResponse;
import com.pocketiq.service.UpcomingPaymentService;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/onboarding/upcoming-payments")
@CrossOrigin(origins = "http://localhost:4200")
public class UpcomingPaymentController {

    private final UpcomingPaymentService upcomingPaymentService;

    public UpcomingPaymentController(UpcomingPaymentService upcomingPaymentService) {
        this.upcomingPaymentService = upcomingPaymentService;
    }

    @GetMapping
    public List<UpcomingPaymentResponse> getAll() {
        return upcomingPaymentService.getAll();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public UpcomingPaymentResponse create(@Valid @RequestBody UpcomingPaymentRequest request) {
        return upcomingPaymentService.create(request);
    }

    @PutMapping("/{id}")
    public UpcomingPaymentResponse update(
            @PathVariable Long id,
            @Valid @RequestBody UpcomingPaymentRequest request) {

        return upcomingPaymentService.update(id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        upcomingPaymentService.delete(id);
    }
}
