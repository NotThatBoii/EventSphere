package com.eventsphere.models;

import java.time.LocalDateTime;

public record Booking(long id, String reference, long eventId, String eventName, String customerName, String email,
                      String phone, LocalDateTime bookedAt, BookingStatus status, PaymentStatus paymentStatus,
                      long totalCentavos, int seatCount) { }
