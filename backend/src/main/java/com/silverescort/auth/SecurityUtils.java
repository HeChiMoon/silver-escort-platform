package com.silverescort.auth;

import com.silverescort.common.BizException;
import com.silverescort.common.ErrorCode;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Optional;

public final class SecurityUtils {

    private SecurityUtils() {
    }

    public static AuthUser currentUser() {
        return currentUserOptional().orElseThrow(() -> new BizException(ErrorCode.UNAUTHORIZED));
    }

    public static Optional<AuthUser> currentUserOptional() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            return Optional.empty();
        }
        Object principal = authentication.getPrincipal();
        if (principal instanceof AuthUser authUser) {
            return Optional.of(authUser);
        }
        return Optional.empty();
    }
}
