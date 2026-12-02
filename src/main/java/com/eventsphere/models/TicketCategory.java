package com.eventsphere.models;

import com.eventsphere.exceptions.AppException;
import com.eventsphere.interfaces.PricingStrategy;

import java.util.Map;

public enum TicketCategory implements PricingStrategy {
    VIP("VIP"),
    PREMIUM("Premium"),
    GENERAL_ADMISSION("General Admission");

    private final String label;

    TicketCategory(String label) {
        this.label = label;
    }

    @Override
    public long price(Map<TicketCategory, Long> eventPrices) {
        Long rate = eventPrices.get(this);
        if (rate == null || rate < 0) {
            throw new AppException("Enter a nonnegative ticket price for " + label + ".");
        }
        return rate;
    }

    @Override
    public String toString() {
        return label;
    }
}
