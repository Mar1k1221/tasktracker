package com.example.tasktracker.export;

import com.example.tasktracker.model.AppUser;
import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(name = "exports")
public class Export {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "owner_id", nullable = false)
    private AppUser owner;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ExportStatus status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "csv_content", columnDefinition = "TEXT")
    private String csvContent;

    protected Export() {
    }

    public Export(AppUser owner, Instant createdAt) {
        this.owner = owner;
        this.createdAt = createdAt;
        this.status = ExportStatus.PENDING;
    }

    public Long getId() {
        return id;
    }

    public AppUser getOwner() {
        return owner;
    }

    public ExportStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getCompletedAt() {
        return completedAt;
    }

    public String getCsvContent() {
        return csvContent;
    }

    public void setStatus(ExportStatus status) {
        this.status = status;
    }

    public void setCompletedAt(Instant completedAt) {
        this.completedAt = completedAt;
    }

    public void setCsvContent(String csvContent) {
        this.csvContent = csvContent;
    }
}