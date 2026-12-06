package com.devpulse.controller;

import com.devpulse.dto.request.UpdateAdminUserRoleRequest;
import com.devpulse.dto.request.UpdateUserStatusRequest;
import com.devpulse.dto.response.PagedResponse;
import com.devpulse.dto.response.TeamMemberSummaryResponse;
import com.devpulse.dto.response.UserResponse;
import com.devpulse.entity.enums.RoleName;
import com.devpulse.service.TeamService;
import com.devpulse.service.UserService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/users")
@PreAuthorize("hasRole('ADMIN')")
public class AdminUserController {

    private final UserService userService;
    private final TeamService teamService;

    public AdminUserController(UserService userService, TeamService teamService) {
        this.userService = userService;
        this.teamService = teamService;
    }

    @GetMapping
    public ResponseEntity<PagedResponse<TeamMemberSummaryResponse>> listUsers(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) RoleName role,
            @RequestParam(required = false) Boolean active,
            @RequestParam(required = false) Long projectId,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return ResponseEntity.ok(teamService.getTeamMembers(search, role, active, projectId, false, pageable));
    }

    @PutMapping("/{id}/role")
    public ResponseEntity<UserResponse> updateUserRole(
            @PathVariable Long id,
            @Valid @RequestBody UpdateAdminUserRoleRequest request
    ) {
        return ResponseEntity.ok(userService.updateUserRole(id, request));
    }

    @PatchMapping("/{id}/status")
    public ResponseEntity<UserResponse> updateUserStatus(
            @PathVariable Long id,
            @Valid @RequestBody UpdateUserStatusRequest request
    ) {
        return ResponseEntity.ok(userService.updateUserStatus(id, Boolean.TRUE.equals(request.active())));
    }
}
