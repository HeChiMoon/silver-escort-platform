package com.silverescort.order;

import com.silverescort.auth.SecurityUtils;
import com.silverescort.common.ApiResponse;
import com.silverescort.domain.entity.*;
import com.silverescort.order.dto.*;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/orders/{orderId}")
public class OrderMessageController {
    private final OrderMessageService service;
    public OrderMessageController(OrderMessageService service) { this.service = service; }
    @GetMapping("/messages")
    public ApiResponse<OrderMessageService.MessagePage> messages(@PathVariable Long orderId, @RequestParam(defaultValue = "0") long afterId) {
        return ApiResponse.ok(service.messages(orderId, afterId, SecurityUtils.currentUser()));
    }
    @PostMapping("/messages")
    public ApiResponse<OrderMessageEntity> post(@PathVariable Long orderId, @Valid @RequestBody OrderMessageRequest request) {
        return ApiResponse.ok(service.post(orderId, request, SecurityUtils.currentUser()));
    }
    @GetMapping("/dispute-evidences")
    public ApiResponse<List<OrderDisputeEvidenceEntity>> evidence(@PathVariable Long orderId) {
        return ApiResponse.ok(service.evidence(orderId, SecurityUtils.currentUser()));
    }
    @PostMapping("/dispute-evidences")
    public ApiResponse<OrderDisputeEvidenceEntity> add(@PathVariable Long orderId, @Valid @RequestBody DisputeEvidenceUpload request) {
        return ApiResponse.ok(service.addEvidence(orderId, request, SecurityUtils.currentUser()));
    }
}
