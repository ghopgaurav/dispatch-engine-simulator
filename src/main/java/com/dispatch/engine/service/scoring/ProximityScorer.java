package com.dispatch.engine.service.scoring;

import com.dispatch.engine.model.dto.NearbyDriverResult;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;

@Component
public class ProximityScorer {

    private static final double W1_PROXIMITY = 0.6;
    private static final double W2_RATING = 0.25;
    private static final double W3_PRIORITY = 0.15;

    public double calculateScore(double distanceKm, double driverRating, int orderPriority, double maxDistanceKm) {
        double proximityScore = Math.max(0, 1.0 - (distanceKm / maxDistanceKm));
        double ratingScore = driverRating / 5.0;
        double priorityBonus = orderPriority / 10.0;

        return (W1_PROXIMITY * proximityScore) + (W2_RATING * ratingScore) + (W3_PRIORITY * priorityBonus);
    }

    public List<NearbyDriverResult> rankDrivers(List<NearbyDriverResult> candidates,
                                                 int orderPriority,
                                                 double maxDistanceKm) {
        return candidates.stream()
                .map(candidate -> {
                    double score = calculateScore(
                            candidate.distanceKm(),
                            candidate.rating(),
                            orderPriority,
                            maxDistanceKm
                    );
                    return new NearbyDriverResult(
                            candidate.driverId(),
                            candidate.distanceKm(),
                            candidate.rating(),
                            candidate.vehicleType(),
                            score
                    );
                })
                .sorted(Comparator.comparingDouble(NearbyDriverResult::score).reversed())
                .toList();
    }
}
