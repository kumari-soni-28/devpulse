package com.devpulse.service;

import com.devpulse.dto.request.ChangePasswordRequest;
import com.devpulse.dto.request.UpdateProfileRequest;
import com.devpulse.dto.request.UpdateUserRolesRequest;
import com.devpulse.dto.response.UserResponse;
import com.devpulse.entity.Role;
import com.devpulse.entity.User;
import com.devpulse.entity.enums.RoleName;
import com.devpulse.exception.BadRequestException;
import com.devpulse.exception.DuplicateResourceException;
import com.devpulse.exception.ResourceNotFoundException;
import com.devpulse.mapper.UserMapper;
import com.devpulse.repository.RoleRepository;
import com.devpulse.repository.UserRepository;
import com.devpulse.security.CustomUserDetails;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    private UserRepository userRepository;
    @Mock
    private RoleRepository roleRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private ActivityLogService activityLogService;

    private UserService userService;
    private User currentUser;

    @BeforeEach
    void setUp() {
        userService = new UserService(userRepository, roleRepository, passwordEncoder, new UserMapper(), activityLogService);

        Role adminRole = new Role(RoleName.ADMIN, "Admin");
        adminRole.setId(1L);

        currentUser = new User();
        currentUser.setId(1L);
        currentUser.setUsername("admin.user");
        currentUser.setEmail("admin@devpulse.io");
        currentUser.setFullName("Admin User");
        currentUser.setPasswordHash("hashed");
        currentUser.setGithubUsername("admin-gh");
        currentUser.setActive(true);
        currentUser.setRoles(Set.of(adminRole));

        CustomUserDetails principal = new CustomUserDetails(currentUser);
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities())
        );
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void getCurrentProfile_ShouldReturnCurrentUser() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(currentUser));

        UserResponse response = userService.getCurrentProfile();

        assertEquals("admin.user", response.username());
        assertEquals("admin@devpulse.io", response.email());
    }

    @Test
    void updateCurrentProfile_ShouldUpdateFields_WhenValid() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(currentUser));
        when(userRepository.existsByGithubUsernameIgnoreCase("new-gh")).thenReturn(false);
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        UpdateProfileRequest request = new UpdateProfileRequest(
            "Updated Admin", "Principal Architect", "new-gh", "https://example.com/a.png", "Building DevPulse"
        );

        UserResponse updated = userService.updateCurrentProfile(request);

        assertEquals("Updated Admin", updated.fullName());
        assertEquals("Principal Architect", updated.jobTitle());
        assertEquals("new-gh", updated.githubUsername());
    }

    @Test
    void updateCurrentProfile_ShouldThrowDuplicateResource_WhenGithubUsernameTaken() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(currentUser));
        when(userRepository.existsByGithubUsernameIgnoreCase("taken-gh")).thenReturn(true);

        UpdateProfileRequest request = new UpdateProfileRequest(
            "Updated Admin", "Engineer", "taken-gh", null, null
        );

        assertThrows(DuplicateResourceException.class, () -> userService.updateCurrentProfile(request));
    }

    @Test
    void changePassword_ShouldVerifyCurrentAndEncodeNew() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(currentUser));
        when(passwordEncoder.matches("oldPass", "hashed")).thenReturn(true);
        when(passwordEncoder.encode("NewStrongPass1!")).thenReturn("$2a$12$newHash");

        userService.changePassword(new ChangePasswordRequest("oldPass", "NewStrongPass1!"));

        assertEquals("$2a$12$newHash", currentUser.getPasswordHash());
        verify(userRepository).save(currentUser);
    }

    @Test
    void changePassword_ShouldRejectWrongCurrentPassword() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(currentUser));
        when(passwordEncoder.matches("wrong", "hashed")).thenReturn(false);

        assertThrows(BadRequestException.class,
            () -> userService.changePassword(new ChangePasswordRequest("wrong", "NewStrongPass1!")));
    }

    @Test
    void updateUserRoles_ShouldAssignRequestedRoles() {
        User developer = new User();
        developer.setId(2L);
        developer.setUsername("dev.user");
        developer.setEmail("dev@devpulse.io");
        developer.setFullName("Dev User");

        Role pmRole = new Role(RoleName.PROJECT_MANAGER, "PM");
        pmRole.setId(2L);

        when(userRepository.findById(2L)).thenReturn(Optional.of(developer));
        when(userRepository.findById(1L)).thenReturn(Optional.of(currentUser));
        when(roleRepository.findByName(RoleName.PROJECT_MANAGER)).thenReturn(Optional.of(pmRole));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        UserResponse response = userService.updateUserRoles(2L, new UpdateUserRolesRequest(Set.of(RoleName.PROJECT_MANAGER)));

        assertTrue(response.roles().contains(RoleName.PROJECT_MANAGER));
    }

    @Test
    void getUserById_ShouldThrowNotFound_WhenMissing() {
        when(userRepository.findById(999L)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> userService.getUserById(999L));
    }

    @Test
    void updateUserStatus_ShouldToggleActiveAndBlockSelfDeactivation() {
        User target = new User();
        target.setId(2L);
        target.setUsername("dev.user");
        target.setEmail("dev@devpulse.io");
        target.setFullName("Dev User");
        target.setActive(true);

        when(userRepository.findById(2L)).thenReturn(Optional.of(target));
        when(userRepository.findById(1L)).thenReturn(Optional.of(currentUser));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        UserResponse deactivated = userService.updateUserStatus(2L, false);
        assertFalse(deactivated.active());
        verify(activityLogService).record(isNull(), eq(currentUser), eq("USER"), eq(2L),
            eq("USER_DEACTIVATED"), contains("Deactivated user account"), anyString());

        assertThrows(BadRequestException.class, () -> userService.updateUserStatus(1L, false));
    }

    @Test
    void updateUserRoles_ShouldBlockRemovingOwnAdminRole() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(currentUser));

        assertThrows(BadRequestException.class,
            () -> userService.updateUserRoles(1L, new UpdateUserRolesRequest(Set.of(RoleName.DEVELOPER))));
    }
}
