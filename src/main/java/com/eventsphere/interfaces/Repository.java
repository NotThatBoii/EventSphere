package com.eventsphere.interfaces;

import java.util.List;
import java.util.Optional;

public interface Repository<T> {
    List<T> list();
    Optional<T> find(long id);
}
