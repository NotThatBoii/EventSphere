package com.eventsphere.models;

public final class PremiumTicket extends Ticket {
    public PremiumTicket(Details details) {
        super(details);
    }

    @Override
    public TicketCategory category() {
        return TicketCategory.PREMIUM;
    }
}
