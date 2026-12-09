package com.interview.simulator.admin.challenge.dto;

import java.util.List;

public record ChallengeExportManifest(
        String status,
        List<String> profileCodes,
        long total,
        long exportable,
        long excluded,
        List<ProfileReference> profiles,
        List<String> categories,
        List<String> skills,
        List<ExcludedQuestion> excludedQuestions
) {

    public record ProfileReference(
            String code,
            String name,
            boolean active
    ) {
    }

    public record ExcludedQuestion(
            Long id,
            String externalId,
            String title,
            List<String> problems
    ) {
    }
}
