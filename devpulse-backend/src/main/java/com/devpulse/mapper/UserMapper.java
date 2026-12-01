package com.devpulse.mapper;

import com.devpulse.dto.response.UserResponse;
import com.devpulse.entity.Role;
import com.devpulse.entity.User;
import com.devpulse.entity.enums.RoleName;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.stream.Collectors;

@Component
public class UserMapper {

    public UserResponse toResponse(User user) {
        Set<RoleName> roleNames = user.getRoles().stream()
            .map(Role::getName)
            .collect(Collectors.toSet());

        return new UserResponse(
            user.getId(),
            user.getUsername(),
            user.getEmail(),
            user.getFullName(),
            user.getJobTitle(),
            user.getGithubUsername(),
            user.getAvatarUrl(),
            user.getBio(),
            user.isActive(),
            roleNames,
            user.getCreatedAt(),
            user.getUpdatedAt()
        );
    }
}
