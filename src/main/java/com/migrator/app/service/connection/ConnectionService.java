package com.migrator.app.service.connection;

import com.migrator.app.core.config.auditing.AuthenticatedUser;
import com.migrator.app.core.constants.GlobalAppConstants;
import com.migrator.app.core.crypto.CredentialEncryptionUtil;
import com.migrator.app.core.dto.res.DropdownRes;
import com.migrator.app.core.dto.res.PaginatedRes;
import com.migrator.app.core.exception.AccessDeniedException;
import com.migrator.app.core.exception.BadRequestException;
import com.migrator.app.core.exception.ResourceAlreadyExistsException;
import com.migrator.app.core.exception.ResourceNotFoundException;
import com.migrator.app.core.utils.EntityLookupUtil;
import com.migrator.app.core.utils.common.AppUtil;
import com.migrator.app.core.utils.common.LOG;
import com.migrator.app.core.utils.handler.PaginatedResHandler;
import com.migrator.app.dto.req.connection.ConnectionFilterReq;
import com.migrator.app.dto.req.connection.ConnectionReq;
import com.migrator.app.dto.req.connection.ConnectionTestReq;
import com.migrator.app.dto.res.connection.ConnectionRes;
import com.migrator.app.dto.res.connection.ConnectionTestRes;
import com.migrator.app.dto.res.connection.SchemaColumnRes;
import com.migrator.app.dto.res.connection.SchemaTableRes;
import com.migrator.app.entity.connection.DbConnection;
import com.migrator.app.entity.environment.Environment;
import com.migrator.app.enums.connection.ConnectionAccessMode;
import com.migrator.app.mapper.connection.ConnectionMapper;
import com.migrator.app.repo.connection.DbConnectionRepository;
import com.migrator.app.repo.environment.EnvironmentRepository;
import com.migrator.app.repo.project.ProjectRepository;
import com.migrator.app.service.account.PermissionService;
import com.migrator.app.service.access.ProjectAccess;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Database connection administration (Project_Requirement.md §4).
 *
 * <p>Two things every method here has to get right. First, a connection belongs to an environment,
 * and the endpoint guard only sees the <b>project</b> in the path - so every method additionally
 * checks that the caller's membership reaches the environment involved. Without that, a member
 * assigned to QA could read or edit Production's credentials by naming its environment id.</p>
 *
 * <p>Second, the password is write-only. It is stored AES-GCM encrypted, decrypted only when a
 * connection is actually opened, and never placed in a response DTO - which is why an update with
 * a blank password keeps the stored one instead of overwriting it with empty.</p>
 */
@Service
@RequiredArgsConstructor
public class ConnectionService {

    private final DbConnectionRepository dbConnectionRepository;
    private final ProjectAccess projectAccess;
    private final ConnectionMapper connectionMapper;
    private final EnvironmentRepository environmentRepository;
    private final ProjectRepository projectRepository;
    private final CredentialEncryptionUtil credentialEncryptionUtil;
    private final DynamicDataSourceService dynamicDataSourceService;
    private final PermissionService permissionService;
    private final AuthenticatedUser authenticatedUser;
    private final String className = this.getClass().getName();

    /** Create or update (id null = create). Code and environment are create-only. */
    @Transactional
    public Long saveConnection(Long projectId, ConnectionReq req) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        assertEnvironmentReachable(projectId, req.getEnvironmentId());
        assertNameAvailable(req.getEnvironmentId(), req.getName(), req.getId());

        DbConnection connection;
        if (req.getId() == null) {
            assertCodeAvailable(req.getEnvironmentId(), req.getCode());
            if (req.getPassword() == null || req.getPassword().isBlank()) {
                throw new BadRequestException("A password is required.");
            }
            connection = DbConnection.builder()
                    .projectId(projectId)
                    .environmentId(req.getEnvironmentId())
                    .code(req.getCode())
                    .build();
        } else {
            connection = loadInProject(projectId, req.getId());
            // The environment is part of the connection's identity - profiles are written against
            // "the source database in QA", and moving it would repoint them silently.
            if (!connection.getEnvironmentId().equals(req.getEnvironmentId())) {
                throw new BadRequestException("A connection cannot be moved to another environment.");
            }
        }

