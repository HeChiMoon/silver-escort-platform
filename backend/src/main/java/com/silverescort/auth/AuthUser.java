package com.silverescort.auth;

import com.silverescort.domain.enums.UserRole;

public record AuthUser(
        Long userId,
        String username,
        String displayName,
        UserRole role,
        boolean enabled
) {
}
