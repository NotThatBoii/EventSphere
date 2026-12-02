package com.eventsphere.services;

import com.eventsphere.exceptions.AppException;
import com.eventsphere.interfaces.PricingStrategy;
import com.eventsphere.models.TicketCategory;

import java.util.Map;

public final class PricingService {
    public long price(PricingStrategy strategy, Map<TicketCategory, Long> eventPrices) {
        return strategy.price(eventPrices);
    }

    public long add(long total, long price) {
        try {
            return Math.addExact(total, price);
        } catch (ArithmeticException e) {
            throw new AppException("The selected ticket prices exceed the supported booking total.", e);
        }
    }
}
