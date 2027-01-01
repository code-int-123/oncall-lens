package io.oncalllens.connector.api.spi;

import io.oncalllens.connector.api.Queries;
import io.oncalllens.connector.api.model.Ticket;

import java.util.List;

public interface TicketSource {
    default List<Ticket> searchTickets(Queries.TicketQuery query) {
        return List.of();
    }
}
