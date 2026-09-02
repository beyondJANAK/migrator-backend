package com.migrator.app.service.project;

import com.migrator.app.core.config.auditing.AuthenticatedUser;
import com.migrator.app.core.constants.GlobalAppConstants;
import com.migrator.app.core.dto.res.DropdownRes;
import com.migrator.app.core.dto.res.PaginatedRes;
import com.migrator.app.core.exception.BadRequestException;
import com.migrator.app.core.exception.ResourceAlreadyExistsException;
import com.migrator.app.core.utils.EntityLookupUtil;
import com.migrator.app.core.utils.common.AppUtil;
import com.migrator.app.core.utils.common.LOG;
import com.migrator.app.core.utils.handler.PaginatedResHandler;
import com.migrator.app.dto.req.project.ProjectFilterReq;
import com.migrator.app.dto.req.project.ProjectMemberReq;
import com.migrator.app.dto.req.project.ProjectReq;
import com.migrator.app.dto.res.project.ProjectMemberRes;
import com.migrator.app.core.dto.req.SearchFilter;
import com.migrator.app.dto.res.project.ProjectMemberRow;
import com.migrator.app.dto.res.project.ProjectPickRes;
import com.migrator.app.dto.res.project.ProjectRes;
import com.migrator.app.dto.res.project.UserRoleRow;
import com.migrator.app.entity.environment.Environment;
import com.migrator.app.entity.project.Project;
import com.migrator.app.entity.project.ProjectMember;
import com.migrator.app.enums.project.ProjectStatus;
import com.migrator.app.mapper.project.ProjectMapper;
import com.migrator.app.repo.account.UserRepository;
import com.migrator.app.repo.connection.DbConnectionRepository;
import com.migrator.app.repo.console.QueryHistoryRepository;
import com.migrator.app.repo.console.QueryTabRepository;
import com.migrator.app.repo.environment.EnvironmentRepository;
import com.migrator.app.repo.project.ProjectMemberRepository;
import com.migrator.app.repo.profile.MigrationProfileRepository;
import com.migrator.app.repo.profile.ProfileColumnMappingRepository;
import com.migrator.app.repo.profile.ProfileTableMappingRepository;
import com.migrator.app.repo.project.ProjectRepository;
import com.migrator.app.service.account.PermissionService;
import com.migrator.app.service.access.ProjectAccess;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Project administration (Project_Requirement.md §2): CRUD, archive/restore, settings, and the
 * membership that decides who can reach a project and which of its environments.
 */
@Service
@RequiredArgsConstructor
public class ProjectService {

    private final ProjectRepository projectRepository;
    private final ProjectAccess projectAccess;
    private final ProjectMapper projectMapper;
    private final ProjectMemberRepository projectMemberRepository;
    private final EnvironmentRepository environmentRepository;
    private final DbConnectionRepository dbConnectionRepository;
    private final QueryTabRepository queryTabRepository;
    private final QueryHistoryRepository queryHistoryRepository;
    private final MigrationProfileRepository migrationProfileRepository;
    private final ProfileTableMappingRepository profileTableMappingRepository;
    private final ProfileColumnMappingRepository profileColumnMappingRepository;
    private final UserRepository userRepository;
    private final PermissionService permissionService;
    private final AuthenticatedUser authenticatedUser;
    private final String className = this.getClass().getName();

