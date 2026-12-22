package com.pocketiq.controller;

import com.pocketiq.dto.ScenarioContextResponse;
import com.pocketiq.dto.ScenarioSimulationRequest;
import com.pocketiq.dto.ScenarioSimulationResponse;
import com.pocketiq.service.ScenarioService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/scenarios")
@CrossOrigin(origins = "http://localhost:4200")
public class ScenarioController {
    private final ScenarioService scenarioService;
    public ScenarioController(ScenarioService scenarioService) { this.scenarioService = scenarioService; }

    @org.springframework.web.bind.annotation.GetMapping("/context")
    public ScenarioContextResponse getContext() { return scenarioService.getContext(); }

    @org.springframework.web.bind.annotation.GetMapping("/comparison")
    public com.pocketiq.dto.ScenarioComparisonResponse getPlannedVsActual(
            @org.springframework.web.bind.annotation.RequestParam(defaultValue = "CAD") String currency,
            @org.springframework.web.bind.annotation.RequestParam(required = false) String month) {
        java.time.YearMonth selectedMonth = (month == null || month.isBlank())
                ? null : java.time.YearMonth.parse(month);
        return scenarioService.getPlannedVsActual(currency, selectedMonth);
    }

    @PostMapping("/simulate")
    public ScenarioSimulationResponse simulate(@Valid @RequestBody ScenarioSimulationRequest request) {
        return scenarioService.simulate(request);
    }
}
