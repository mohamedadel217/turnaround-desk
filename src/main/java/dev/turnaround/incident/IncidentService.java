package dev.turnaround.incident;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
class IncidentService {
    private final IncidentStore store;

    IncidentService(IncidentStore store) {
        this.store = store;
    }

    Incident create(IncidentApi.Create request) {
        var now = OffsetDateTime.now(ZoneOffset.UTC);
        var incident = new Incident(UUID.randomUUID(), request.title().strip(),
                request.flight().toUpperCase(Locale.ROOT), request.airport().toUpperCase(Locale.ROOT),
                request.description().strip(), request.severity(), Incident.Status.OPEN, 0, now, now);
        store.insert(incident);
        return incident;
    }

    Incident get(UUID id) {
        return store.find(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Incident not found."));
    }

    @Transactional
    Incident advance(UUID id, IncidentApi.Advance request) {
        var incident = get(id);
        if (incident.revision() != request.revision()) {
            throw stale();
        }
        if (!incident.status().canAdvanceTo(request.status())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "That status change is not allowed.");
        }
        if (!store.advance(id, request.revision(), request.status(), OffsetDateTime.now(ZoneOffset.UTC))) {
            throw stale();
        }
        return get(id);
    }

    private ResponseStatusException stale() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "This incident changed. Read the updated case and try again.");
    }
}
