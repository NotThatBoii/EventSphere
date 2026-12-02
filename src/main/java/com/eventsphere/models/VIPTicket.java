package com.eventsphere.models;

public final class VIPTicket extends Ticket {
    public VIPTicket(Details details) {
        super(details);
    }

    @Override
    public TicketCategory category() {
        return TicketCategory.VIP;
    }
}
