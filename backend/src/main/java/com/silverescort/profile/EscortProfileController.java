package com.silverescort.profile;

import com.silverescort.auth.SecurityUtils;
import com.silverescort.common.ApiResponse;
import com.silverescort.common.PageResponse;
import com.silverescort.domain.enums.EscortAuditStatus;
import com.silverescort.profile.dto.EscortAuditRequest;
import com.silverescort.profile.dto.EscortProfileResponse;
import com.silverescort.profile.dto.EscortProfileSubmitRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class EscortProfileController {

    private final EscortProfileService escortProfileService;

    public EscortProfileController(EscortProfileService escortProfileService) {
        this.escortProfileService = escortProfileService;
    }

    @PostMapping("/api/v1/escorts/profile")
    public ApiResponse<EscortProfileResponse> submitOwnProfile(@Valid @RequestBody EscortProfileSubmitRequest request) {
        return ApiResponse.ok(escortProfileService.submitOwnProfile(SecurityUtils.currentUser(), request));
    }

    @GetMapping("/api/v1/escorts/profile/me")
    public ApiResponse<EscortProfileResponse> getMyProfile() {
        return ApiResponse.ok(escortProfileService.getMyProfile(SecurityUtils.currentUser()));
    }

    @GetMapping("/api/v1/admin/escorts")
    public ApiResponse<PageResponse<EscortProfileResponse>> listForAdmin(
            @RequestParam(required = false) EscortAuditStatus auditStatus,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return ApiResponse.ok(escortProfileService.listForAdmin(SecurityUtils.currentUser(), auditStatus, page, size));
    }

    @PostMapping("/api/v1/admin/escorts/{profileId}/audit")
    public ApiResponse<EscortProfileResponse> auditProfile(
            @PathVariable Long profileId,
            @Valid @RequestBody EscortAuditRequest request
    ) {
        return ApiResponse.ok(escortProfileService.auditProfile(SecurityUtils.currentUser(), profileId, request));
    }
}
