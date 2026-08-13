package com.migrator.app.service.account;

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
import com.migrator.app.dto.req.account.ResetPasswordReq;
import com.migrator.app.dto.req.account.UserFilterReq;
import com.migrator.app.dto.req.account.UserReq;
import com.migrator.app.dto.res.account.UserRes;
import com.migrator.app.entity.account.User;
import com.migrator.app.mapper.account.UserMapper;
import com.migrator.app.repo.account.UserRepository;
import com.migrator.app.repo.project.ProjectMemberRepository;
import com.migrator.app.repo.rbac.UserRoleRepository;
import com.migrator.app.service.rbac.PermissionService;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.List;


@Service
@RequiredArgsConstructor
public class UserService {

    private final UserRepository userRepository;
    private final UserRoleRepository userRoleRepository;
    private final ProjectMemberRepository projectMemberRepository;
    private final UserMapper userMapper;
    private final PasswordEncoder passwordEncoder;
    private final PermissionService permissionService;
    private final AuthenticatedUser authenticatedUser;
    private final String className = this.getClass().getName();

    /** Create or update (id null = create). Password is create-only; see {@link #resetPassword}. */
    @Transactional
    public Long saveUser(UserReq req, String urn) {
        LOG.info(urn, className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);

        assertUsernameAvailable(req.getUsername(), req.getId());
        assertEmailAvailable(req.getEmail(), req.getId());

        User user = EntityLookupUtil.findByIdOrNew(userRepository, req.getId(), User::new, "User");

        if (req.getId() == null) {
            if (req.getPassword() == null || req.getPassword().isBlank()) {
                throw new BadRequestException("A password is required when creating a user.");
            }
            user.setUsername(req.getUsername());
            user.setPasswordHash(passwordEncoder.encode(req.getPassword()));
        } else if (!user.getUsername().equals(req.getUsername())) {
            // Usernames appear in audit rows; letting them change would rewrite history by proxy.
            throw new BadRequestException("Username cannot be changed.");
        }

        user.setEmail(req.getEmail());
        return userRepository.save(user).getId();
    }

    public PaginatedRes<UserRes> listUsers(UserFilterReq req, String urn) {
        LOG.info(urn, className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        return PaginatedResHandler.getPaginatedData(
                userMapper.getUsers(req.getSearchValue(), req.getIsActive(), req.getPagination()));
    }

    /** Active users as id/name pairs, for pickers such as project member assignment. */
    public List<DropdownRes> getUserOptions(String urn) {
        LOG.info(urn, className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        return userMapper.getUserOptions();
    }

    /** Inactive users are reachable here so an admin can review or reactivate them. */
    public UserRes getUserById(Long id, String urn) {
        LOG.info(urn, className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        User user = EntityLookupUtil.findInactiveByIdOrThrow(userRepository, id, "User");
        return UserRes.builder()
                .id(user.getId())
                .username(user.getUsername())
                .email(user.getEmail())
                .isActive(user.isActive())
                .build();
    }

    /** Activate / deactivate (Project_Requirement.md §1). */
    @Transactional
    public Long toggleUser(Long id, String urn) {
        LOG.info(urn, className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        assertNotSelf(id, "deactivate your own account");
        User user = EntityLookupUtil.findInactiveByIdOrThrow(userRepository, id, "User");
        user.setActive(!user.isActive());
        userRepository.save(user);
        return user.getId();
    }

    @Transactional
    public Boolean deleteUser(Long id, String urn) {
        LOG.info(urn, className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        assertNotSelf(id, "delete your own account");
        EntityLookupUtil.findInactiveByIdOrThrow(userRepository, id, "User");

        userRoleRepository.deleteAllByUser(id);
        projectMemberRepository.deleteAllByUser(id);
        userRepository.deletePermanentlyById(id);
        permissionService.evictUser(id);
        return true;
    }

    @Transactional
    public Long resetPassword(ResetPasswordReq req, String urn) {
        LOG.info(urn, className, AppUtil.getMethodName(), GlobalAppConstants.REQUEST, null);
        User user = EntityLookupUtil.findInactiveByIdOrThrow(userRepository, req.getUserId(), "User");
        user.setPasswordHash(passwordEncoder.encode(req.getNewPassword()));
        userRepository.save(user);
        return user.getId();
    }

    private void assertUsernameAvailable(String username, Long currentId) {
        userRepository.findAnyByUsername(username).ifPresent(existing -> {
            if (!existing.getId().equals(currentId)) {
                throw new ResourceAlreadyExistsException("This username is already taken.");
            }
        });
    }

    private void assertEmailAvailable(String email, Long currentId) {
        userRepository.findAnyByEmail(email).ifPresent(existing -> {
            if (!existing.getId().equals(currentId)) {
                throw new ResourceAlreadyExistsException("This email is already registered.");
            }
        });
    }

    /** Stops an admin locking themselves out mid-session. */
    private void assertNotSelf(Long targetId, String action) {
        if (targetId.equals(authenticatedUser.getId())) {
            throw new BadRequestException("You cannot " + action + ".");
        }
    }
}
