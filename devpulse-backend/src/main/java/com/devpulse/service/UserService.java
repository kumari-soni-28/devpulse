package com.devpulse.service;

import com.devpulse.dto.request.ChangePasswordRequest;
import com.devpulse.dto.request.UpdateAdminUserRoleRequest;
import com.devpulse.dto.request.UpdateProfileRequest;
import com.devpulse.dto.request.UpdateUserRolesRequest;
import com.devpulse.dto.response.PagedResponse;
import com.devpulse.dto.response.UserResponse;
import com.devpulse.entity.Role;
import com.devpulse.entity.User;
import com.devpulse.entity.enums.RoleName;
import com.devpulse.entity.enums.SecurityEventType;
import com.devpulse.entity.enums.SecuritySeverity;
import com.devpulse.exception.BadRequestException;
import com.devpulse.exception.DuplicateResourceException;
import com.devpulse.exception.ResourceNotFoundException;
import com.devpulse.mapper.UserMapper;
import com.devpulse.repository.RoleRepository;
import com.devpulse.repository.UserRepository;
import com.devpulse.security.SecurityUtils;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Service
public class UserService {

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final PasswordEncoder passwordEncoder;
    private final UserMapper userMapper;
    private final ActivityLogService activityLogService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private SecurityMonitoringService securityMonitoringService;

