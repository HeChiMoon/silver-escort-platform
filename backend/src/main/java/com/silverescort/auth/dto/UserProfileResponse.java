package com.silverescort.auth.dto;

import com.silverescort.domain.enums.EscortAuditStatus;
import com.silverescort.domain.enums.UserRole;

public record UserProfileResponse(
        Long userId,
        String username,
        String displayName,
        String phoneMasked,
        UserRole role,
        boolean enabled,
        EscortAuditStatus escortAuditStatus
) {
}
