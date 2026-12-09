package com.devpulse.entity;

import com.devpulse.entity.enums.AiFindingCategory;
import com.devpulse.entity.enums.AiFindingStatus;
import com.devpulse.entity.enums.CodeIssueSeverity;
import jakarta.persistence.*;

import java.time.Instant;

@Entity
@Table(
    name = "ai_review_findings",
    indexes = {
        @Index(name = "idx_ai_findings_review_sev", columnList = "review_id, severity, status")
    }
)
public class AiReviewFinding extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "review_id", nullable = false, foreignKey = @ForeignKey(name = "fk_ai_findings_review"))
    private AiCodeReview review;

    @Enumerated(EnumType.STRING)
    @Column(name = "severity", nullable = false, length = 20)
    private CodeIssueSeverity severity;

    @Enumerated(EnumType.STRING)
    @Column(name = "category", nullable = false, length = 40)
    private AiFindingCategory category;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private AiFindingStatus status = AiFindingStatus.OPEN;

    @Column(name = "title", nullable = false, length = 250)
    private String title;

    @Column(name = "description", nullable = false, length = 2000)
    private String description;

    @Column(name = "file_path", length = 500)
    private String filePath;

    @Column(name = "line_reference", length = 60)
    private String lineReference;

    @Column(name = "suggestion", nullable = false, length = 2000)
    private String suggestion;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reviewed_by_id", foreignKey = @ForeignKey(name = "fk_ai_findings_reviewer"))
    private User reviewedBy;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public AiCodeReview getReview() { return review; }
    public void setReview(AiCodeReview review) { this.review = review; }
    public CodeIssueSeverity getSeverity() { return severity; }
    public void setSeverity(CodeIssueSeverity severity) { this.severity = severity; }
    public AiFindingCategory getCategory() { return category; }
    public void setCategory(AiFindingCategory category) { this.category = category; }
    public AiFindingStatus getStatus() { return status; }
    public void setStatus(AiFindingStatus status) { this.status = status; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public String getFilePath() { return filePath; }
    public void setFilePath(String filePath) { this.filePath = filePath; }
    public String getLineReference() { return lineReference; }
    public void setLineReference(String lineReference) { this.lineReference = lineReference; }
    public String getSuggestion() { return suggestion; }
    public void setSuggestion(String suggestion) { this.suggestion = suggestion; }
    public User getReviewedBy() { return reviewedBy; }
    public void setReviewedBy(User reviewedBy) { this.reviewedBy = reviewedBy; }
    public Instant getReviewedAt() { return reviewedAt; }
    public void setReviewedAt(Instant reviewedAt) { this.reviewedAt = reviewedAt; }
}
