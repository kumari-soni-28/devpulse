package com.devpulse.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ProductivityScoreCalculatorTest {

    @Test
    void compute_ShouldReturnZeroForZeroActivity() {
        assertEquals(0, ProductivityScoreCalculator.compute(0, 0, 0, 0, 0, 0, 0.0, 0));
    }

    @Test
    void compute_ShouldNormalize120RawScaleTo0To100WithoutEarlySaturation() {
        int balanced = ProductivityScoreCalculator.compute(4, 250, 50, 2, 1, 1, 100.0, 3);
        int highDeliveryWithoutDiffOrReviews = ProductivityScoreCalculator.compute(0, 0, 0, 2, 2, 2, 100.0, 0);
        int cappedMax = ProductivityScoreCalculator.compute(100, 10000, 5000, 10, 10, 10, 100.0, 25);

        assertEquals(70, balanced);
        assertEquals(83, highDeliveryWithoutDiffOrReviews);
        assertEquals(100, cappedMax);
        assertTrue(cappedMax > highDeliveryWithoutDiffOrReviews);
    }

    @Test
    void compute_ShouldNotRewardCommitSpamOverBalancedDelivery() {
        int commitSpam = ProductivityScoreCalculator.compute(500, 0, 0, 0, 0, 0, 0.0, 0);
        int balancedContributor = ProductivityScoreCalculator.compute(5, 180, 40, 2, 1, 2, 100.0, 4);

        assertTrue(balancedContributor > commitSpam);
    }
}
