package com.devpulse.dto.request;

import com.devpulse.entity.enums.RoleName;

import java.util.Set;

public record UpdateAdminUserRoleRequest(
    RoleName role,
    Set<RoleName> roles
) {
    public Set<RoleName> resolveRoles() {
        if (roles != null && !roles.isEmpty()) {
            return roles;
        }
        if (role != null) {
            return Set.of(role);
        }
        return Set.of();
    }
}
