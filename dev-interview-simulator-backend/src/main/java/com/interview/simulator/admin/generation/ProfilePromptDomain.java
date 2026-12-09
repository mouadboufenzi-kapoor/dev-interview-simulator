package com.interview.simulator.admin.generation;

import com.interview.simulator.profile.entity.Profile;

import java.util.Collection;
import java.util.Comparator;
import java.util.stream.Collectors;

public final class ProfilePromptDomain {

    public static final String DEVELOPER_CODE = "DEVELOPER";

    private ProfilePromptDomain() {
    }

    public static boolean isDeveloperOnly(Collection<Profile> profiles) {
        return !profiles.isEmpty()
                && profiles.stream().allMatch(profile -> DEVELOPER_CODE.equals(profile.getCode()));
    }

    public static String describe(Collection<Profile> profiles) {
        return profiles.stream()
                .sorted(Comparator.comparing(Profile::getCode))
                .map(ProfilePromptDomain::line)
                .collect(Collectors.joining("\n"));
    }

    public static String guidelines(Collection<Profile> profiles) {
        String guidelines = profiles.stream()
                .sorted(Comparator.comparing(Profile::getCode))
                .map(Profile::getGenerationGuidelines)
                .filter(value -> value != null && !value.isBlank())
                .collect(Collectors.joining("\n"));
        return guidelines.isEmpty() ? null : guidelines;
    }

    private static String line(Profile profile) {
        String description = profile.getDescription();
        return description == null || description.isBlank()
                ? profile.getName()
                : profile.getName() + " — " + description;
    }
}
