package com.interview.simulator.admin.config.service;

import com.interview.simulator.admin.config.dto.ConfigDocument;
import com.interview.simulator.admin.config.dto.ConfigDocument.CategoryEntry;
import com.interview.simulator.admin.config.dto.ConfigDocument.PositionEntry;
import com.interview.simulator.admin.config.dto.ConfigDocument.ProfileEntry;
import com.interview.simulator.admin.config.dto.ConfigDocument.SkillEntry;
import com.interview.simulator.admin.config.dto.ConfigImportReport;
import com.interview.simulator.admin.config.dto.ConfigImportReport.Issue;
import com.interview.simulator.admin.config.dto.ConfigImportReport.Item;
import com.interview.simulator.category.entity.Category;
import com.interview.simulator.category.repository.CategoryRepository;
import com.interview.simulator.challenge.entity.ChallengeType;
import com.interview.simulator.challenge.entity.DifficultyLevel;
import com.interview.simulator.exception.ApiException;
import com.interview.simulator.profile.entity.Profile;
import com.interview.simulator.profile.entity.ProfilePlacementPosition;
import com.interview.simulator.profile.entity.ProfilePlacementPositionId;
import com.interview.simulator.profile.repository.ProfilePlacementPositionRepository;
import com.interview.simulator.profile.repository.ProfileRepository;
import com.interview.simulator.skill.entity.Skill;
import com.interview.simulator.skill.repository.SkillRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class AdminConfigService {

    private static final int SUPPORTED_VERSION = 1;
    private static final String DEVELOPER_CODE = "DEVELOPER";
    private static final String CATEGORY_SEPARATOR = ",";
    private static final int MAX_CATEGORY_NAME = 80;
    private static final int MAX_SKILL_NAME = 255;
    private static final int MAX_PROFILE_CODE = 50;
    private static final int MAX_PROFILE_NAME = 255;
    private static final int MAX_GUIDELINES = 2000;
    private static final int MAX_POSITIONS = 10;
    private static final int MAX_POSITION_CATEGORIES = 120;
    private static final String WHITESPACE_PATTERN = "\\s+";
    private static final String SINGLE_SPACE = " ";

    private final ProfileRepository profileRepository;
    private final CategoryRepository categoryRepository;
    private final SkillRepository skillRepository;
    private final ProfilePlacementPositionRepository placementPositionRepository;
    private final TransactionTemplate transactionTemplate;

    public AdminConfigService(
            ProfileRepository profileRepository,
            CategoryRepository categoryRepository,
            SkillRepository skillRepository,
            ProfilePlacementPositionRepository placementPositionRepository,
            TransactionTemplate transactionTemplate) {
        this.profileRepository = profileRepository;
        this.categoryRepository = categoryRepository;
        this.skillRepository = skillRepository;
        this.placementPositionRepository = placementPositionRepository;
        this.transactionTemplate = transactionTemplate;
    }

    @Transactional(readOnly = true)
    public ConfigDocument export(String profileCodes) {
        List<String> codes = parseCodes(profileCodes);
        if (codes.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Le paramètre profileCodes est obligatoire (codes séparés par des virgules).");
        }
        if (codes.stream().anyMatch(code -> DEVELOPER_CODE.equalsIgnoreCase(code))) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Le profil DEVELOPER ne peut pas être exporté.");
        }
        Map<String, Profile> byCode = profileRepository.findByCodeIn(new HashSet<>(codes)).stream()
                .collect(Collectors.toMap(Profile::getCode, Function.identity()));
        List<String> missing = codes.stream().filter(code -> !byCode.containsKey(code)).toList();
        if (!missing.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "Profil(s) inconnu(s) : " + String.join(", ", missing) + ".");
        }
        List<Profile> profiles = codes.stream()
                .map(byCode::get)
                .sorted(Comparator.comparingInt(Profile::getDisplayOrder)
                        .thenComparing(Profile::getCode))
                .toList();

        Map<String, Category> categories = new java.util.TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        profiles.forEach(profile -> profile.getCategories().forEach(category ->
                categories.putIfAbsent(category.getName(), category)));
        List<Skill> skills = skillRepository.findDistinctByProfileIds(
                profiles.stream().map(Profile::getId).toList());

        List<CategoryEntry> categoryEntries = categories.values().stream()
                .map(category -> new CategoryEntry(category.getName(), category.getDescription()))
                .toList();
        List<SkillEntry> skillEntries = skills.stream()
                .map(skill -> new SkillEntry(skill.getName(), skill.getDescription()))
                .toList();
        List<ProfileEntry> profileEntries = profiles.stream()
                .map(this::toProfileEntry)
                .toList();
        return new ConfigDocument(SUPPORTED_VERSION, categoryEntries, skillEntries, profileEntries);
    }

    public ConfigImportReport importConfig(ConfigDocument document, boolean dryRun, boolean overwrite) {
        ImportPlan plan = transactionTemplate.execute(status -> buildPlan(document, overwrite));
        if (plan == null) {
            throw new IllegalStateException("Planification de l'import indisponible.");
        }
        boolean applied = false;
        if (!dryRun && plan.errors().isEmpty()) {
            transactionTemplate.executeWithoutResult(status -> {
                categoryRepository.saveAll(plan.categoriesToCreate());
                skillRepository.saveAll(plan.skillsToCreate());
                plan.categoryUpdates().forEach(update ->
                        categoryRepository.findById(update.id()).ifPresent(category -> {
                            category.setDescription(update.description());
                            categoryRepository.save(category);
                        }));
                plan.skillUpdates().forEach(update ->
                        skillRepository.findById(update.id()).ifPresent(skill -> {
                            skill.setDescription(update.description());
                            skillRepository.save(skill);
                        }));
            });
            plan.profiles().forEach(profilePlan ->
                    transactionTemplate.executeWithoutResult(status -> applyProfile(profilePlan, overwrite)));
            applied = true;
        }
        return new ConfigImportReport(
                dryRun,
                overwrite,
                applied,
                plan.toCreate(),
                plan.existing(),
                plan.ignored(),
                plan.warnings(),
                plan.errors());
    }

    private ProfileEntry toProfileEntry(Profile profile) {
        List<String> categoryNames = profile.getCategories().stream()
                .map(Category::getName)
                .sorted()
                .toList();
        List<ProfilePlacementPosition> positions = placementPositionRepository
                .findByIdProfileIdOrderByIdDisplayOrderAsc(profile.getId());
        List<PositionEntry> positionEntries = positions.isEmpty()
                ? null
                : positions.stream()
                        .map(position -> new PositionEntry(
                                position.getId().getDisplayOrder(),
                                position.getDifficulty(),
                                position.getChallengeType(),
                                splitCategories(position.getCategories())))
                        .toList();
        Set<ChallengeType> allowedTypes = profile.getAllowedTypes().stream()
                .sorted(Comparator.comparing(ChallengeType::name))
                .collect(Collectors.toCollection(LinkedHashSet::new));
        return new ProfileEntry(
                profile.getCode(),
                profile.getName(),
                profile.getDescription(),
                profile.getDisplayOrder(),
                profile.isAnnounced(),
                profile.getGenerationGuidelines(),
                allowedTypes,
                categoryNames,
                positionEntries);
    }

    private ImportPlan buildPlan(ConfigDocument document, boolean overwrite) {
        List<Item> toCreate = new ArrayList<>();
        List<Item> existing = new ArrayList<>();
        List<Item> ignored = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        List<Issue> errors = new ArrayList<>();
        List<Category> categoriesToCreate = new ArrayList<>();
        List<Skill> skillsToCreate = new ArrayList<>();
        List<DescriptionUpdate> categoryUpdates = new ArrayList<>();
        List<DescriptionUpdate> skillUpdates = new ArrayList<>();
        List<ProfilePlan> profilePlans = new ArrayList<>();

        if (document == null) {
            errors.add(new Issue("body", "Le document de configuration est obligatoire."));
            return emptyPlan(toCreate, existing, ignored, warnings, errors);
        }
        if (document.version() == null || document.version() != SUPPORTED_VERSION) {
            errors.add(new Issue("version",
                    "Version de document non prise en charge ; attendu : " + SUPPORTED_VERSION + "."));
        }

        Map<String, Category> categoryByKey = new HashMap<>();
        categoryRepository.findAll().forEach(category ->
                categoryByKey.putIfAbsent(key(category.getName()), category));
        Map<String, Skill> skillByKey = new HashMap<>();
        skillRepository.findAll().forEach(skill ->
                skillByKey.putIfAbsent(key(skill.getName()), skill));

        Map<String, String> declaredCategories = new HashMap<>();
        List<CategoryEntry> categoryEntries = document.categories() == null
                ? List.of()
                : document.categories();
        for (int index = 0; index < categoryEntries.size(); index++) {
            CategoryEntry entry = categoryEntries.get(index);
            String path = "categories[" + index + "]";
            if (entry == null) {
                errors.add(new Issue(path, "La catégorie est obligatoire."));
                continue;
            }
            String name = normalizeText(entry.name());
            String categoryError = categoryNameError(name);
            if (categoryError != null) {
                errors.add(new Issue(path + ".name", categoryError));
                continue;
            }
            String categoryKey = key(name);
            if (declaredCategories.containsKey(categoryKey)) {
                errors.add(new Issue(path + ".name", "Catégorie déclarée plusieurs fois : " + name + "."));
                continue;
            }
            declaredCategories.put(categoryKey, name);
            Category current = categoryByKey.get(categoryKey);
            if (current != null) {
                existing.add(new Item("CATEGORY", name, "existante"));
                String description = normalizeDescription(entry.description());
                if (overwrite && !sameValue(description, current.getDescription())) {
                    categoryUpdates.add(new DescriptionUpdate(current.getId(), description));
                }
            } else {
                categoriesToCreate.add(new Category(name, normalizeDescription(entry.description())));
                toCreate.add(new Item("CATEGORY", name, "créée"));
            }
        }

        Map<String, String> declaredSkills = new HashMap<>();
        List<SkillEntry> skillEntries = document.skills() == null ? List.of() : document.skills();
        for (int index = 0; index < skillEntries.size(); index++) {
            SkillEntry entry = skillEntries.get(index);
            String path = "skills[" + index + "]";
            if (entry == null) {
                errors.add(new Issue(path, "La compétence est obligatoire."));
                continue;
            }
            String name = normalizeText(entry.name());
            String skillError = skillNameError(name);
            if (skillError != null) {
                errors.add(new Issue(path + ".name", skillError));
                continue;
            }
            String skillKey = key(name);
            if (declaredSkills.containsKey(skillKey)) {
                errors.add(new Issue(path + ".name", "Compétence déclarée plusieurs fois : " + name + "."));
                continue;
            }
            declaredSkills.put(skillKey, name);
            Skill current = skillByKey.get(skillKey);
            if (current != null) {
                existing.add(new Item("SKILL", name, "existante"));
                String description = normalizeDescription(entry.description());
                if (overwrite && !sameValue(description, current.getDescription())) {
                    skillUpdates.add(new DescriptionUpdate(current.getId(), description));
                }
            } else {
                skillsToCreate.add(new Skill(name, normalizeDescription(entry.description())));
                toCreate.add(new Item("SKILL", name, "créée"));
            }
        }

        Map<String, Profile> profilesByCode = profileRepository.findAll().stream()
                .collect(Collectors.toMap(Profile::getCode, Function.identity(), (left, right) -> left));
        Map<String, String> profileCodesByName = profilesByCode.values().stream()
                .collect(Collectors.toMap(Profile::getName, Profile::getCode, (left, right) -> left));
        Set<String> declaredProfileCodes = new HashSet<>();
        List<ProfileEntry> profileEntries = document.profiles() == null ? List.of() : document.profiles();
        for (int index = 0; index < profileEntries.size(); index++) {
            ProfileEntry entry = profileEntries.get(index);
            String path = "profiles[" + index + "]";
            if (entry == null) {
                errors.add(new Issue(path, "Le profil est obligatoire."));
                continue;
            }
            String code = normalizeText(entry.code());
            if (DEVELOPER_CODE.equalsIgnoreCase(code)) {
                ignored.add(new Item("PROFILE", DEVELOPER_CODE, "profil figé, ignoré"));
                continue;
            }
            if (code.isEmpty()) {
                errors.add(new Issue(path + ".code", "Le code du profil est obligatoire."));
                continue;
            }
            if (code.length() > MAX_PROFILE_CODE) {
                errors.add(new Issue(path + ".code",
                        "Le code du profil ne peut pas dépasser " + MAX_PROFILE_CODE + " caractères."));
                continue;
            }
            if (!declaredProfileCodes.add(key(code))) {
                errors.add(new Issue(path + ".code", "Profil déclaré plusieurs fois : " + code + "."));
                continue;
            }
            String name = normalizeText(entry.name());
            if (name.isEmpty()) {
                errors.add(new Issue(path + ".name", "Le nom du profil est obligatoire."));
            } else if (name.length() > MAX_PROFILE_NAME) {
                errors.add(new Issue(path + ".name",
                        "Le nom du profil ne peut pas dépasser " + MAX_PROFILE_NAME + " caractères."));
            }
            Integer displayOrder = entry.displayOrder();
            if (displayOrder != null && displayOrder < 0) {
                errors.add(new Issue(path + ".displayOrder",
                        "L'ordre d'affichage doit être supérieur ou égal à 0."));
            }
            String guidelines = normalizeGuidelines(entry.generationGuidelines());
            if (guidelines != null && guidelines.length() > MAX_GUIDELINES) {
                errors.add(new Issue(path + ".generationGuidelines",
                        "Les consignes ne peuvent pas dépasser " + MAX_GUIDELINES + " caractères."));
            }
            Set<ChallengeType> allowedTypes = entry.allowedTypes() == null
                    ? Set.of()
                    : entry.allowedTypes().stream()
                            .filter(java.util.Objects::nonNull)
                            .collect(Collectors.toCollection(LinkedHashSet::new));

            List<String> categoryNames = new ArrayList<>();
            if (entry.categories() != null) {
                for (int categoryIndex = 0; categoryIndex < entry.categories().size(); categoryIndex++) {
                    String categoryName = normalizeText(entry.categories().get(categoryIndex));
                    if (categoryName.isEmpty()) {
                        errors.add(new Issue(path + ".categories[" + categoryIndex + "]",
                                "Une catégorie ne peut pas être vide."));
                        continue;
                    }
                    if (categoryName.contains(CATEGORY_SEPARATOR)) {
                        errors.add(new Issue(path + ".categories[" + categoryIndex + "]",
                                "Une catégorie ne peut pas contenir de virgule."));
                        continue;
                    }
                    String categoryKey = key(categoryName);
                    if (!declaredCategories.containsKey(categoryKey) && !categoryByKey.containsKey(categoryKey)) {
                        errors.add(new Issue(path + ".categories[" + categoryIndex + "]",
                                "Catégorie inconnue : " + categoryName + "."));
                        continue;
                    }
                    if (!categoryNames.contains(categoryName)) {
                        categoryNames.add(categoryName);
                    }
                }
            }

            Profile current = profilesByCode.get(code);
            Set<String> attached = new HashSet<>(categoryNames.stream().map(this::key).toList());
            if (current != null) {
                current.getCategories().forEach(category -> attached.add(key(category.getName())));
            }
            List<PositionPlan> positions = validatePositions(
                    entry.positions(), path + ".positions", attached, allowedTypes, errors);

            boolean create = current == null;
            if (create && profileCodesByName.containsKey(name)) {
                errors.add(new Issue(path + ".name",
                        "Un profil avec ce nom existe déjà (" + profileCodesByName.get(name) + ")."));
            }
            if (!create && overwrite && !name.equals(current.getName())
                    && profileCodesByName.containsKey(name)
                    && !code.equals(profileCodesByName.get(name))) {
                errors.add(new Issue(path + ".name",
                        "Un profil avec ce nom existe déjà (" + profileCodesByName.get(name) + ")."));
            }
            boolean replacePositions = positions != null && positions.size() <= MAX_POSITIONS
                    && (create || overwrite
                            || placementPositionRepository
                                    .findByIdProfileIdOrderByIdDisplayOrderAsc(current.getId()).isEmpty());
            if (create) {
                toCreate.add(new Item("PROFILE", code, "créé inactif"));
            } else {
                existing.add(new Item("PROFILE", code, "existant"));
            }
            if (positions != null) {
                if (replacePositions) {
                    toCreate.add(new Item("POSITION", code,
                            (create ? positions.size() : positions.size()) + " position(s)"));
                } else {
                    existing.add(new Item("POSITION", code, "conservées (overwrite=false)"));
                    warnings.add("Profil " + code
                            + " : positions existantes conservées car overwrite=false.");
                }
            }
            if (!create && positions == null && !current.isActive()) {
                warnings.add("Profil " + code + " : aucune position fournie dans le document.");
            }
            if (!create && !overwrite) {
                if (fieldsDiffer(current, name, entry.description(), displayOrder,
                        entry.announced(), guidelines, allowedTypes)) {
                    warnings.add("Profil " + code + " : champs existants non modifiés car overwrite=false.");
                }
            }
            if (!create) {
                Set<String> linked = current.getCategories().stream()
                        .map(category -> key(category.getName()))
                        .collect(Collectors.toSet());
                for (String categoryName : categoryNames) {
                    if (!linked.contains(key(categoryName))) {
                        toCreate.add(new Item("PROFILE_CATEGORY", code + ":" + categoryName,
                                "lien ajouté"));
                    }
                }
            }
            profilePlans.add(new ProfilePlan(
                    code,
                    name,
                    normalizeDescription(entry.description()),
                    displayOrder == null ? 0 : displayOrder,
                    Boolean.TRUE.equals(entry.announced()),
                    guidelines,
                    allowedTypes,
                    categoryNames,
                    positions,
                    create,
                    replacePositions));
        }

        return new ImportPlan(
                categoriesToCreate,
                skillsToCreate,
                categoryUpdates,
                skillUpdates,
                profilePlans,
                toCreate,
                existing,
                ignored,
                warnings,
                errors);
    }

    private List<PositionPlan> validatePositions(
            List<PositionEntry> entries,
            String path,
            Set<String> attachedCategories,
            Set<ChallengeType> allowedTypes,
            List<Issue> errors) {
        if (entries == null) {
            return null;
        }
        if (entries.isEmpty() || entries.size() > MAX_POSITIONS) {
            errors.add(new Issue(path, "Le mini-test doit contenir entre 1 et " + MAX_POSITIONS + " positions."));
            return null;
        }
        List<PositionPlan> plans = new ArrayList<>();
        for (int index = 0; index < entries.size(); index++) {
            PositionEntry entry = entries.get(index);
            String positionPath = path + "[" + index + "]";
            if (entry == null) {
                errors.add(new Issue(positionPath, "La position est obligatoire."));
                continue;
            }
            if (entry.difficulty() == null) {
                errors.add(new Issue(positionPath + ".difficulty", "La difficulté est obligatoire."));
            }
            if (entry.challengeType() == null) {
                errors.add(new Issue(positionPath + ".challengeType",
                        "Le type de challenge est obligatoire."));
            } else if (!allowedTypes.isEmpty() && !allowedTypes.contains(entry.challengeType())) {
                errors.add(new Issue(positionPath + ".challengeType",
                        "Le type " + entry.challengeType() + " n'est pas autorisé pour ce profil."));
            }
            List<String> categories = new ArrayList<>();
            boolean duplicatedCategory = false;
            if (entry.categories() == null || entry.categories().isEmpty()) {
                errors.add(new Issue(positionPath + ".categories",
                        "Au moins une catégorie est obligatoire."));
            } else {
                for (int categoryIndex = 0; categoryIndex < entry.categories().size(); categoryIndex++) {
                    String categoryName = normalizeText(entry.categories().get(categoryIndex));
                    if (categoryName.isEmpty()) {
                        errors.add(new Issue(positionPath + ".categories[" + categoryIndex + "]",
                                "Une catégorie ne peut pas être vide."));
                        continue;
                    }
                    if (categoryName.contains(CATEGORY_SEPARATOR)) {
                        errors.add(new Issue(positionPath + ".categories[" + categoryIndex + "]",
                                "Une catégorie ne peut pas contenir de virgule."));
                        continue;
                    }
                    if (!attachedCategories.contains(key(categoryName))) {
                        errors.add(new Issue(positionPath + ".categories[" + categoryIndex + "]",
                                "La catégorie « " + categoryName + " » n'est pas rattachée au profil."));
                        continue;
                    }
                    if (categories.contains(categoryName)) {
                        duplicatedCategory = true;
                    } else {
                        categories.add(categoryName);
                    }
                }
                if (duplicatedCategory) {
                    errors.add(new Issue(positionPath + ".categories",
                            "Une catégorie est présente plusieurs fois."));
                }
                if (String.join(CATEGORY_SEPARATOR, categories).length() > MAX_POSITION_CATEGORIES) {
                    errors.add(new Issue(positionPath + ".categories",
                            "Les catégories dépassent " + MAX_POSITION_CATEGORIES + " caractères."));
                }
            }
            if (categories.isEmpty()) {
                continue;
            }
            plans.add(new PositionPlan(entry.difficulty(), entry.challengeType(), categories));
        }
        return plans;
    }

    private void applyProfile(ProfilePlan plan, boolean overwrite) {
        Profile profile = profileRepository.findByCode(plan.code()).orElse(null);
        boolean create = profile == null;
        if (create) {
            profile = new Profile(plan.code(), plan.name(), plan.description());
            profile.setActive(false);
        }
        if (create || overwrite) {
            profile.setName(plan.name());
            profile.setDescription(plan.description());
            profile.setDisplayOrder(plan.displayOrder());
            profile.setAnnounced(plan.announced());
            profile.setGenerationGuidelines(plan.guidelines());
            profile.setAllowedTypes(new HashSet<>(plan.allowedTypes()));
        }
        Map<String, Category> categoryByKey = new HashMap<>();
        categoryRepository.findAll().forEach(category ->
                categoryByKey.putIfAbsent(key(category.getName()), category));
        for (String categoryName : plan.categoryNames()) {
            Category category = categoryByKey.get(key(categoryName));
            if (category != null) {
                profile.getCategories().add(category);
            }
        }
        profileRepository.save(profile);
        if (plan.replacePositions() && plan.positions() != null) {
            Long profileId = profile.getId();
            placementPositionRepository.deleteByIdProfileId(profileId);
            placementPositionRepository.flush();
            List<ProfilePlacementPosition> positions = new ArrayList<>();
            for (int index = 0; index < plan.positions().size(); index++) {
                PositionPlan position = plan.positions().get(index);
                positions.add(new ProfilePlacementPosition(
                        new ProfilePlacementPositionId(profileId, index + 1),
                        position.difficulty(),
                        position.challengeType(),
                        String.join(CATEGORY_SEPARATOR, position.categories())));
            }
            placementPositionRepository.saveAll(positions);
        }
    }

    private boolean fieldsDiffer(
            Profile profile,
            String name,
            String description,
            Integer displayOrder,
            Boolean announced,
            String guidelines,
            Set<ChallengeType> allowedTypes) {
        if (!name.equals(profile.getName())) {
            return true;
        }
        if (!sameValue(normalizeDescription(description), profile.getDescription())) {
            return true;
        }
        if (displayOrder != null && displayOrder != profile.getDisplayOrder()) {
            return true;
        }
        if (announced != null && announced != profile.isAnnounced()) {
            return true;
        }
        if (!sameValue(guidelines, profile.getGenerationGuidelines())) {
            return true;
        }
        return !new HashSet<>(allowedTypes).equals(new HashSet<>(profile.getAllowedTypes()));
    }

    private ImportPlan emptyPlan(
            List<Item> toCreate,
            List<Item> existing,
            List<Item> ignored,
            List<String> warnings,
            List<Issue> errors) {
        return new ImportPlan(List.of(), List.of(), List.of(), List.of(), List.of(),
                toCreate, existing, ignored, warnings, errors);
    }

    private String categoryNameError(String name) {
        if (name.isEmpty()) {
            return "Le nom de la catégorie est obligatoire.";
        }
        if (name.contains(CATEGORY_SEPARATOR)) {
            return "Le nom de la catégorie ne peut pas contenir de virgule.";
        }
        if (name.length() > MAX_CATEGORY_NAME) {
            return "Le nom de la catégorie ne peut pas dépasser " + MAX_CATEGORY_NAME + " caractères.";
        }
        return null;
    }

    private String skillNameError(String name) {
        if (name.isEmpty()) {
            return "Le nom de la compétence est obligatoire.";
        }
        if (name.length() > MAX_SKILL_NAME) {
            return "Le nom de la compétence ne peut pas dépasser " + MAX_SKILL_NAME + " caractères.";
        }
        return null;
    }

    private boolean sameValue(String left, String right) {
        String normalizedLeft = left == null ? null : left.trim();
        String normalizedRight = right == null ? null : right.trim();
        return java.util.Objects.equals(normalizedLeft, normalizedRight);
    }

    private String normalizeText(String value) {
        return value == null ? "" : value.trim().replaceAll(WHITESPACE_PATTERN, SINGLE_SPACE);
    }

    private String normalizeDescription(String description) {
        if (description == null) {
            return null;
        }
        String trimmed = description.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private String normalizeGuidelines(String guidelines) {
        if (guidelines == null) {
            return null;
        }
        String trimmed = guidelines.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private String key(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }

    private List<String> splitCategories(String categories) {
        if (categories == null) {
            return List.of();
        }
        return Arrays.stream(categories.split(CATEGORY_SEPARATOR, -1))
                .map(String::trim)
                .filter(name -> !name.isEmpty())
                .toList();
    }

    private List<String> parseCodes(String profileCodes) {
        if (profileCodes == null) {
            return List.of();
        }
        return Arrays.stream(profileCodes.split(CATEGORY_SEPARATOR, -1))
                .map(String::trim)
                .filter(code -> !code.isEmpty())
                .distinct()
                .toList();
    }

    private record PositionPlan(
            DifficultyLevel difficulty,
            ChallengeType challengeType,
            List<String> categories) {
    }

    private record ProfilePlan(
            String code,
            String name,
            String description,
            int displayOrder,
            boolean announced,
            String guidelines,
            Set<ChallengeType> allowedTypes,
            List<String> categoryNames,
            List<PositionPlan> positions,
            boolean create,
            boolean replacePositions) {
    }

    private record DescriptionUpdate(Long id, String description) {
    }

    private record ImportPlan(
            List<Category> categoriesToCreate,
            List<Skill> skillsToCreate,
            List<DescriptionUpdate> categoryUpdates,
            List<DescriptionUpdate> skillUpdates,
            List<ProfilePlan> profiles,
            List<Item> toCreate,
            List<Item> existing,
            List<Item> ignored,
            List<String> warnings,
            List<Issue> errors) {
    }
}
