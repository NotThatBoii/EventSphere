package com.eventsphere.models;

public record Seat(long id, int rowNumber, int seatNumber, String label, long sectionId, String sectionName,
                   TicketCategory category, long priceCentavos, SeatStatus status) { }
