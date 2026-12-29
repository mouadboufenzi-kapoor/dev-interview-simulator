package com.interview.simulator.admin.challenge.service;

import com.interview.simulator.admin.challenge.dto.ChallengeExportManifest;
import com.interview.simulator.admin.challenge.dto.ChallengeExportManifest.ExcludedQuestion;
import com.interview.simulator.admin.challenge.dto.ChallengeExportManifest.ProfileReference;
import com.interview.simulator.admin.challenge.dto.ChallengeImportRequest.ImportedOption;
import com.interview.simulator.admin.challenge.dto.ChallengeImportRequest.ImportedQuestion;
import com.interview.simulator.challenge.entity.Challenge;
import com.interview.simulator.challenge.entity.ChallengeOption;
import com.interview.simulator.challenge.entity.ContentStatus;
import com.interview.simulator.challenge.repository.ChallengeRepository;
import com.interview.simulator.exception.ApiException;
import com.interview.simulator.profile.entity.Profile;
import com.interview.simulator.profile.repository.ProfileRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class ChallengeExportService {

    private static final String DEVELOPER_CODE = "DEVELOPER";
    private static final String LEGACY_PREFIX = "legacy-";
    private static final String LOCAL_PREFIX = "local-";
    private static final String CODE_SEPARATOR = ",";
    private static final int MAX_PAGE_SIZE = 100;

    private final ChallengeRepository challengeRepository;
    private final ProfileRepository profileRepository;
    private final ChallengeImportService challengeImportService;

    public ChallengeExportService(
            ChallengeRepository challengeRepository,
            ProfileRepository profileRepository,
            ChallengeImportService challengeImportService) {
        this.challengeRepository = challengeRepository;
        this.profileRepository = profileRepository;
        this.challengeImportService = challengeImportService;
    }

    @Transactional(readOnly = true)
    public ExportPage export(
            String profileCodes,
            ContentStatus status,
            int page,
            int size) {
        List<String> codes = requestedCodes(profileCodes);
        validatePaging(page, size);
        Page<Long> ids = challengeRepository.findExportIds(new HashSet<>(codes), status, PageRequest.of(page, size));
        Map<Long, Challenge> byId = challengeRepository.findAllById(ids.getContent()).stream()
                .collect(Collectors.toMap(Challenge::getId, challenge -> challenge));
        List<Challenge> challenges = ids.getContent().stream()
                .map(byId::get)
                .filter(Objects::nonNull)
                .toList();
        List<ImportedQuestion> exportable = evaluate(codes, status, challenges).stream()
                .filter(verdict -> verdict.problems().isEmpty())
                .map(Verdict::question)
                .toList();
        return new ExportPage(exportable, ids.getTotalElements());
    }

    @Transactional(readOnly = true)
    public ChallengeExportManifest manifest(String profileCodes, ContentStatus status) {
        List<String> codes = requestedCodes(profileCodes);
        List<Verdict> verdicts = evaluate(codes, status);
        List<ImportedQuestion> exportable = verdicts.stream()
                .filter(verdict -> verdict.problems().isEmpty())
                .map(Verdict::question)
                .toList();
        List<String> categories = exportable.stream()
                .flatMap(question -> question.categories().stream())
                .distinct()
                .sorted()
                .toList();
        List<String> skills = exportable.stream()
                .flatMap(question -> question.skills().stream())
                .distinct()
                .sorted()
                .toList();
        Map<String, Profile> byCode = profileRepository.findByCodeIn(new HashSet<>(codes)).stream()
                .collect(Collectors.toMap(Profile::getCode, profile -> profile));
        List<ProfileReference> profiles = codes.stream()
                .map(byCode::get)
                .filter(Objects::nonNull)
                .map(profile -> new ProfileReference(
                        profile.getCode(), profile.getName(), profile.isActive()))
                .toList();
        List<ExcludedQuestion> excluded = verdicts.stream()
                .filter(verdict -> !verdict.problems().isEmpty())
                .map(verdict -> new ExcludedQuestion(
                        verdict.challenge().getId(),
                        verdict.question().externalId(),
                        verdict.challenge().getTitle(),
                        List.copyOf(verdict.problems())))
                .toList();
        return new ChallengeExportManifest(
                status.name(),
                codes,
                verdicts.size(),
                exportable.size(),
                excluded.size(),
                profiles,
                categories,
                skills,
                excluded);
    }

    private List<Verdict> evaluate(List<String> codes, ContentStatus status) {
        return evaluate(codes, status, challengeRepository.findForExport(new HashSet<>(codes), status));
    }

    private List<Verdict> evaluate(List<String> codes, ContentStatus status, List<Challenge> challenges) {
        Set<String> requested = new LinkedHashSet<>(codes);
        List<Verdict> verdicts = new ArrayList<>();
        for (Challenge challenge : challenges) {
            List<String> filteredProfiles = challenge.getProfiles().stream()
                    .map(Profile::getCode)
                    .filter(requested::contains)
                    .sorted()
                    .toList();
            String exportExternalId = exportExternalId(challenge);
            if (filteredProfiles.isEmpty()) {
                verdicts.add(new Verdict(challenge,
                        toQuestion(challenge, exportExternalId, List.of()),
                        List.of("Aucun des profils demandés n'est associé à cette question.")));
                continue;
            }
            ImportedQuestion question = toQuestion(challenge, exportExternalId, filteredProfiles);
            List<String> problems = new ArrayList<>(challengeImportService.importProblems(question, status, false));
            if (exportExternalId == null || exportExternalId.isBlank()) {
                problems.add("L'identifiant externe est obligatoire.");
            } else if (exportExternalId.startsWith(LEGACY_PREFIX)) {
                problems.add("Un identifiant externe ne peut pas commencer par « legacy- ».");
            }
            if (challenge.getContentHash() != null) {
                String recomputed = challengeImportService.contentHashOf(question);
                if (!challenge.getContentHash().equals(recomputed)) {
                    problems.add("Le hash du contenu n'est pas reproductible à l'export.");
                }
            }
            verdicts.add(new Verdict(challenge, question, problems));
        }
        return verdicts;
    }

    private ImportedQuestion toQuestion(
            Challenge challenge,
            String exportExternalId,
            List<String> profileCodes) {
        List<ImportedOption> options = challenge.getOptions().stream()
                .sorted(Comparator.comparingInt(ChallengeOption::getDisplayOrder))
                .map(option -> new ImportedOption(
                        option.getContent(),
                        option.isCorrect(),
                        option.getSeverity(),
                        option.getExplanation(),
                        option.getDisplayOrder()))
                .toList();
        Set<String> categories = challenge.getCategories().stream()
                .map(category -> category.getName())
                .sorted()
                .collect(Collectors.toCollection(LinkedHashSet::new));
        Set<String> skills = challenge.getSkills().stream()
                .map(skill -> skill.getName())
                .sorted()
                .collect(Collectors.toCollection(LinkedHashSet::new));
        String scenario = challenge.getScenario() == null ? null : challenge.getScenario().getTitle();
        String scenarioDescription = challenge.getScenario() == null
                ? null
                : challenge.getScenario().getDescription();
        return new ImportedQuestion(
                exportExternalId,
                challenge.getTitle(),
                challenge.getType(),
                challenge.getDifficulty(),
                challenge.getSelectionType(),
                challenge.getContext(),
                challenge.getQuestion(),
                challenge.getCodeSnippet(),
                challenge.getCodeLanguage(),
                challenge.getExplanation(),
                challenge.getRevealedInformation(),
                challenge.getTradeoff(),
                challenge.getEstimatedTimeSeconds(),
                challenge.getPoints(),
                categories,
                skills,
                new LinkedHashSet<>(profileCodes),
                scenario,
                scenarioDescription,
                challenge.getStepOrder(),
                options);
    }

    private String exportExternalId(Challenge challenge) {
        String externalId = challenge.getExternalId();
        if (externalId != null && externalId.startsWith(LEGACY_PREFIX)) {
            return LOCAL_PREFIX + externalId.substring(LEGACY_PREFIX.length());
        }
        return externalId;
    }

    private List<String> requestedCodes(String profileCodes) {
        if (profileCodes == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Le paramètre profileCodes est obligatoire (codes séparés par des virgules).");
        }
        List<String> codes = Arrays.stream(profileCodes.split(CODE_SEPARATOR, -1))
                .map(String::trim)
                .filter(code -> !code.isEmpty())
                .distinct()
                .toList();
        if (codes.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Le paramètre profileCodes est obligatoire (codes séparés par des virgules).");
        }
        if (codes.stream().anyMatch(code -> DEVELOPER_CODE.equalsIgnoreCase(code))) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Le profil DEVELOPER ne peut pas être exporté.");
        }
        Set<String> found = profileRepository.findByCodeIn(new HashSet<>(codes)).stream()
                .map(Profile::getCode)
                .collect(Collectors.toSet());
        List<String> missing = codes.stream().filter(code -> !found.contains(code)).toList();
        if (!missing.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Profil(s) inconnu(s) : " + String.join(", ", missing) + ".");
        }
        return codes;
    }

    private void validatePaging(int page, int size) {
        if (page < 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Le numéro de page doit être supérieur ou égal à 0.");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "La taille de page doit être comprise entre 1 et " + MAX_PAGE_SIZE + ".");
        }
    }

    private record Verdict(
            Challenge challenge,
            ImportedQuestion question,
            List<String> problems) {
    }

    public record ExportPage(
            List<ImportedQuestion> questions,
            long total) {
    }
}
