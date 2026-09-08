package com.migrator.app.seed;

import com.migrator.app.enums.rbac.ModuleCode;
import com.migrator.app.entity.account.User;
import com.migrator.app.entity.rbac.AppModule;
import com.migrator.app.entity.rbac.Role;
import com.migrator.app.entity.rbac.RolePermission;
import com.migrator.app.entity.rbac.UserRole;
import com.migrator.app.enums.rbac.ModuleScope;
import com.migrator.app.enums.rbac.PermissionAction;
import com.migrator.app.repo.account.UserRepository;
import com.migrator.app.repo.rbac.AppModuleRepository;
import com.migrator.app.repo.rbac.RolePermissionRepository;
import com.migrator.app.repo.rbac.RoleRepository;
import com.migrator.app.repo.rbac.UserRoleRepository;
import com.migrator.app.service.account.PermissionService;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Seeds the module catalogue and the bootstrap administrator so the app is usable on a fresh
 * database.
 *
 * <p>Modules are upserted by code every startup (new screens appear automatically as later slices
 * add them). Roles and assignments are only created when missing - an admin's edits to grants are
 * never overwritten by a restart.</p>
 */
@Slf4j
@Component
@Order(1)
@RequiredArgsConstructor
public class RbacSeeder implements CommandLineRunner {

    private static final String ADMIN_USERNAME = "admin";
    private static final String ADMIN_EMAIL = "admin@migrator.local";
    @Value("${app.bootstrap-password}")
    private String bootstrapPassword;
    private static final String ADMIN_ROLE_CODE = "ADMINISTRATOR";
    private static final String ADMIN_ROLE_NAME = "Administrator";

    private final AppModuleRepository appModuleRepository;
    private final RoleRepository roleRepository;
    private final RolePermissionRepository rolePermissionRepository;
    private final UserRoleRepository userRoleRepository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final PermissionService permissionService;

    @Override
    @Transactional
    public void run(String... args) {
        seedModules();
        User admin = seedAdminUser();
        Role adminRole = seedAdminRole();
        seedAdminAssignment(admin, adminRole);
    }

    /**
     * The screen catalogue. Order here is the sidebar order; codes must match
     * {@link ModuleCode} and the frontend's copy of them.
     */
    private void seedModules() {
        List<AppModule> definitions = List.of(
                module(ModuleCode.DASHBOARD, "Dashboard", "/dashboard", "dashboard", ModuleScope.SYSTEM, 10),
                module(ModuleCode.PROJECTS, "Projects", "/projects", "folder", ModuleScope.SYSTEM, 20),
                module(ModuleCode.USERS, "Users", "/users", "users", ModuleScope.SYSTEM, 30),
                module(ModuleCode.ROLES, "Roles", "/roles", "shield", ModuleScope.SYSTEM, 40),
                module(ModuleCode.AUDIT_LOGS, "Audit Logs", "/audit-logs", "history", ModuleScope.SYSTEM, 50),
                module(ModuleCode.SETTINGS, "Company Settings", "/settings", "settings", ModuleScope.SYSTEM, 60),

                module(ModuleCode.ENVIRONMENTS, "Environments", "/environments", "layers", ModuleScope.PROJECT, 10),
                module(ModuleCode.CONNECTIONS, "Connections", "/connections", "database", ModuleScope.PROJECT, 20),
                module(ModuleCode.SQL_CONSOLE, "SQL Console", "/console", "terminal", ModuleScope.PROJECT, 25),
                module(ModuleCode.MIGRATION_PROFILES, "Migration Profiles", "/profiles", "settings", ModuleScope.PROJECT, 30),
                module(ModuleCode.MIGRATIONS, "Migrations", "/migrations", "play", ModuleScope.PROJECT, 40),
                module(ModuleCode.EXCEL_IMPORT, "Excel Import", "/excel-import", "upload", ModuleScope.PROJECT, 50),
                module(ModuleCode.FAILED_RECORDS, "Failed Records", "/failed-records", "alert", ModuleScope.PROJECT, 60),
                module(ModuleCode.MIGRATION_HISTORY, "Migration History", "/history", "clock", ModuleScope.PROJECT, 70),
                module(ModuleCode.REPORTS, "Reports", "/reports", "chart", ModuleScope.PROJECT, 80));

        for (AppModule definition : definitions) {
            appModuleRepository.findByCode(definition.getCode()).ifPresentOrElse(existing -> {
                // Refresh presentation fields so renamed/reordered screens propagate; never touch
                // is_active, which an admin may have deliberately turned off.
                existing.setName(definition.getName());
                existing.setRoute(definition.getRoute());
                existing.setIcon(definition.getIcon());
                existing.setScope(definition.getScope());
                existing.setParentCode(definition.getParentCode());
                existing.setDisplayOrder(definition.getDisplayOrder());
                appModuleRepository.save(existing);
            }, () -> appModuleRepository.save(definition));
        }
    }

