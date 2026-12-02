package com.eventsphere.models;

import java.util.List;

public record Venue(long id, String name, String location, int rows, int seatsPerRow, List<SeatingSection> sections) {
    public Venue {
        sections = List.copyOf(sections);
    }

    public int capacity() {
        return rows * seatsPerRow;
    }
}
