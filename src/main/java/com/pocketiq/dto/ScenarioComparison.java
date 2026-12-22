package com.pocketiq.dto;

import java.util.List;

/**
 * Several scenarios measured against one baseline, in the order they were sent.
 * safestScenario is the one with the smallest shortfall, and on a tie the highest ending balance.
 */
public record ScenarioComparison(
        Projection baseline,
        List<ScenarioSummary> scenarios,
        String safestScenario,
        List<String> notes
) {
}
