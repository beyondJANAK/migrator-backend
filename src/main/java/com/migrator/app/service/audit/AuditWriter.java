package com.migrator.app.service.audit;

import com.migrator.app.enums.audit.AuditAction;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Writes the audit events no trigger can see (Project_Requirement.md §23).
 *
 * <p>§23 asks for "User Login" beside six kinds of change. The six are row changes and the database
 * records them itself; a login changes nothing, so it has to be written from here. This is the only
 * place in the application that inserts into {@code audit_logs} — everything else in that table
 * arrived through {@code if_modified_func()}.</p>
 *
 * <h3>Raw SQL rather than an entity</h3>
 * <p>{@code audit_logs} has no JPA entity and should not get one. It is immutable by trigger, it has
 * no {@code is_active} and no modified columns, and giving it a repository would put a {@code save}
 * and a {@code delete} on the one table in this database that must never have either. An insert
 * through {@link JdbcTemplate} is the whole of the write surface, which is exactly right.</p>
 *
 * <h3>It never throws</h3>
 * <p>An audit write must not be able to fail a login. Refusing to sign somebody in because the trail
 * could not be written would turn a full disk into an outage — and the failure it is protecting
 * against, an unrecorded login, is one this log itself reports.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuditWriter {

    /** Matches what {@code if_modified_func()} writes, so both sorts of row read the same way. */
    private static final String INSERT_SQL = """
            insert into audit_logs (table_name, reference_id, action, action_by, txid,
                                    application_name, ip_address, new_data)
            values ('users', ?, ?, ?, txid_current(),
                    current_setting('application_name', true), cast(? as inet),
                    cast(? as jsonb))
            """;

    private final JdbcTemplate jdbcTemplate;

    /**
     * Records a sign-in event.
     *
     * <p>{@code userId} is null on a failed attempt at an account that does not exist, which is the
     * common shape of a guessing attack — the username is still recorded in {@code new_data}, since
     * <em>which</em> account was being guessed at is the interesting part.</p>
     */
    public void signIn(AuditAction action, Long userId, String username, HttpServletRequest request) {
        try {
            jdbcTemplate.update(INSERT_SQL,
                    userId == null ? null : String.valueOf(userId),
                    action.name(),
                    userId == null ? "SYSTEM" : String.valueOf(userId),
                    clientIp(request),
                    json(username, request));
        } catch (RuntimeException e) {
            // Never rethrow - see the class note.
            log.error("Could not write a {} audit row for {}: {}", action, username, e.getMessage());
        }
    }

    /**
     * The address the request came from, honouring one proxy hop.
     *
     * <p>{@code X-Forwarded-For} is taken when present because the application runs behind a proxy
     * in every deployment that matters, and without it every row would record the proxy. Only the
     * first entry: the rest of that header is whatever the client chose to send.</p>
     */
    private String clientIp(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        String forwarded = request.getHeader("X-Forwarded-For");
        String address = forwarded != null && !forwarded.isBlank()
                ? forwarded.split(",")[0].strip()
                : request.getRemoteAddr();
        // The column is inet, and an unparseable value would fail the insert - which is exactly the
        // failure that must not cost somebody their login.
        return address == null || address.isBlank() || address.length() > 45 ? null : address;
    }

    /** The little context a sign-in has: who was named, and what they were using. */
    private String json(String username, HttpServletRequest request) {
        String agent = request == null ? null : request.getHeader("User-Agent");
        return "{\"username\":" + quote(username) + ",\"userAgent\":" + quote(agent) + "}";
    }

    private String quote(String value) {
        if (value == null) {
            return "null";
        }
        String trimmed = value.length() > 300 ? value.substring(0, 300) : value;
        return "\"" + trimmed.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", " ").replace("\r", " ") + "\"";
    }
}
