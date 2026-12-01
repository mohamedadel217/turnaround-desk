package dev.turnaround.incident;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
class IncidentStore {
    private final JdbcTemplate db;

    IncidentStore(JdbcTemplate db) {
        this.db = db;
    }

    void insert(Incident incident) {
        db.update("""
                insert into incidents (id, title, flight, airport, description, severity, status, revision, created_at, updated_at)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, incident.id(), incident.title(), incident.flight(), incident.airport(), incident.description(),
                incident.severity().name(), incident.status().name(), incident.revision(),
                incident.createdAt(), incident.updatedAt());
    }

    Optional<Incident> find(UUID id) {
        return db.query("select * from incidents where id = ?", this::map, id).stream().findFirst();
    }

    List<Incident> list(Incident.Status status, Incident.Severity severity, String query, int limit, int offset) {
        var sql = new StringBuilder("select * from incidents where 1 = 1");
        var parameters = new ArrayList<Object>();
        if (status != null) {
            sql.append(" and status = ?");
            parameters.add(status.name());
        }
        if (severity != null) {
            sql.append(" and severity = ?");
            parameters.add(severity.name());
        }
        if (!query.isBlank()) {
            var term = query.strip().toLowerCase(Locale.ROOT);
            sql.append(" and (position(? in lower(title)) > 0 or position(? in lower(flight)) > 0"
                    + " or position(? in lower(airport)) > 0)");
            parameters.addAll(List.of(term, term, term));
        }
        sql.append(" order by updated_at desc, id limit ? offset ?");
        parameters.add(limit);
        parameters.add(offset);
        return db.query(sql.toString(), this::map, parameters.toArray());
    }

    boolean advance(UUID id, int expectedRevision, Incident.Status target, OffsetDateTime updatedAt) {
        return db.update("""
                update incidents set status = ?, revision = revision + 1, updated_at = ?
                where id = ? and revision = ?
                """, target.name(), updatedAt, id, expectedRevision) == 1;
    }

    IncidentApi.Summary summary() {
        return db.queryForObject("""
                select count(case when status = 'OPEN' then 1 end) as awaiting,
                       count(case when status = 'IN_PROGRESS' then 1 end) as active,
                       count(case when status = 'RESOLVED' then 1 end) as resolved,
                       count(case when severity = 'HIGH' and status <> 'RESOLVED' then 1 end) as urgent
                from incidents
                """, (rs, row) -> new IncidentApi.Summary(
                rs.getLong("awaiting"), rs.getLong("active"), rs.getLong("resolved"), rs.getLong("urgent")));
    }

    private Incident map(ResultSet rs, int row) throws SQLException {
        return new Incident(rs.getObject("id", UUID.class), rs.getString("title"), rs.getString("flight"),
                rs.getString("airport"), rs.getString("description"), Incident.Severity.valueOf(rs.getString("severity")),
                Incident.Status.valueOf(rs.getString("status")), rs.getInt("revision"),
                rs.getObject("created_at", OffsetDateTime.class), rs.getObject("updated_at", OffsetDateTime.class));
    }
}
