package com.eventsphere;

import com.eventsphere.exceptions.AppException;
import com.eventsphere.interfaces.SeatRecommendationStrategy;
import com.eventsphere.models.Seat;
import com.eventsphere.models.SeatingPosition;
import com.eventsphere.models.SeatStatus;
import com.eventsphere.models.TicketCategory;
import com.eventsphere.services.SeatRecommendationService;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SeatRecommendationServiceTest {
    private final SeatRecommendationStrategy strategy = new SeatRecommendationService();

    @Test
    void findsAdjacentAvailableSeatsNearestTheCenter() {
        List<Seat> seats = List.of(seat(1, 1), seat(1, 2), seat(1, 3), seat(1, 4), seat(1, 5), seat(1, 6));

        assertEquals(List.of(3, 4), numbers(strategy.recommend(seats, 2, null, 20_000, SeatingPosition.ANY)));
    }

    @Test
    void prefersTheRequestedRowAndHonorsCategoryAndBudget() {
        List<Seat> seats = new ArrayList<>();
        for (int row = 1; row <= 4; row++) {
            for (int number = 1; number <= 4; number++) {
                boolean front = row <= 2;
                seats.add(seat(row, number, 1, front ? TicketCategory.VIP : TicketCategory.GENERAL_ADMISSION,
                        front ? 20_000 : 10_000, SeatStatus.AVAILABLE));
            }
        }

        assertEquals(4, strategy.recommend(seats, 2, null, 40_000, SeatingPosition.REAR).getFirst().rowNumber());
        assertEquals(3, strategy.recommend(seats, 2, null, 20_000, SeatingPosition.FRONT).getFirst().rowNumber());
        assertEquals(2, strategy.recommend(seats, 2, TicketCategory.VIP, 40_000, SeatingPosition.REAR)
                .getFirst().rowNumber());
        assertTrue(strategy.recommend(seats, 2, TicketCategory.VIP, 39_999, SeatingPosition.FRONT).isEmpty());
    }

    @Test
    void neverCrossesAnAisleOrSkipsUnavailableSeats() {
        List<Seat> seats = List.of(seat(1, 1), seat(1, 2),
                seat(1, 3, 2, TicketCategory.VIP, 10_000, SeatStatus.AVAILABLE),
                seat(1, 4, 2, TicketCategory.VIP, 10_000, SeatStatus.RESERVED),
                seat(1, 5, 2, TicketCategory.VIP, 10_000, SeatStatus.AVAILABLE));

        assertEquals(List.of(1, 2), numbers(strategy.recommend(seats, 2, null, 20_000, SeatingPosition.ANY)));
        assertTrue(strategy.recommend(seats, 3, null, 100_000, SeatingPosition.ANY).isEmpty());
        assertTrue(strategy.recommend(List.of(seat(2, 1), seat(2, 3)), 2, null, 100_000, SeatingPosition.ANY)
                .isEmpty());
        assertTrue(strategy.recommend(List.of(seat(1, 1), seat(2, 2)), 2, null, 100_000, SeatingPosition.ANY)
                .isEmpty());
    }

    @Test
    void usesPriceToBreakEquidistantTiesAndAvoidsOverflow() {
        List<Seat> choices = List.of(seat(1, 1), seat(1, 2),
                seat(1, 3, 2, TicketCategory.VIP, 5_000, SeatStatus.AVAILABLE),
                seat(1, 4, 2, TicketCategory.VIP, 5_000, SeatStatus.AVAILABLE));
        assertEquals(List.of(3, 4), numbers(strategy.recommend(choices, 2, null, Long.MAX_VALUE, SeatingPosition.CENTER)));

        List<Seat> tooExpensive = List.of(seat(1, 1, 1, TicketCategory.VIP, Long.MAX_VALUE, SeatStatus.AVAILABLE),
                seat(1, 2));
        assertTrue(strategy.recommend(tooExpensive, 2, null, Long.MAX_VALUE, SeatingPosition.ANY).isEmpty());
        assertThrows(AppException.class, () -> strategy.recommend(choices, 0, null, 100, SeatingPosition.ANY));
    }

    private static List<Integer> numbers(List<Seat> seats) {
        return seats.stream().map(Seat::seatNumber).toList();
    }

    private static Seat seat(int row, int number) {
        return seat(row, number, 1, TicketCategory.VIP, 10_000, SeatStatus.AVAILABLE);
    }

    private static Seat seat(int row, int number, int section, TicketCategory category, long price, SeatStatus status) {
        return new Seat(row * 100L + number, row, number, row + "-" + number, section, "Section " + section,
                category, price, status);
    }
}