    /** Create or update (id null = create). Code is create-only. */
    @Transactional
    public Long saveProject(ProjectReq req) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);

        assertNameAvailable(req.getName(), req.getId());

        Project project = EntityLookupUtil.findByIdOrNew(projectRepository, req.getId(), Project::new, "Project");
        if (req.getId() == null) {
            assertCodeAvailable(req.getCode());
            // Set once: environments, connections and profiles all reference a project by code in
            // exported configs, so an edit here would break them silently.
            project.setCode(req.getCode());
            project.setStatus(ProjectStatus.ACTIVE);
        }

        project.setName(req.getName());
        project.setDescription(req.getDescription());
        project.setBatchSize(req.getBatchSize());
        project.setStopOnError(req.isStopOnError());
        return projectRepository.save(project).getId();
    }

    public PaginatedRes<ProjectRes> listProjects(ProjectFilterReq req) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        assertKnownStatus(req.getStatus());
        Long userId = authenticatedUser.getId();
        return PaginatedResHandler.getPaginatedData(
                projectMapper.getProjects(req.getSearchValue(), req.getStatus(), userId,
                        projectAccess.isSystemAdmin(userId), req.getPagination()));
    }

    public ProjectRes getProjectById(Long id) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        Project project = EntityLookupUtil.findByIdOrThrow(projectRepository, id, "Project");
        return toRes(project);
    }

    /**
     * Archive / restore. Archiving is reversible and non-destructive: the project keeps its
     * environments, connections and history, it simply drops out of the working navigation.
     */
    @Transactional
    public String archiveProject(Long id) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        Project project = EntityLookupUtil.findByIdOrThrow(projectRepository, id, "Project");
        project.setStatus(project.getStatus() == ProjectStatus.ARCHIVED
                ? ProjectStatus.ACTIVE
                : ProjectStatus.ARCHIVED);
        projectRepository.save(project);
        return project.getStatus().name();
    }

    /**
     * Soft-deletes the project and hard-deletes what only existed inside it - its environments,
     * their connections, and its memberships. Leaving those behind would keep credentials and
     * access alive inside a project nobody can see, and anything reusing the id would inherit them.
     */
    @Transactional
    public Boolean deleteProject(Long id) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        EntityLookupUtil.findByIdOrThrow(projectRepository, id, "Project");

        projectMemberRepository.deleteAllByProject(id);
        queryTabRepository.deleteAllByProject(id);
        queryHistoryRepository.deleteAllByProject(id);
        // Mappings first, then the profiles they hang off, then the connections those name -
        // each row is meaningless without the one below it, so they go in that order.
        profileColumnMappingRepository.deleteAllByProject(id);
        profileTableMappingRepository.deleteAllByProject(id);
        migrationProfileRepository.deleteAllByProject(id);
        dbConnectionRepository.deleteAllByProject(id);
        environmentRepository.deleteAllByProject(id);
        projectRepository.deletePermanentlyById(id);
        permissionService.evictAll();
        return true;
    }

    // --- membership (Project_Requirement.md §2 "Assign users", §3 "Assign user permissions") ---

    /**
     * Everyone assigned to the project, with the environments they may work in and the roles they
     * hold. Two queries rather than one: joining roles into the membership rows would multiply
     * every environment by every role.
     */
    public List<ProjectMemberRes> listMembers(Long projectId) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        EntityLookupUtil.existsByIdOrThrow(projectRepository, projectId, "Project");

        Map<Long, List<String>> rolesByUser = new LinkedHashMap<>();
        for (UserRoleRow row : projectMapper.getMemberRoles(projectId)) {
            rolesByUser.computeIfAbsent(row.getUserId(), key -> new ArrayList<>()).add(row.getRoleName());
        }

        // Insertion-ordered: the query already sorted by username, then environment display order.
        Map<Long, ProjectMemberRes> members = new LinkedHashMap<>();
        for (ProjectMemberRow row : projectMapper.getMembers(projectId)) {
            ProjectMemberRes member = members.computeIfAbsent(row.getUserId(), userId -> ProjectMemberRes.builder()
                    .userId(userId)
                    .username(row.getUsername())
                    .email(row.getEmail())
                    .environments(new ArrayList<>())
                    .roles(rolesByUser.getOrDefault(userId, List.of()))
                    .build());

            if (row.getEnvironmentId() == null) {
                member.setAllEnvironments(true);
            } else {
                member.getEnvironments().add(DropdownRes.builder()
                        .id(row.getEnvironmentId())
                        .name(row.getEnvironmentName())
                        .build());
            }
        }
        return List.copyOf(members.values());
    }

    /**
     * Adds a member, or replaces the environments an existing member may work in. The request
     * carries the complete desired set for this project; other projects are untouched.
     *
     * <p>No permissions are set here - those come from the member's roles. This call only decides
     * how far they reach.</p>
     */
    @Transactional
    public Long saveMember(Long projectId, ProjectMemberReq req) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        EntityLookupUtil.existsByIdOrThrow(projectRepository, projectId, "Project");
        EntityLookupUtil.existsByIdOrThrow(userRepository, req.getUserId(), "User");

        List<ProjectMember> assignments = buildAssignments(projectId, req);

        // Bulk delete first so it flushes before the re-inserts (BACKEND_PROJECT_PATTERN.md §25).
        projectMemberRepository.deleteByUserAndProject(req.getUserId(), projectId);
        projectMemberRepository.saveAll(assignments);
        return req.getUserId();
    }

    @Transactional
    public Boolean removeMember(Long projectId, Long userId) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        EntityLookupUtil.existsByIdOrThrow(projectRepository, projectId, "Project");

        if (!projectMemberRepository.isMember(userId, projectId)) {
            throw new BadRequestException("This user is not a member of the project.");
        }
        projectMemberRepository.deleteByUserAndProject(userId, projectId);
        return true;
    }

    /**
     * Projects one user may open.
     *
     * <p>The system administrator gets every live project; anybody else gets the ones they created
     * or were assigned to. The flag is what the query branches on - it does not filter by user at
     * all when it is true, so an administrator's list costs no membership lookup.</p>
     */
    public List<DropdownRes> listAccessibleProjects(Long userId) {
        return projectMapper.getAccessibleProjects(userId, projectAccess.isSystemAdmin(userId));
    }

    public PaginatedRes<ProjectPickRes> pickProjects(SearchFilter req) {
        LOG.info(className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        Long userId = authenticatedUser.getId();
        return PaginatedResHandler.getPaginatedData(projectMapper.pickProjects(
                userId,
                projectAccess.isSystemAdmin(userId),
                req.getSearchValue() == null ? "" : req.getSearchValue().trim(),
                req.getPagination()));
    }

    /**
     * One row per environment the member may work in, or a single null-environment row for the
     * whole project. Each environment is checked to belong to this project - otherwise the call
     * would be a way to grant access into someone else's.
     */
    private List<ProjectMember> buildAssignments(Long projectId, ProjectMemberReq req) {
        if (req.isAllEnvironments()) {
            return List.of(ProjectMember.builder()
                    .userId(req.getUserId())
                    .projectId(projectId)
                    .build());
        }

        List<Long> environmentIds = req.getEnvironmentIds();
        if (environmentIds == null || environmentIds.isEmpty()) {
            throw new BadRequestException("Choose at least one environment, or assign the whole project.");
        }

        List<ProjectMember> assignments = new ArrayList<>();
        for (Long environmentId : environmentIds.stream().distinct().toList()) {
            Environment environment = EntityLookupUtil.findByIdOrThrow(
                    environmentRepository, environmentId, "Environment");
            if (!environment.getProjectId().equals(projectId)) {
                throw new BadRequestException("That environment does not belong to this project.");
            }
            assignments.add(ProjectMember.builder()
                    .userId(req.getUserId())
                    .projectId(projectId)
                    .environmentId(environmentId)
                    .build());
        }
        return assignments;
    }

    private ProjectRes toRes(Project project) {
        return ProjectRes.builder()
                .id(project.getId())
                .code(project.getCode())
                .name(project.getName())
                .description(project.getDescription())
                .status(project.getStatus().name())
                .batchSize(project.getBatchSize())
                .stopOnError(project.isStopOnError())
                .isActive(project.isActive())
                .memberCount(projectMapper.countMembers(project.getId()))
                .environmentCount(environmentRepository.countByProject(project.getId()))
                .build();
    }

    private void assertCodeAvailable(String code) {
        projectRepository.findByCode(code).ifPresent(existing -> {
            throw new ResourceAlreadyExistsException("A project with this code already exists.");
        });
    }

    private void assertNameAvailable(String name, Long currentId) {
        projectRepository.findByName(name).ifPresent(existing -> {
            if (!existing.getId().equals(currentId)) {
                throw new ResourceAlreadyExistsException("A project with this name already exists.");
            }
        });
    }

    /** A typo'd status would silently return an empty page rather than an error. */
    private void assertKnownStatus(String status) {
        if (status.isEmpty()) {
            return;
        }
        try {
            ProjectStatus.valueOf(status);
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("Unknown project status '" + status + "'.");
        }
    }
}
