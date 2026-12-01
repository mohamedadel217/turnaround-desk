package dev.turnaround.incident;

import java.time.OffsetDateTime;
import java.util.UUID;

record Incident(UUID id, String title, String flight, String airport, String description, Severity severity,
                Status status, int revision, OffsetDateTime createdAt, OffsetDateTime updatedAt) {
    enum Severity { LOW, MEDIUM, HIGH }

    enum Status {
        OPEN, IN_PROGRESS, RESOLVED;

        boolean canAdvanceTo(Status next) {
            return switch (this) {
                case OPEN -> next == IN_PROGRESS;
                case IN_PROGRESS -> next == RESOLVED;
                case RESOLVED -> false;
            };
        }
    }
}
