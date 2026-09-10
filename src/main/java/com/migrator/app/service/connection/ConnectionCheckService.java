package com.migrator.app.service.connection;

import com.migrator.app.core.crypto.CredentialEncryptionUtil;
import com.migrator.app.core.exception.BadRequestException;
import com.migrator.app.dto.res.connection.ConnectionTestRes;
import com.migrator.app.mapper.connection.ConnectionCheckMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class ConnectionCheckService {
    private final ConnectionCheckMapper checks;
    private final DynamicDataSourceService dataSources;
    private final CredentialEncryptionUtil credentials;

    public ConnectionTestRes checkSaved(Long id, String triggerKind, Long userId) {
        var connection = checks.eligible(id)
                .orElseThrow(() -> new BadRequestException("The connection, environment or project is disabled or unavailable."));
        ConnectionTestRes result;
        try {
            result = dataSources.test(connection.getHost(), connection.getPort(), connection.getDatabaseName(),
                    connection.getUsername(), credentials.decrypt(connection.getPasswordEncrypted()), connection.isSslEnabled());
        } catch (RuntimeException exception) {
            result = new ConnectionTestRes(false, "Connection check could not be completed.", 0);
        }
        record(id, result, triggerKind, userId);
        return result;
    }

    public void record(Long id, ConnectionTestRes result, String triggerKind, Long userId) {
        // Driver messages may contain endpoint or credential details; retain only the outcome.
        checks.record(id, result, triggerKind,
                result.isReachable() ? "Connection established." : "Connection failed. Check network, credentials and database availability.", userId);
    }
}
