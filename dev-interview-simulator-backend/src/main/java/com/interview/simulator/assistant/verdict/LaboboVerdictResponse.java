package com.interview.simulator.assistant.verdict;

import com.interview.simulator.assistant.dto.DebriefNextStep;

public record LaboboVerdictResponse(
        String stamp,
        String stampLabel,
        String sentence,
        String strong,
        String weak,
        long completedSimulations,
        DebriefNextStep nextStep) {
}