    private User seedAdminUser() {
        return userRepository.findByUsername(ADMIN_USERNAME).orElseGet(() -> {
            if (bootstrapPassword == null || bootstrapPassword.isBlank())
                throw new IllegalStateException("Set APP_BOOTSTRAP_PASSWORD to create the initial administrator.");
            User admin = User.builder()
                    .username(ADMIN_USERNAME)
                    .email(ADMIN_EMAIL)
                    .passwordHash(passwordEncoder.encode(bootstrapPassword))
                    .build();
            log.info("Seeded default admin user (username={}).", ADMIN_USERNAME);
            return userRepository.save(admin);
        });
    }

    /** Bootstrap role holding every action on every module; flagged system so it can't be deleted. */
    private Role seedAdminRole() {
        Role role = roleRepository.findByCode(ADMIN_ROLE_CODE).orElseGet(() -> {
            Role created = Role.builder()
                    .code(ADMIN_ROLE_CODE)
                    .name(ADMIN_ROLE_NAME)
                    .description("Full access to every module. Seeded and protected.")
                    .system(true)
                    .build();
            log.info("Seeded system role '{}'.", ADMIN_ROLE_CODE);
            return roleRepository.save(created);
        });

        // Re-grant on every startup so modules added by later slices are covered automatically -
        // otherwise the administrator silently lacks access to each new screen.
        List<RolePermission> existing = rolePermissionRepository.findActiveByRole(role.getId());
        List<AppModule> modules = appModuleRepository.findActive(null);
        List<RolePermission> missing = new ArrayList<>();

        for (AppModule module : modules) {
            for (PermissionAction action : PermissionAction.values()) {
                boolean alreadyGranted = existing.stream().anyMatch(
                        rp -> rp.getModuleId().equals(module.getId()) && rp.getAction() == action);
                if (!alreadyGranted) {
                    missing.add(RolePermission.builder()
                            .roleId(role.getId())
                            .moduleId(module.getId())
                            .action(action)
                            .build());
                }
            }
        }
        if (!missing.isEmpty()) {
            rolePermissionRepository.saveAll(missing);
            log.info("Granted {} new permission(s) to system role '{}'.", missing.size(), ADMIN_ROLE_CODE);

            // Evict, or the grants just written are invisible to every guard for up to the cache
            // TTL. Redis outlives an application restart, so the set cached before this startup
            // does not contain a module added by it — and the resulting failure is the worst shape
            // a bug can take: the init payload lists the new screen (it reads the database), the
            // endpoint behind it refuses (it reads the cache), and it fixes itself half an hour
            // later so nobody can reproduce it.
            //
            // This is the path the cache's own contract missed: eviction was wired into every
            // *user-initiated* grant change, and seeding is a grant change nobody initiates.
            permissionService.evictAll();
        }
        return role;
    }

    /**
     * Gives the bootstrap admin the role app-wide, which is what makes its PROJECT-scope grants
     * apply in every project without the admin being enrolled in each one. Ordinary members get
     * per-project permissions instead, granted on the project itself.
     */
    private void seedAdminAssignment(User admin, Role adminRole) {
        boolean alreadyAssigned = userRoleRepository.findRoles(admin.getId()).stream()
                .anyMatch(ur -> ur.getRoleId().equals(adminRole.getId()));
        if (alreadyAssigned) {
            return;
        }
        userRoleRepository.save(UserRole.builder()
                .userId(admin.getId())
                .roleId(adminRole.getId())
                .build());
        log.info("Assigned system role '{}' to user '{}'.", ADMIN_ROLE_CODE, ADMIN_USERNAME);
    }

    private AppModule module(ModuleCode code, String name, String route, String icon, ModuleScope scope, int order) {
        return AppModule.builder()
                .code(code.code())
                .name(name)
                .route(route)
                .icon(icon)
                .scope(scope)
                .displayOrder(order)
                .build();
    }

    /** Convenience for future grouped modules; kept alongside the seeder that would use it. */
    @SuppressWarnings("unused")
    private static List<PermissionAction> allActions() {
        return Arrays.asList(PermissionAction.values());
    }
}
