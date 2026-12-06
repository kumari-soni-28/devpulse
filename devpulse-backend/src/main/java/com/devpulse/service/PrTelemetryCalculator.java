package com.devpulse.service;

import com.devpulse.dto.response.DeveloperAnalyticsResponse;
import com.devpulse.entity.enums.PullRequestState;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * Shared Pull Request cycle-time and review telemetry calculator used by
 * {@link DashboardService} and {@link AnalyticsService}.
 */
public final class PrTelemetryCalculator {

    private PrTelemetryCalculator() {
    }

    public static DeveloperAnalyticsResponse.PrCycleTimeAnalytics computeCycleTimeAnalytics(
            List<Object[]> prProjections,
            LocalDate today,
            Instant now
    ) {
        List<Double> mergedCycleHours = new ArrayList<>();
        List<Double> openAgeHours = new ArrayList<>();

        for (Object[] row : prProjections) {
            Instant created = (Instant) row[0];
            Instant merged = (Instant) row[1];
            PullRequestState state = (PullRequestState) row[3];
            if (created == null) {
                continue;
            }
            if (state == PullRequestState.MERGED && merged != null && !merged.isBefore(created)) {
                double hrs = Math.max(0.1, Duration.between(created, merged).toMinutes() / 60.0);
                mergedCycleHours.add(hrs);
            } else if (state == PullRequestState.OPEN || state == PullRequestState.DRAFT) {
                if (!now.isBefore(created)) {
                    openAgeHours.add(Math.max(0.1, Duration.between(created, now).toMinutes() / 60.0));
                }
            }
        }

        Collections.sort(mergedCycleHours);
        double avgCycle = average(mergedCycleHours);
        double medianCycle = median(mergedCycleHours);
        double minCycle = mergedCycleHours.isEmpty() ? 0.0 : roundTwoDecimals(mergedCycleHours.get(0));
        double maxCycle = mergedCycleHours.isEmpty() ? 0.0 : roundTwoDecimals(mergedCycleHours.get(mergedCycleHours.size() - 1));
        double openAvgAge = average(openAgeHours);

        List<DeveloperAnalyticsResponse.WeeklyCycleTimePoint> weeklyTrend = buildWeeklyCycleTrend(prProjections, today);
        return new DeveloperAnalyticsResponse.PrCycleTimeAnalytics(
            mergedCycleHours.size(),
            avgCycle,
            medianCycle,
            minCycle,
            maxCycle,
            openAvgAge,
            weeklyTrend
        );
    }

    public static DeveloperAnalyticsResponse.PrReviewStatistics computeReviewStatistics(List<Object[]> prProjections) {
        long totalPrs = prProjections.size();
        long mergedPrs = 0;
        long openPrs = 0;
        long closedUnmergedPrs = 0;
        long reviewedPrsCount = 0;
        long totalReviewComments = 0;
        long totalAdditions = 0;
        long totalDeletions = 0;

        for (Object[] row : prProjections) {
            PullRequestState state = (PullRequestState) row[3];
            long additions = row[4] != null ? ((Number) row[4]).longValue() : 0L;
            long deletions = row[5] != null ? ((Number) row[5]).longValue() : 0L;
            long reviewComments = row[6] != null ? ((Number) row[6]).longValue() : 0L;

            if (state == PullRequestState.MERGED) {
                mergedPrs++;
            } else if (state == PullRequestState.CLOSED) {
                closedUnmergedPrs++;
            } else {
                openPrs++;
            }

            if (reviewComments > 0) {
                reviewedPrsCount++;
            }
            totalReviewComments += reviewComments;
            totalAdditions += additions;
            totalDeletions += deletions;
        }

        double reviewedRate = totalPrs == 0 ? 0.0 : roundTwoDecimals((double) reviewedPrsCount * 100.0 / totalPrs);
        double avgComments = totalPrs == 0 ? 0.0 : roundTwoDecimals((double) totalReviewComments / totalPrs);
        double avgDiffLines = totalPrs == 0 ? 0.0 : roundTwoDecimals((double) (totalAdditions + totalDeletions) / totalPrs);

        return new DeveloperAnalyticsResponse.PrReviewStatistics(
            totalPrs,
            mergedPrs,
            openPrs,
            closedUnmergedPrs,
            reviewedPrsCount,
            reviewedRate,
            totalReviewComments,
            avgComments,
            totalAdditions,
            totalDeletions,
            avgDiffLines
        );
    }