        connection.setName(req.getName());
        connection.setDescription(req.getDescription());
        connection.setHost(req.getHost());
        connection.setPort(req.getPort());
        connection.setDatabaseName(req.getDatabaseName());
        connection.setSchemaName(req.getSchemaName());
        connection.setUsername(req.getUsername());
        connection.setSslEnabled(req.isSslEnabled());
        // Absent means READ_ONLY on create and "leave it alone" on update - the same rule the
        // password below follows, and for the same reason. A client that does not send the field
        // must not change it by accident in either direction: silently opening a connection up
        // would be unsafe, and silently closing one would break a profile that already runs.
        if (req.getAccessMode() != null) {
            connection.setAccessMode(req.getAccessMode());
        } else if (req.getId() == null) {
            connection.setAccessMode(ConnectionAccessMode.READ_ONLY);
        }

        // Blank on update = leave the stored password alone. The client was never given it, so it
        // has nothing to send back, and treating blank as "clear it" would silently break the row.
        if (req.getPassword() != null && !req.getPassword().isBlank()) {
            connection.setPasswordEncrypted(credentialEncryptionUtil.encrypt(req.getPassword()));
        }

        Long id = dbConnectionRepository.save(connection).getId();
        // Host, credentials or schema may have changed; a warm pool would keep using the old ones.
        dynamicDataSourceService.evict(id);
        return id;
    }

    public PaginatedRes<ConnectionRes> listConnections(Long projectId, ConnectionFilterReq req) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        EntityLookupUtil.existsByIdOrThrow(projectRepository, projectId, "Project");
        if (req.getEnvironmentId() != null) {
            assertEnvironmentReachable(projectId, req.getEnvironmentId());
        }

        Long userId = authenticatedUser.getId();
        return PaginatedResHandler.getPaginatedData(connectionMapper.getConnections(
                projectId, req.getEnvironmentId(), req.getSearchValue(),
                userId, projectAccess.isSystemAdmin(userId), req.getPagination()));
    }

    public ConnectionRes getConnectionById(Long projectId, Long id) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        return toRes(loadInProject(projectId, id));
    }

    /** Enabled connections in one environment, for the profile pickers in later slices. */
    public List<DropdownRes> listConnectionOptions(Long projectId, Long environmentId) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        assertEnvironmentReachable(projectId, environmentId);
        return connectionMapper.getConnectionOptions(environmentId);
    }

    /** §4 "Enable / Disable Connection" - reversible, and not a delete. */
    @Transactional
    public Boolean toggleConnection(Long projectId, Long id) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        DbConnection connection = loadInProject(projectId, id);
        connection.setEnabled(!connection.isEnabled());
        dbConnectionRepository.save(connection);
        // A disabled connection must stop working now, not when its pool happens to go idle.
        dynamicDataSourceService.evict(id);
        return connection.isEnabled();
    }

    @Transactional
    public Boolean deleteConnection(Long projectId, Long id) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        loadInProject(projectId, id);
        dbConnectionRepository.deleteById(id);
        dynamicDataSourceService.evict(id);
        return true;
    }

    /**
     * §4 "Test Connection". Works on details that have not been saved yet, so the form can be
     * verified before it is submitted; an id with a blank password reuses the stored one.
     */
    public ConnectionTestRes testConnection(Long projectId, ConnectionTestReq req) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);

        String password = req.getPassword();
        if ((password == null || password.isBlank()) && req.getId() != null) {
            password = credentialEncryptionUtil.decrypt(loadInProject(projectId, req.getId()).getPasswordEncrypted());
        }
        if (password == null || password.isBlank()) {
            throw new BadRequestException("A password is required to test the connection.");
        }

        return dynamicDataSourceService.test(req.getHost(), req.getPort(), req.getDatabaseName(),
                req.getUsername(), password, req.isSslEnabled());
    }

    /** Tables in the connected database - the input to table mapping in slice 5. */
    public List<SchemaTableRes> listTables(Long projectId, Long id) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        return dynamicDataSourceService.listTables(loadEnabledInProject(projectId, id));
    }

    /** Columns of one table, with its primary and foreign keys - the input to column mapping. */
    public List<SchemaColumnRes> listColumns(Long projectId, Long id, String tableName) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        projectAccess.assertCanAccess(projectId);
        if (tableName == null || tableName.isBlank()) {
            throw new BadRequestException("A table name is required.");
        }
        return dynamicDataSourceService.listColumns(loadEnabledInProject(projectId, id), tableName);
    }

    /** Hard-deletes an environment's connections; called when the environment itself goes. */
    @Transactional
    public void deleteByEnvironment(Long environmentId) {
        dbConnectionRepository.deleteAllByEnvironment(environmentId);
        dynamicDataSourceService.evictAll();
    }

    /**
     * Loads a connection, refusing one from another project and one in an environment the caller
     * cannot reach. Both fail the same way a missing row does - whether it exists somewhere the
     * caller cannot see is not their business.
     */
    private DbConnection loadInProject(Long projectId, Long id) {
        DbConnection connection = EntityLookupUtil.findByIdOrThrow(dbConnectionRepository, id, "Connection");
        if (!connection.getProjectId().equals(projectId)) {
            throw new ResourceNotFoundException("Connection not found.");
        }
        // Not found rather than forbidden: whether a connection exists in an environment somebody
        // cannot reach is not their business to learn from an error message.
        if (!projectAccess.canAccessEnvironment(projectId, connection.getEnvironmentId())) {
            throw new ResourceNotFoundException("Connection not found.");
        }
        return connection;
    }

    /**
     * The one way to get a connection that is safe to actually dial: it exists, it belongs to this
     * project, the caller's assignment reaches its environment, and it is not disabled. Callers
     * that open a socket to a user's database - introspection here, the SQL console, the migration
     * engine - all come through this rather than loading the row themselves, so the four checks
     * cannot be forgotten in one place and remembered in another.
     */
    public DbConnection requireUsableConnection(Long projectId, Long id) {
        projectAccess.assertCanAccess(projectId);
        return loadEnabledInProject(projectId, id);
    }

    /**
     * The same checks minus the enabled one, for callers that only need to <b>name</b> a
     * connection rather than dial it - a migration profile being configured, most of all. A
     * disabled connection is still a legitimate thing to write a profile against; it just cannot
     * be introspected or run until someone turns it back on, and those callers use
     * {@link #requireUsableConnection} instead.
     */
    public DbConnection requireReachableConnection(Long projectId, Long id) {
        projectAccess.assertCanAccess(projectId);
        return loadInProject(projectId, id);
    }

    /** Introspection needs a usable connection, so a disabled one is refused rather than dialled. */
    private DbConnection loadEnabledInProject(Long projectId, Long id) {
        DbConnection connection = loadInProject(projectId, id);
        if (!connection.isEnabled()) {
            throw new BadRequestException("This connection is disabled.");
        }
        return connection;
    }

    /** The environment must exist in this project, and the caller's assignment must reach it. */
    private void assertEnvironmentReachable(Long projectId, Long environmentId) {
        Environment environment = EntityLookupUtil.findByIdOrThrow(
                environmentRepository, environmentId, "Environment");
        if (!environment.getProjectId().equals(projectId)) {
            throw new BadRequestException("That environment does not belong to this project.");
        }
        if (!projectAccess.canAccessEnvironment(projectId, environmentId)) {
            throw new AccessDeniedException("You are not assigned to this environment.");
        }
    }

    private ConnectionRes toRes(DbConnection connection) {
        Environment environment = EntityLookupUtil.findByIdOrNull(
                environmentRepository, connection.getEnvironmentId());
        return ConnectionRes.builder()
                .id(connection.getId())
                .projectId(connection.getProjectId())
                .environmentId(connection.getEnvironmentId())
                .environmentName(environment == null ? null : environment.getName())
                .code(connection.getCode())
                .name(connection.getName())
                .description(connection.getDescription())
                .host(connection.getHost())
                .port(connection.getPort())
                .databaseName(connection.getDatabaseName())
                .schemaName(connection.getSchemaName())
                .username(connection.getUsername())
                .sslEnabled(connection.isSslEnabled())
                .enabled(connection.isEnabled())
                .accessMode(connection.getAccessMode())
                .production(environment != null && environment.isProduction())
                .build();
    }

    /**
     * Checks soft-deleted rows too: the unique constraint covers them, so reusing a deleted
     * connection's code would otherwise fail at the database with an opaque error.
     */
    private void assertCodeAvailable(Long environmentId, String code) {
        dbConnectionRepository.findByEnvironmentAndCode(environmentId, code).ifPresent(existing -> {
            throw new ResourceAlreadyExistsException("A connection with this code already exists in the environment.");
        });
    }

    private void assertNameAvailable(Long environmentId, String name, Long currentId) {
        dbConnectionRepository.findActiveByEnvironmentAndName(environmentId, name).ifPresent(existing -> {
            if (!existing.getId().equals(currentId)) {
                throw new ResourceAlreadyExistsException(
                        "A connection with this name already exists in the environment.");
            }
        });
    }
}
