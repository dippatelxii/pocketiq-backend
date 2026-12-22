package com.pocketiq.controller;

import com.pocketiq.dto.ComparisonRequest;
import com.pocketiq.dto.ScenarioComparison;
import com.pocketiq.dto.ScenarioRequest;
import com.pocketiq.dto.ScenarioResult;
import com.pocketiq.service.ScenarioService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/what-if")
@CrossOrigin(origins = "http://localhost:4200")
public class ScenarioController {

    private final ScenarioService scenarioService;

    public ScenarioController(ScenarioService scenarioService) {
        this.scenarioService = scenarioService;
    }

    /** Projects the student's balance without and with the changes, with a plan for any shortfall. Nothing is saved. */
    @PostMapping("/run")
    public ScenarioResult run(@Valid @RequestBody ScenarioRequest request) {
        return scenarioService.run(request);
    }

    /** Runs several scenarios against the same baseline and points out the safest. Nothing is saved. */
    @PostMapping("/compare")
    public ScenarioComparison compare(@Valid @RequestBody ComparisonRequest request) {
        return scenarioService.compare(request);
    }
}