    public UserService(
            UserRepository userRepository,
            RoleRepository roleRepository,
            PasswordEncoder passwordEncoder,
            UserMapper userMapper,
            ActivityLogService activityLogService
    ) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.passwordEncoder = passwordEncoder;
        this.userMapper = userMapper;
        this.activityLogService = activityLogService;
    }

    @Transactional(readOnly = true)
    public UserResponse getCurrentProfile() {
        User currentUser = findUserOrThrow(SecurityUtils.getCurrentUserId());
        return userMapper.toResponse(currentUser);
    }

    @Transactional
    public UserResponse updateCurrentProfile(UpdateProfileRequest request) {
        User user = findUserOrThrow(SecurityUtils.getCurrentUserId());

        String normalizedGithub = StringUtils.hasText(request.githubUsername()) ? request.githubUsername().trim() : null;
        if (normalizedGithub != null && !normalizedGithub.equalsIgnoreCase(user.getGithubUsername())
                && userRepository.existsByGithubUsernameIgnoreCase(normalizedGithub)) {
            throw new DuplicateResourceException("GitHub username '" + normalizedGithub + "' is already linked to another user");
        }

        user.setFullName(request.fullName().trim());
        user.setJobTitle(StringUtils.hasText(request.jobTitle()) ? request.jobTitle().trim() : null);
        user.setGithubUsername(normalizedGithub);
        user.setAvatarUrl(StringUtils.hasText(request.avatarUrl()) ? request.avatarUrl().trim() : null);
        user.setBio(StringUtils.hasText(request.bio()) ? request.bio().trim() : null);

        User updated = userRepository.save(user);
        activityLogService.record(null, updated, "USER", updated.getId(), "PROFILE_UPDATED",
            "User updated profile: " + updated.getUsername(), null);
        return userMapper.toResponse(updated);
    }

    @Transactional
    public void changePassword(ChangePasswordRequest request) {
        User user = findUserOrThrow(SecurityUtils.getCurrentUserId());
        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new BadRequestException("Current password is incorrect");
        }
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        userRepository.save(user);
        activityLogService.record(null, user, "USER", user.getId(), "PASSWORD_CHANGED",
            "Updated account password for " + user.getUsername(), null);
        if (securityMonitoringService != null) {
            securityMonitoringService.recordAdminOrConfigEvent(
                SecurityEventType.PASSWORD_CHANGED,
                SecuritySeverity.MEDIUM,
                user.getId(),
                user.getUsername(),
                "user:" + user.getId(),
                "User @" + user.getUsername() + " changed account password",
                null
            );
        }
    }

    @Transactional(readOnly = true)
    public UserResponse getUserById(Long id) {
        return userMapper.toResponse(findUserOrThrow(id));
    }

    @Transactional(readOnly = true)
    public PagedResponse<UserResponse> searchUsers(String search, RoleName role, Boolean active, Pageable pageable) {
        Specification<User> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (StringUtils.hasText(search)) {
                String pattern = "%" + search.trim().toLowerCase() + "%";
                predicates.add(cb.or(
                    cb.like(cb.lower(root.get("username")), pattern),
                    cb.like(cb.lower(root.get("email")), pattern),
                    cb.like(cb.lower(root.get("fullName")), pattern)
                ));
            }
            if (role != null) {
                Join<User, Role> rolesJoin = root.join("roles");
                predicates.add(cb.equal(rolesJoin.get("name"), role));
                query.distinct(true);
            }
            if (active != null) {
                predicates.add(cb.equal(root.get("active"), active));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };

        Page<User> page = userRepository.findAll(spec, pageable);
        return PagedResponse.from(page, userMapper::toResponse);
    }

    @Transactional
    public UserResponse updateUserRoles(Long userId, UpdateUserRolesRequest request) {
        if (request.roles() == null || request.roles().isEmpty()) {
            throw new BadRequestException("At least one role must be specified");
        }
        User targetUser = findUserOrThrow(userId);
        Long currentUserId = SecurityUtils.getCurrentUserId();
        if (currentUserId.equals(userId) && !request.roles().contains(RoleName.ADMIN)) {
            throw new BadRequestException("Administrators cannot remove their own ADMIN role");
        }
        Set<String> previousRoleNames = targetUser.getRoles().stream()
            .map(r -> r.getName().name())
            .collect(java.util.stream.Collectors.toSet());
        Set<Role> resolvedRoles = new HashSet<>();
        for (RoleName roleName : request.roles()) {
            Role role = roleRepository.findByName(roleName)
                .orElseThrow(() -> new ResourceNotFoundException("Role not found: " + roleName));
            resolvedRoles.add(role);
        }
        targetUser.setRoles(resolvedRoles);
        User updated = userRepository.save(targetUser);

        User actor = findUserOrThrow(currentUserId);
        activityLogService.record(null, actor, "USER", updated.getId(), "ROLES_UPDATED",
            "Updated roles for user " + updated.getUsername() + " from " + previousRoleNames + " to " + request.roles(),
            "{\"targetUserId\":" + updated.getId() + ",\"targetUsername\":\"" + updated.getUsername() + "\"}");
        if (securityMonitoringService != null) {
            securityMonitoringService.recordAdminOrConfigEvent(
                SecurityEventType.ROLE_CHANGED,
                SecuritySeverity.HIGH,
                actor.getId(),
                actor.getUsername(),
                "user:" + updated.getId(),
                "Updated roles for @" + updated.getUsername() + " from " + previousRoleNames + " to " + request.roles(),
                "{\"targetUserId\":" + updated.getId() + ",\"targetUsername\":\"" + updated.getUsername() + "\"}"
            );
        }
        return userMapper.toResponse(updated);
    }

    @Transactional
    public UserResponse updateUserRole(Long userId, UpdateAdminUserRoleRequest request) {
        Set<RoleName> resolved = request.resolveRoles();
        if (resolved.isEmpty()) {
            throw new BadRequestException("At least one valid role is required");
        }
        return updateUserRoles(userId, new UpdateUserRolesRequest(resolved));
    }

    @Transactional
    public UserResponse updateUserStatus(Long userId, boolean active) {
        User targetUser = findUserOrThrow(userId);
        Long currentUserId = SecurityUtils.getCurrentUserId();
        if (currentUserId.equals(userId) && !active) {
            throw new BadRequestException("You cannot deactivate your own active administrator account");
        }
        targetUser.setActive(active);
        User updated = userRepository.save(targetUser);

        User actor = findUserOrThrow(currentUserId);
        String action = active ? "USER_ACTIVATED" : "USER_DEACTIVATED";
        String verb = active ? "Activated" : "Deactivated";
        activityLogService.record(null, actor, "USER", updated.getId(), action,
            verb + " user account " + updated.getUsername(),
            "{\"targetUserId\":" + updated.getId() + ",\"active\":" + active + "}");
        if (securityMonitoringService != null) {
            securityMonitoringService.recordAdminOrConfigEvent(
                SecurityEventType.USER_STATUS_CHANGED,
                SecuritySeverity.HIGH,
                actor.getId(),
                actor.getUsername(),
                "user:" + updated.getId(),
                verb + " user account @" + updated.getUsername(),
                "{\"targetUserId\":" + updated.getId() + ",\"active\":" + active + "}"
            );
        }
        return userMapper.toResponse(updated);
    }

    public User findUserOrThrow(Long id) {
        return userRepository.findById(id)
            .orElseThrow(() -> new ResourceNotFoundException("User not found with id: " + id));
    }
}
