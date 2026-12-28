package com.silverescort.auth;

import com.silverescort.auth.dto.AuthTokenResponse;
import com.silverescort.auth.dto.LoginRequest;
import com.silverescort.auth.dto.RegisterRequest;
import com.silverescort.auth.dto.UserProfileResponse;
import com.silverescort.auth.dto.WeChatLoginRequest;
import com.silverescort.common.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/register")
    public ApiResponse<AuthTokenResponse> register(@Valid @RequestBody RegisterRequest request) {
        return ApiResponse.ok(authService.register(request));
    }

    @PostMapping("/login")
    public ApiResponse<AuthTokenResponse> login(@Valid @RequestBody LoginRequest request, jakarta.servlet.http.HttpServletRequest http) {
        return ApiResponse.ok(authService.login(request, http.getRemoteAddr()));
    }

    @PostMapping("/wechat-login")
    public ApiResponse<AuthTokenResponse> wechatLogin(@Valid @RequestBody WeChatLoginRequest request) {
        return ApiResponse.ok(authService.wechatLogin(request));
    }

    @GetMapping("/me")
    public ApiResponse<UserProfileResponse> me() {
        return ApiResponse.ok(authService.currentProfile(SecurityUtils.currentUser()));
    }
}
