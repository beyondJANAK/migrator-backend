package com.migrator.app.service.audit;

import com.migrator.app.enums.audit.AuditAction;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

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
