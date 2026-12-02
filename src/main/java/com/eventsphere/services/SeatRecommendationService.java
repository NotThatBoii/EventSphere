package com.eventsphere.services;

import com.eventsphere.exceptions.AppException;
import com.eventsphere.interfaces.SeatRecommendationStrategy;
import com.eventsphere.models.Seat;
import com.eventsphere.models.SeatingPosition;
import com.eventsphere.models.SeatStatus;
import com.eventsphere.models.TicketCategory;

import java.util.Comparator;
import java.util.List;

public final class SeatRecommendationService implements SeatRecommendationStrategy {
    private static final Comparator<Seat> SEAT_ORDER = Comparator.comparingInt(Seat::rowNumber)
            .thenComparingInt(Seat::seatNumber);
    private static final Comparator<Candidate> RANK = Comparator.comparingInt(Candidate::rowDistance)
            .thenComparingInt(Candidate::centerDistance)
            .thenComparingLong(Candidate::total)
            .thenComparingInt(Candidate::row)
            .thenComparingInt(Candidate::firstSeat);

    @Override
    public List<Seat> recommend(List<Seat> seats, int groupSize, TicketCategory preferredCategory,
                                long maxBudget, SeatingPosition position) {
        if (groupSize < 1 || maxBudget < 0) {
            throw new AppException("Enter a positive group size and a nonnegative budget.");
        }
        if (groupSize > seats.size()) {
            return List.of();
        }
        List<Seat> sorted = seats.stream().sorted(SEAT_ORDER).toList();
        int firstRow = sorted.getFirst().rowNumber();
        int lastRow = sorted.getLast().rowNumber();
        int targetRowTwice = switch (position == null ? SeatingPosition.ANY : position) {
            case FRONT -> 2 * firstRow;
            case CENTER -> firstRow + lastRow;
            case REAR -> 2 * lastRow;
            case ANY -> 0;
        };

        Candidate best = null;
        int rowStart = 0;
        while (rowStart < sorted.size()) {
            int rowEnd = rowStart + 1;
            int row = sorted.get(rowStart).rowNumber();
            while (rowEnd < sorted.size() && sorted.get(rowEnd).rowNumber() == row) {
                rowEnd++;
            }
            int rowCenterTwice = sorted.get(rowStart).seatNumber() + sorted.get(rowEnd - 1).seatNumber();
            for (int first = rowStart; first <= rowEnd - groupSize; first++) {
                List<Seat> group = sorted.subList(first, first + groupSize);
                long total = candidatePrice(group, preferredCategory, maxBudget);
                if (total < 0) {
                    continue;
                }
                int firstSeat = group.getFirst().seatNumber();
                int distance = Math.abs(firstSeat + group.getLast().seatNumber() - rowCenterTwice);
                int rowDistance = targetRowTwice == 0 ? 0 : Math.abs(2 * row - targetRowTwice);
                Candidate candidate = new Candidate(group, rowDistance, distance, total, row, firstSeat);
                if (best == null || RANK.compare(candidate, best) < 0) {
                    best = candidate;
                }
            }
            rowStart = rowEnd;
        }
        return best == null ? List.of() : List.copyOf(best.seats());
    }

    private static long candidatePrice(List<Seat> group, TicketCategory preferredCategory, long maxBudget) {
        Seat firstSeat = group.getFirst();
        long total = 0;
        for (int offset = 0; offset < group.size(); offset++) {
            Seat seat = group.get(offset);
            if (seat.sectionId() != firstSeat.sectionId()
                    || seat.seatNumber() != firstSeat.seatNumber() + offset
                    || seat.status() != SeatStatus.AVAILABLE
                    || (preferredCategory != null && seat.category() != preferredCategory)
                    || seat.priceCentavos() < 0
                    || seat.priceCentavos() > maxBudget - total) {
                return -1;
            }
            total += seat.priceCentavos();
        }
        return total;
    }

    private record Candidate(List<Seat> seats, int rowDistance, int centerDistance, long total, int row, int firstSeat) { }
}
