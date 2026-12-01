-- =============================================================================
-- DevPulse Platform - Seed Default Security Roles (V2)
-- =============================================================================

INSERT INTO roles (name, description)
SELECT 'ADMIN', 'Platform administrator with full system access'
WHERE NOT EXISTS (SELECT 1 FROM roles WHERE name = 'ADMIN');

INSERT INTO roles (name, description)
SELECT 'PROJECT_MANAGER', 'Manages projects, repositories, issues, tasks, and team members'
WHERE NOT EXISTS (SELECT 1 FROM roles WHERE name = 'PROJECT_MANAGER');

INSERT INTO roles (name, description)
SELECT 'DEVELOPER', 'Contributes to repositories, resolves issues, and completes tasks'
WHERE NOT EXISTS (SELECT 1 FROM roles WHERE name = 'DEVELOPER');
