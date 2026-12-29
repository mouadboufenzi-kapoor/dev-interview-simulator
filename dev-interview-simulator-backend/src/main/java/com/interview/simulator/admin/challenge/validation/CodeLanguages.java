package com.interview.simulator.admin.challenge.validation;

import java.util.List;
import java.util.Locale;

public final class CodeLanguages {

    private static final List<String> ALLOWED = List.of(
            "java", "typescript", "javascript", "python", "php", "csharp", "sql", "bash",
            "yaml", "dockerfile", "terraform", "prompt");

    private CodeLanguages() {
    }

    public static boolean isAllowed(String language) {
        return language != null && ALLOWED.contains(language.trim().toLowerCase(Locale.ROOT));
    }

    public static String promptList() {
        return String.join(", ", ALLOWED);
    }
}
