package com.pocketiq.entity;

import com.pocketiq.enums.Province;
import com.pocketiq.enums.ReviewFrequency;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "student_profiles")
public class StudentProfile extends AuditedEntity {

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, unique = true, updatable = false)
    private User user;

    @Column(nullable = false, length = 150)
    private String institutionName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private Province province;

    @Column(nullable = false, length = 150)
    private String programName;

    private LocalDate programStartDate;

    private LocalDate expectedGraduationDate;

    /** Null until the student answers the question. */
    private Boolean internationalStudent;

    @Column(length = 255)
    private String primaryFinancialGoal;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private ReviewFrequency reviewFrequency;

    @Column(nullable = false)
    private boolean onboardingCompleted = false;

    private LocalDateTime onboardingCompletedAt;

    protected StudentProfile() {
    }

    public StudentProfile(User user) {
        this.user = user;
    }

    public User getUser() { return user; }

    public String getInstitutionName() { return institutionName; }
    public void setInstitutionName(String institutionName) { this.institutionName = institutionName; }

    public Province getProvince() { return province; }
    public void setProvince(Province province) { this.province = province; }

    public String getProgramName() { return programName; }
    public void setProgramName(String programName) { this.programName = programName; }

    public LocalDate getProgramStartDate() { return programStartDate; }
    public void setProgramStartDate(LocalDate programStartDate) { this.programStartDate = programStartDate; }

    public LocalDate getExpectedGraduationDate() { return expectedGraduationDate; }
    public void setExpectedGraduationDate(LocalDate expectedGraduationDate) { this.expectedGraduationDate = expectedGraduationDate; }

    public Boolean getInternationalStudent() { return internationalStudent; }
    public void setInternationalStudent(Boolean internationalStudent) { this.internationalStudent = internationalStudent; }

    public String getPrimaryFinancialGoal() { return primaryFinancialGoal; }
    public void setPrimaryFinancialGoal(String primaryFinancialGoal) { this.primaryFinancialGoal = primaryFinancialGoal; }

    public ReviewFrequency getReviewFrequency() { return reviewFrequency; }
    public void setReviewFrequency(ReviewFrequency reviewFrequency) { this.reviewFrequency = reviewFrequency; }

    public boolean isOnboardingCompleted() { return onboardingCompleted; }
    public LocalDateTime getOnboardingCompletedAt() { return onboardingCompletedAt; }

    public void markOnboardingCompleted() {
        this.onboardingCompleted = true;
        this.onboardingCompletedAt = LocalDateTime.now();
    }
}
