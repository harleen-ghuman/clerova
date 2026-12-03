package com.clerova.signup;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** A new account, recorded before workspace setup so the source is never lost. */
@Entity
@Table(name = "signups")
public class Signup {

    @Id
    private UUID userId;

    private String email;

    private String fullName;

    private String source;

    private String industry;

    private String country;

    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    private Instant workspaceCreatedAt;

    public UUID getUserId() {
        return userId;
    }

    public void setUserId(UUID userId) {
        this.userId = userId;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getFullName() {
        return fullName;
    }

    public void setFullName(String fullName) {
        this.fullName = fullName;
    }

    public String getSource() {
        return source;
    }

    public void setSource(String source) {
        this.source = source;
    }

    public String getIndustry() {
        return industry;
    }

    public void setIndustry(String industry) {
        this.industry = industry;
    }

    public String getCountry() {
        return country;
    }

    public void setCountry(String country) {
        this.country = country;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getWorkspaceCreatedAt() {
        return workspaceCreatedAt;
    }

    public void setWorkspaceCreatedAt(Instant workspaceCreatedAt) {
        this.workspaceCreatedAt = workspaceCreatedAt;
    }
}
