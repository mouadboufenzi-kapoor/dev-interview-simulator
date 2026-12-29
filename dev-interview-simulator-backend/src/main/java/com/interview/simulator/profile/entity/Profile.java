package com.interview.simulator.profile.entity;

import com.interview.simulator.category.entity.Category;
import com.interview.simulator.challenge.entity.ChallengeType;
import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;

@Entity
@Table(name = "profiles")
public class Profile {

    public static final Set<String> FROZEN_CODES = Set.of("DEVELOPER", "DEVOPS_CLOUD");

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @NotBlank
    @Column(nullable = false, unique = true, length = 50)
    private String code;

    @NotBlank
    @Column(nullable = false, unique = true)
    private String name;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "display_order", nullable = false)
    private int displayOrder;

    @Column(nullable = false)
    private boolean announced;

    @Column(name = "generation_guidelines", columnDefinition = "TEXT")
    private String generationGuidelines;

    @Column(name = "parent_profile_id")
    private Long parentProfileId;

    @Column(name = "stack_name", length = 40)
    private String stackName;

    @Column(name = "stack_framework", length = 60)
    private String stackFramework;

    /**
     * Types de challenges autorisés pour ce profil.
     * Vide = aucun type restreint (tous les types sont autorisés, comportement historique).
     */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "profile_challenge_types", joinColumns = @JoinColumn(name = "profile_id"))
    @Enumerated(EnumType.STRING)
    @Column(name = "challenge_type", nullable = false, length = 30)
    private Set<ChallengeType> allowedTypes = new HashSet<>();

    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(
            name = "profile_categories",
            joinColumns = @JoinColumn(name = "profile_id"),
            inverseJoinColumns = @JoinColumn(name = "category_id"))
    private Set<Category> categories = new LinkedHashSet<>();

    public Profile() {
    }

    public Profile(String code, String name, String description) {
        this.code = code;
        this.name = name;
        this.description = description;
    }

    public Long getId() { return id; }
    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public int getDisplayOrder() { return displayOrder; }
    public void setDisplayOrder(int displayOrder) { this.displayOrder = displayOrder; }
    public boolean isAnnounced() { return announced; }
    public void setAnnounced(boolean announced) { this.announced = announced; }
    public String getGenerationGuidelines() { return generationGuidelines; }
    public void setGenerationGuidelines(String generationGuidelines) { this.generationGuidelines = generationGuidelines; }
    public Set<ChallengeType> getAllowedTypes() { return allowedTypes; }
    public static boolean allowsType(Profile profile, ChallengeType type) {
        Set<ChallengeType> allowed = profile.getAllowedTypes();
        return allowed == null || allowed.isEmpty() || allowed.contains(type);
    }
    public void setAllowedTypes(Set<ChallengeType> allowedTypes) { this.allowedTypes = allowedTypes; }
    public Long getParentProfileId() { return parentProfileId; }
    public void setParentProfileId(Long parentProfileId) { this.parentProfileId = parentProfileId; }
    public boolean isStack() { return parentProfileId != null; }
    public String getStackName() { return stackName; }
    public void setStackName(String stackName) { this.stackName = stackName; }
    public String getStackFramework() { return stackFramework; }
    public void setStackFramework(String stackFramework) { this.stackFramework = stackFramework; }
    public Set<Category> getCategories() { return categories; }
    public void setCategories(Set<Category> categories) { this.categories = categories; }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        Profile profile = (Profile) o;
        return Objects.equals(id, profile.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }
}
