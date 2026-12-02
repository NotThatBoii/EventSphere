package com.eventsphere.interfaces;

import com.eventsphere.models.TicketCategory;
import java.util.Map;

@FunctionalInterface
public interface PricingStrategy {
    long price(Map<TicketCategory, Long> eventPrices);
}
