package com.devpulse.dto.request;

import com.devpulse.entity.enums.RoleName;
import jakarta.validation.constraints.NotEmpty;

import java.util.Set;

public record UpdateUserRolesRequest(
    @NotEmpty(message = "At least one role must be specified")
    Set<RoleName> roles
) {
}
