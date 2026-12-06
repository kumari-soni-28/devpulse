package com.devpulse.service;

import org.springframework.stereotype.Component;

/**
 * Computes a transparent 0-100 Code Quality Score strictly from observed analysis metrics.
 * Returns null when no real analysis metrics are available so missing data is never masked as 0 or 100.
 */
@Component
public class CodeQualityScoreCalculator {

    public Double computeQualityScore(
            Integer criticalCount,
            Integer highCount,
            Integer mediumCount,
            Integer lowCount,
            Integer bugsCount,
            Integer vulnerabilitiesCount,
            Integer codeSmellsCount,
            Double duplicationPercentage,
            Double testCoveragePercentage
    ) {
        boolean hasAnyMetric = criticalCount != null
            || highCount != null
            || bugsCount != null
            || vulnerabilitiesCount != null
            || codeSmellsCount != null
            || duplicationPercentage != null
            || testCoveragePercentage != null;

        if (!hasAnyMetric) {
            return null;
        }

        double penalty = 0.0;
        if (criticalCount != null || highCount != null || mediumCount != null || lowCount != null) {
            int crit = criticalCount != null ? criticalCount : 0;
            int high = highCount != null ? highCount : 0;
            int med = mediumCount != null ? mediumCount : 0;
            int low = lowCount != null ? lowCount : 0;
            penalty += Math.min(45.0, crit * 12.0 + high * 5.0 + med * 1.5 + low * 0.4);
        } else {
            int bugs = bugsCount != null ? bugsCount : 0;
            int vulns = vulnerabilitiesCount != null ? vulnerabilitiesCount : 0;
            int smells = codeSmellsCount != null ? codeSmellsCount : 0;
            penalty += Math.min(45.0, vulns * 10.0 + bugs * 6.0 + smells * 1.0);
        }

        if (duplicationPercentage != null) {
            // 0% -> 0 penalty; >= 25% duplication -> up to 25 points penalty
            penalty += Math.min(25.0, Math.max(0.0, duplicationPercentage));
        }

        if (testCoveragePercentage != null) {
            // Only apply coverage bonus/penalty when coverage data is actually available
            double coverageGap = Math.max(0.0, 80.0 - Math.max(0.0, Math.min(100.0, testCoveragePercentage)));
            penalty += Math.min(25.0, coverageGap * 0.3125);
        }

        double raw = Math.max(0.0, Math.min(100.0, 100.0 - penalty));
        return Math.round(raw * 10.0) / 10.0;
    }

    public String deriveMaintainabilityRating(Integer codeSmellsCount, Integer technicalDebtMinutes, Integer linesOfCode) {
        if (technicalDebtMinutes == null && codeSmellsCount == null) {
            return null;
        }
        if (technicalDebtMinutes != null && linesOfCode != null && linesOfCode > 0) {
            double devCostMinutes = linesOfCode * 30.0;
            double ratio = (technicalDebtMinutes / devCostMinutes) * 100.0;
            if (ratio <= 5.0) return "A";
            if (ratio <= 10.0) return "B";
            if (ratio <= 20.0) return "C";
            if (ratio <= 50.0) return "D";
            return "E";
        }
        int smells = codeSmellsCount != null ? codeSmellsCount : 0;
        if (smells == 0) return "A";
        if (smells <= 5) return "B";
        if (smells <= 15) return "C";
        if (smells <= 30) return "D";
        return "E";
    }
}
