package org.application.entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "organizations")
public class Organization {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false, unique = true)
    private String slug;

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "overview_title", nullable = false, length = 100)
    private String overviewTitle = "Good morning, team";

    @Column(name = "overview_message", nullable = false, length = 400)
    private String overviewMessage = "Here is what is happening across your inventory today.";

    @Column(name = "overview_warning", nullable = false)
    private boolean overviewWarning;

    @Column(name = "created_at", insertable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", insertable = false, updatable = false)
    private LocalDateTime updatedAt;

    protected Organization() {
    }

    public Organization(String name, String slug) {
        this.name = name;
        this.slug = slug;
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getSlug() {
        return slug;
    }

    public void setSlug(String slug) {
        this.slug = slug;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public String getOverviewTitle() {
        return overviewTitle;
    }

    public String getOverviewMessage() {
        return overviewMessage;
    }

    public boolean isOverviewWarning() {
        return overviewWarning;
    }

    public void setOverviewHeader(String title, String message, boolean warning) {
        overviewTitle = title;
        overviewMessage = message;
        overviewWarning = warning;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }
}
