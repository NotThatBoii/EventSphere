package com.eventsphere.interfaces;

import com.eventsphere.models.Seat;
import com.eventsphere.models.SeatingPosition;
import com.eventsphere.models.TicketCategory;

import java.util.List;

@FunctionalInterface
public interface SeatRecommendationStrategy {
    List<Seat> recommend(List<Seat> seats, int groupSize, TicketCategory preferredCategory, long maxBudget,
                         SeatingPosition position);
}
