package com.silverescort.profile;

import com.silverescort.auth.SecurityUtils;
import com.silverescort.common.ApiResponse;
import com.silverescort.profile.dto.ElderProfileRequest;
import com.silverescort.profile.dto.ElderProfileResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/elders")
public class ElderProfileController {

    private final ElderProfileService elderProfileService;

    public ElderProfileController(ElderProfileService elderProfileService) {
        this.elderProfileService = elderProfileService;
    }

    @PostMapping
    public ApiResponse<ElderProfileResponse> create(@Valid @RequestBody ElderProfileRequest request) {
        return ApiResponse.ok(elderProfileService.create(SecurityUtils.currentUser(), request));
    }

    @GetMapping
    public ApiResponse<List<ElderProfileResponse>> list() {
        return ApiResponse.ok(elderProfileService.list(SecurityUtils.currentUser()));
    }

    @GetMapping("/{elderId}")
    public ApiResponse<ElderProfileResponse> getById(@PathVariable Long elderId) {
        return ApiResponse.ok(elderProfileService.getById(SecurityUtils.currentUser(), elderId));
    }

    @PutMapping("/{elderId}")
    public ApiResponse<ElderProfileResponse> update(
            @PathVariable Long elderId,
            @Valid @RequestBody ElderProfileRequest request
    ) {
        return ApiResponse.ok(elderProfileService.update(SecurityUtils.currentUser(), elderId, request));
    }

    @DeleteMapping("/{elderId}")
    public ApiResponse<Void> delete(@PathVariable Long elderId) {
        elderProfileService.delete(SecurityUtils.currentUser(), elderId);
        return ApiResponse.ok();
    }
}
