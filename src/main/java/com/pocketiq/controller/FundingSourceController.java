package com.pocketiq.controller;

import com.pocketiq.dto.FundingSourceRequest;
import com.pocketiq.dto.FundingSourceResponse;
import com.pocketiq.service.FundingSourceService;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/onboarding/funding-sources")
@CrossOrigin(origins = "http://localhost:4200")
public class FundingSourceController {

    private final FundingSourceService fundingSourceService;

    public FundingSourceController(FundingSourceService fundingSourceService) {
        this.fundingSourceService = fundingSourceService;
    }

    @GetMapping
    public List<FundingSourceResponse> getAll() {
        return fundingSourceService.getAll();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public FundingSourceResponse create(@Valid @RequestBody FundingSourceRequest request) {
        return fundingSourceService.create(request);
    }

    @PutMapping("/{id}")
    public FundingSourceResponse update(
            @PathVariable Long id,
            @Valid @RequestBody FundingSourceRequest request) {

        return fundingSourceService.update(id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        fundingSourceService.delete(id);
    }
}