    public static Map<Long, Long> aggregateReviewCommentsByAuthor(List<Object[]> prProjections, Instant cutoff) {
        Map<Long, Long> byAuthor = new HashMap<>();
        for (Object[] row : prProjections) {
            Instant created = (Instant) row[0];
            Long authorId = row[7] != null ? ((Number) row[7]).longValue() : null;
            long reviewComments = row[6] != null ? ((Number) row[6]).longValue() : 0L;
            if (authorId == null || (created != null && created.isBefore(cutoff))) {
                continue;
            }
            byAuthor.merge(authorId, reviewComments, Long::sum);
        }
        return byAuthor;
    }

    public static Map<Long, Double> aggregateAvgCycleHoursByAuthor(List<Object[]> prProjections, Instant cutoff) {
        Map<Long, List<Double>> hoursByAuthor = new HashMap<>();
        for (Object[] row : prProjections) {
            Instant created = (Instant) row[0];
            Instant merged = (Instant) row[1];
            PullRequestState state = (PullRequestState) row[3];
            Long authorId = row[7] != null ? ((Number) row[7]).longValue() : null;
            if (authorId == null || state != PullRequestState.MERGED || created == null || merged == null || merged.isBefore(created)) {
                continue;
            }
            if (merged.isBefore(cutoff)) {
                continue;
            }
            double hrs = Math.max(0.1, Duration.between(created, merged).toMinutes() / 60.0);
            hoursByAuthor.computeIfAbsent(authorId, k -> new ArrayList<>()).add(hrs);
        }

        Map<Long, Double> avgByAuthor = new HashMap<>();
        hoursByAuthor.forEach((uid, list) -> avgByAuthor.put(uid, average(list)));
        return avgByAuthor;
    }

    private static List<DeveloperAnalyticsResponse.WeeklyCycleTimePoint> buildWeeklyCycleTrend(
            List<Object[]> prProjections,
            LocalDate today
    ) {
        List<DeveloperAnalyticsResponse.WeeklyCycleTimePoint> trend = new ArrayList<>();
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("MMM d");

        for (int i = 7; i >= 0; i--) {
            LocalDate startDay = today.minusWeeks(i).minusDays(6);
            LocalDate endDay = startDay.plusDays(7);
            Instant start = startDay.atStartOfDay(ZoneOffset.UTC).toInstant();
            Instant end = endDay.atStartOfDay(ZoneOffset.UTC).toInstant();

            List<Double> bucketHours = new ArrayList<>();
            for (Object[] row : prProjections) {
                Instant created = (Instant) row[0];
                Instant merged = (Instant) row[1];
                PullRequestState state = (PullRequestState) row[3];
                if (state == PullRequestState.MERGED
                        && created != null
                        && merged != null
                        && !merged.isBefore(created)
                        && !merged.isBefore(start)
                        && merged.isBefore(end)) {
                    bucketHours.add(Math.max(0.1, Duration.between(created, merged).toMinutes() / 60.0));
                }
            }
            trend.add(new DeveloperAnalyticsResponse.WeeklyCycleTimePoint(
                endDay.minusDays(1).format(fmt),
                bucketHours.size(),
                average(bucketHours)
            ));
        }
        return trend;
    }

    private static double average(List<Double> values) {
        if (values == null || values.isEmpty()) {
            return 0.0;
        }
        return roundTwoDecimals(values.stream().mapToDouble(Double::doubleValue).average().orElse(0.0));
    }

    private static double median(List<Double> sortedValues) {
        if (sortedValues == null || sortedValues.isEmpty()) {
            return 0.0;
        }
        int n = sortedValues.size();
        if (n % 2 == 1) {
            return roundTwoDecimals(sortedValues.get(n / 2));
        }
        return roundTwoDecimals((sortedValues.get(n / 2 - 1) + sortedValues.get(n / 2)) / 2.0);
    }

    public static double roundTwoDecimals(double value) {
        return Math.round(value * 100.0) / 100.0;
    }
}
