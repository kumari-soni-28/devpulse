package com.devpulse.service;

/**
 * Single authoritative multi-factor productivity score calculator shared by
 * {@link DashboardService} and {@link AnalyticsService}.
 * Avoids commit-count-only bias by weighting PR delivery (max 36), issue resolution (max 28),
 * task completion (max 24), on-time execution (max 12), commit cadence (max 10),
 * code diff volume (max 5), and PR review collaboration (max 5), then normalizing
 * the 0–120 raw score onto a 0–100 index.
 */
public final class ProductivityScoreCalculator {

    private static final double MAX_RAW_SCORE = 120.0;

    private ProductivityScoreCalculator() {
    }

    public static int compute(
            long commitsCount,
            long linesAdded,
            long linesDeleted,
            long mergedPrs,
            long resolvedIssues,
            long completedTasks,
            double onTimeTaskRatePercent,
            long reviewCommentsCount
    ) {
        long safeCommits = Math.max(0L, commitsCount);
        long safeLines = Math.max(0L, linesAdded) + Math.max(0L, linesDeleted);
        long safeMergedPrs = Math.max(0L, mergedPrs);
        long safeResolvedIssues = Math.max(0L, resolvedIssues);
        long safeCompletedTasks = Math.max(0L, completedTasks);
        long safeReviewComments = Math.max(0L, reviewCommentsCount);
        double clampedOnTimeRate = Math.min(100.0, Math.max(0.0, onTimeTaskRatePercent));

        if (safeCommits == 0
                && safeLines == 0
                && safeMergedPrs == 0
                && safeResolvedIssues == 0
                && safeCompletedTasks == 0
                && safeReviewComments == 0) {
            return 0;
        }

        long prScore = Math.min(36L, safeMergedPrs * 18L);
        long issueScore = Math.min(28L, safeResolvedIssues * 14L);
        long taskScore = Math.min(24L, safeCompletedTasks * 12L);
        long onTimeBonus = safeCompletedTasks > 0 ? Math.round(clampedOnTimeRate * 0.12) : 0L;
        long commitFrequencyScore = Math.min(10L, safeCommits);
        long diffDepthBonus = safeLines > 0 ? Math.min(5L, Math.max(1L, safeLines / 100L)) : 0L;
        long reviewCollaborationBonus = Math.min(5L, safeReviewComments);

        long raw = prScore
            + issueScore
            + taskScore
            + onTimeBonus
            + commitFrequencyScore
            + diffDepthBonus
            + reviewCollaborationBonus;
        int normalized = (int) Math.round((raw * 100.0) / MAX_RAW_SCORE);
        return Math.min(100, Math.max(0, normalized));
    }
}
