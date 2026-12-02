package com.eventsphere.models;

public final class GeneralAdmissionTicket extends Ticket {
    public GeneralAdmissionTicket(Details details) {
        super(details);
    }

    @Override
    public TicketCategory category() {
        return TicketCategory.GENERAL_ADMISSION;
    }
}
