package com.interview.simulator.admin.config.dto;

import java.util.List;

public record ConfigImportReport(
        boolean dryRun,
        boolean overwrite,
        boolean applied,
        List<Item> toCreate,
        List<Item> existing,
        List<Item> ignored,
        List<String> warnings,
        List<Issue> errors
) {

    public record Item(
            String type,
            String key,
            String detail
    ) {
    }

    public record Issue(
            String path,
            String message
    ) {
    }
}
