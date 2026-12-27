package com.silverescort.charge;

import com.silverescort.auth.SecurityUtils;
import com.silverescort.charge.dto.CreateExtraChargeRequest;
import com.silverescort.charge.dto.ExtraChargeResponse;
import com.silverescort.charge.dto.ReviewExtraChargeRequest;
import com.silverescort.common.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/orders/{orderId}/extra-charges")
public class ExtraChargeController {

    private final ExtraChargeService extraChargeService;

    public ExtraChargeController(ExtraChargeService extraChargeService) {
        this.extraChargeService = extraChargeService;
    }

    @PostMapping
    public ApiResponse<ExtraChargeResponse> createCharge(
            @PathVariable Long orderId,
            @Valid @RequestBody CreateExtraChargeRequest request
    ) {
        return ApiResponse.ok(extraChargeService.createCharge(orderId, request, SecurityUtils.currentUser()));
    }

    @GetMapping
    public ApiResponse<List<ExtraChargeResponse>> listCharges(@PathVariable Long orderId) {
        return ApiResponse.ok(extraChargeService.listCharges(orderId, SecurityUtils.currentUser()));
    }

    @PostMapping("/{chargeId}/approve")
    public ApiResponse<ExtraChargeResponse> approveCharge(
            @PathVariable Long orderId,
            @PathVariable Long chargeId,
            @Valid @RequestBody(required = false) ReviewExtraChargeRequest request
    ) {
        return ApiResponse.ok(extraChargeService.approveCharge(orderId, chargeId, request, SecurityUtils.currentUser()));
    }

    @PostMapping("/{chargeId}/reject")
    public ApiResponse<ExtraChargeResponse> rejectCharge(
            @PathVariable Long orderId,
            @PathVariable Long chargeId,
            @Valid @RequestBody(required = false) ReviewExtraChargeRequest request
    ) {
        return ApiResponse.ok(extraChargeService.rejectCharge(orderId, chargeId, request, SecurityUtils.currentUser()));
    }
}
