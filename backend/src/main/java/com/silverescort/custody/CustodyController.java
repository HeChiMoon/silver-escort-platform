package com.silverescort.custody;

import com.silverescort.auth.SecurityUtils;
import com.silverescort.common.ApiResponse;
import com.silverescort.custody.dto.ConfirmHandoverRequest;
import com.silverescort.custody.dto.ConfirmReturnRequest;
import com.silverescort.custody.dto.CustodyChainLogResponse;
import com.silverescort.custody.dto.CustodyChainVerifyResponse;
import com.silverescort.custody.dto.CustodyItemResponse;
import com.silverescort.custody.dto.RegisterCustodyItemRequest;
import com.silverescort.custody.dto.RequestReturnRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/orders/{orderId}")
public class CustodyController {

    private final CustodyService custodyService;

    public CustodyController(CustodyService custodyService) {
        this.custodyService = custodyService;
    }

    @PostMapping("/custody-items")
    public ApiResponse<CustodyItemResponse> registerItem(
            @PathVariable Long orderId,
            @Valid @RequestBody RegisterCustodyItemRequest request
    ) {
        return ApiResponse.ok(custodyService.registerItem(orderId, request, SecurityUtils.currentUser()));
    }

    @GetMapping("/custody-items")
    public ApiResponse<List<CustodyItemResponse>> listItems(@PathVariable Long orderId) {
        return ApiResponse.ok(custodyService.listItems(orderId, SecurityUtils.currentUser()));
    }

    @PostMapping("/custody-items/{itemId}/reissue-handover-code")
    public ApiResponse<CustodyItemResponse> reissueHandoverCode(
            @PathVariable Long orderId,
            @PathVariable Long itemId
    ) {
        return ApiResponse.ok(custodyService.reissueHandoverCode(orderId, itemId, SecurityUtils.currentUser()));
    }

    @PostMapping("/custody-items/{itemId}/confirm-handover")
    public ApiResponse<CustodyItemResponse> confirmHandover(
            @PathVariable Long orderId,
            @PathVariable Long itemId,
            @Valid @RequestBody ConfirmHandoverRequest request
    ) {
        return ApiResponse.ok(custodyService.confirmHandover(orderId, itemId, request, SecurityUtils.currentUser()));
    }

    @PostMapping("/custody-items/{itemId}/request-return")
    public ApiResponse<CustodyItemResponse> requestReturn(
            @PathVariable Long orderId,
            @PathVariable Long itemId,
            @Valid @RequestBody(required = false) RequestReturnRequest request
    ) {
        return ApiResponse.ok(custodyService.requestReturn(orderId, itemId, request, SecurityUtils.currentUser()));
    }

    @PostMapping("/custody-items/{itemId}/confirm-return")
    public ApiResponse<CustodyItemResponse> confirmReturn(
            @PathVariable Long orderId,
            @PathVariable Long itemId,
            @Valid @RequestBody ConfirmReturnRequest request
    ) {
        return ApiResponse.ok(custodyService.confirmReturn(orderId, itemId, request, SecurityUtils.currentUser()));
    }

    @GetMapping("/custody-chain")
    public ApiResponse<List<CustodyChainLogResponse>> listChain(@PathVariable Long orderId) {
        return ApiResponse.ok(custodyService.listChain(orderId, SecurityUtils.currentUser()));
    }

    @GetMapping("/custody-chain/verify")
    public ApiResponse<CustodyChainVerifyResponse> verifyChain(@PathVariable Long orderId) {
        return ApiResponse.ok(custodyService.verifyChain(orderId, SecurityUtils.currentUser()));
    }
}
