package com.interview.simulator.user.entity;

import com.interview.simulator.challenge.entity.DifficultyLevel;
import com.interview.simulator.profile.entity.Profile;
import jakarta.persistence.*;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

@Entity
@Table(name = "users")
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @NotBlank
    @Column(nullable = false, unique = true)
    private String username;

    @NotBlank
    @Email
    @Column(nullable = false, unique = true)
    private String email;

    @Column(name = "password_hash")
    private String passwordHash;

    /**
     * Identifiant stable du compte Google (claim "sub"), nullable.
     * - null   : compte classique (email/mot de passe) ou invité.
     * - renseigné : compte lié à Google (linking) — peut coexister avec
     *   password_hash (les deux méthodes de connexion restent ouvertes).
     * UNIQUE en base : un compte Google ne correspond qu'à un seul User.
     */
    @Column(name = "google_sub", unique = true)
    private String googleSub;

    /** URL de l'avatar Google (optionnel, nullable). */
    @Column(name = "picture_url")
    private String pictureUrl;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private UserRole role = UserRole.USER;

    @Column(nullable = false)
    private boolean enabled = true;

    @Column(name = "profile_intro_seen", nullable = false)
    private boolean profileIntroSeen = true;

    /**
     * Niveau atteint, nullable : null vaut JUNIOR.
     * Calculé par UserLevelService, il ne peut que monter.
     */
    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private DifficultyLevel level;

    /**
     * Profils rattachés à l'utilisateur — squelette multiprofil (V10).
     * Aujourd'hui : un seul profil (DEVELOPER). Plus tard : plusieurs profils
     * métier avec un profil actif. Lazy : aucun impact sur les usages actuels.
     */
    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(
            name = "user_profiles",
            joinColumns = @JoinColumn(name = "user_id"),
            inverseJoinColumns = @JoinColumn(name = "profile_id")
    )
    private Set<Profile> profiles = new HashSet<>();

    /** Profil actif de l'utilisateur (nullable = aucun profil actif). */
    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "active_profile_id")
    private Profile activeProfile;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at")
    private LocalDateTime updatedAt;

    public User() {
    }

    public User(String username, String email) {
        this.username = username;
        this.email = email;
    }

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
        this.updatedAt = LocalDateTime.now();
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }
    public String getGoogleSub() { return googleSub; }
    public void setGoogleSub(String googleSub) { this.googleSub = googleSub; }
    public String getPictureUrl() { return pictureUrl; }
    public void setPictureUrl(String pictureUrl) { this.pictureUrl = pictureUrl; }
    public UserRole getRole() { return role; }
    public void setRole(UserRole role) { this.role = role; }
    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public boolean isProfileIntroSeen() { return profileIntroSeen; }
    public void setProfileIntroSeen(boolean profileIntroSeen) { this.profileIntroSeen = profileIntroSeen; }
    public DifficultyLevel getLevel() { return level; }
    public void setLevel(DifficultyLevel level) { this.level = level; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public Set<Profile> getProfiles() { return profiles; }
    public void setProfiles(Set<Profile> profiles) { this.profiles = profiles; }
    public Profile getActiveProfile() { return activeProfile; }
    public void setActiveProfile(Profile activeProfile) { this.activeProfile = activeProfile; }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        User user = (User) o;
        return Objects.equals(id, user.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }
}