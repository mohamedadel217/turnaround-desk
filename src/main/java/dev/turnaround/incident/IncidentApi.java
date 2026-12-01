package dev.turnaround.incident;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
class IncidentApi {
    private final IncidentService service;
    private final IncidentStore store;

    IncidentApi(IncidentService service, IncidentStore store) {
        this.service = service;
        this.store = store;
    }

    @GetMapping("/incidents")
    Page list(@RequestParam(required = false) Incident.Status status,
              @RequestParam(required = false) Incident.Severity severity,
              @RequestParam(defaultValue = "") @Size(max = 100) @Pattern(regexp = NO_NUL) String q,
              @RequestParam(defaultValue = "0") @Min(0) @Max(10000) int offset) {
        var results = store.list(status, severity, q, 13, offset);
        return new Page(results.stream().limit(12).toList(), results.size() > 12);
    }

    @GetMapping("/incidents/{id}")
    Incident get(@PathVariable UUID id) {
        return service.get(id);
    }

    @GetMapping("/summary")
    Summary summary() {
        return store.summary();
    }

    @PostMapping("/incidents")
    ResponseEntity<Incident> create(@Valid @RequestBody Create request) {
        var incident = service.create(request);
        return ResponseEntity.created(URI.create("/api/incidents/" + incident.id())).body(incident);
    }

    @PatchMapping("/incidents/{id}/status")
    Incident advance(@PathVariable UUID id, @Valid @RequestBody Advance request) {
        return service.advance(id, request);
    }

    /** PostgreSQL rejects NUL in text values, so it must fail validation rather than surface as a 500. */
    static final String NO_NUL = "[^\\x00]*";
    static final String NO_NUL_MESSAGE = "must not contain null characters";

    record Create(@NotBlank @Size(max = 120) @Pattern(regexp = NO_NUL, message = NO_NUL_MESSAGE) String title,
                  @NotBlank @Pattern(regexp = "[A-Za-z0-9]{2,3}[0-9]{1,4}[A-Za-z]?",
                          message = "must be a flight number such as ZX204") String flight,
                  @NotBlank @Pattern(regexp = "[A-Za-z]{3}", message = "must be a three-letter airport code") String airport,
                  @NotBlank @Size(max = 1000) @Pattern(regexp = NO_NUL, message = NO_NUL_MESSAGE) String description,
                  @NotNull Incident.Severity severity) {}

    record Advance(@NotNull Incident.Status status, @NotNull @PositiveOrZero Integer revision) {}
    record Page(List<Incident> items, boolean hasMore) {}
    record Summary(long awaiting, long active, long resolved, long urgent) {}
}
