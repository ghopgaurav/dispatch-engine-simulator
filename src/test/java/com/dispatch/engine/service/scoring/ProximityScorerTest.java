package com.dispatch.engine.service.scoring;

import com.dispatch.engine.model.dto.NearbyDriverResult;
import com.dispatch.engine.model.enums.VehicleType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class ProximityScorerTest {

    private ProximityScorer scorer;

    @BeforeEach
    void setUp() {
        scorer = new ProximityScorer();
    }

    @Test
    @DisplayName("Zero distance driver gets maximum proximity score")
    void zeroDistanceMaxScore() {
        double score = scorer.calculateScore(0.0, 5.0, 0, 5.0);
        // proximityScore=1.0*0.6 + ratingScore=1.0*0.25 + priorityBonus=0.0*0.15 = 0.85
        assertThat(score).isCloseTo(0.85, within(0.001));
    }

    @Test
    @DisplayName("Driver at max distance gets zero proximity component")
    void maxDistanceZeroProximity() {
        double score = scorer.calculateScore(5.0, 5.0, 0, 5.0);
        // proximityScore=0.0*0.6 + ratingScore=1.0*0.25 + priorityBonus=0.0*0.15 = 0.25
        assertThat(score).isCloseTo(0.25, within(0.001));
    }

    @Test
    @DisplayName("Higher rated driver gets better score at same distance")
    void higherRatingBetterScore() {
        double score5Star = scorer.calculateScore(2.0, 5.0, 0, 5.0);
        double score3Star = scorer.calculateScore(2.0, 3.0, 0, 5.0);
        assertThat(score5Star).isGreaterThan(score3Star);
    }

    @Test
    @DisplayName("Closer driver gets better score at same rating")
    void closerDriverBetterScore() {
        double scoreClose = scorer.calculateScore(1.0, 4.0, 0, 5.0);
        double scoreFar = scorer.calculateScore(4.0, 4.0, 0, 5.0);
        assertThat(scoreClose).isGreaterThan(scoreFar);
    }

    @Test
    @DisplayName("Priority bonus increases score")
    void priorityBonusIncreasesScore() {
        double scoreNoPriority = scorer.calculateScore(2.0, 4.0, 0, 5.0);
        double scoreHighPriority = scorer.calculateScore(2.0, 4.0, 5, 5.0);
        assertThat(scoreHighPriority).isGreaterThan(scoreNoPriority);
    }

    @Test
    @DisplayName("rankDrivers sorts by score descending")
    void rankDriversSortsByScoreDescending() {
        List<NearbyDriverResult> candidates = List.of(
                new NearbyDriverResult(UUID.randomUUID(), 4.0, 3.0, VehicleType.SEDAN, 0),
                new NearbyDriverResult(UUID.randomUUID(), 1.0, 5.0, VehicleType.SEDAN, 0),
                new NearbyDriverResult(UUID.randomUUID(), 2.5, 4.0, VehicleType.SUV, 0)
        );

        List<NearbyDriverResult> ranked = scorer.rankDrivers(candidates, 0, 5.0);

        assertThat(ranked).hasSize(3);
        assertThat(ranked.get(0).score()).isGreaterThanOrEqualTo(ranked.get(1).score());
        assertThat(ranked.get(1).score()).isGreaterThanOrEqualTo(ranked.get(2).score());
        // Closest driver with best rating should be first
        assertThat(ranked.get(0).distanceKm()).isEqualTo(1.0);
    }

    @Test
    @DisplayName("Score components are weighted correctly")
    void weightedScoreCalculation() {
        // distance=2.5km, maxDistance=5.0 -> proximityScore=0.5
        // rating=4.0 -> ratingScore=0.8
        // priority=5 -> priorityBonus=0.5
        // expected: 0.6*0.5 + 0.25*0.8 + 0.15*0.5 = 0.3 + 0.2 + 0.075 = 0.575
        double score = scorer.calculateScore(2.5, 4.0, 5, 5.0);
        assertThat(score).isCloseTo(0.575, within(0.001));
    }
}
