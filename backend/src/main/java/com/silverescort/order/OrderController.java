package com.silverescort.order;

import com.silverescort.auth.SecurityUtils;
import com.silverescort.common.ApiResponse;
import com.silverescort.common.PageResponse;
import com.silverescort.domain.enums.OrderStatus;
import com.silverescort.order.dto.ArbitrateOrderRequest;
import com.silverescort.order.dto.CancelOrderRequest;
import com.silverescort.order.dto.CreateOrderRequest;
import com.silverescort.order.dto.DisputeOrderRequest;
import com.silverescort.order.dto.IncrementalMilestonesResponse;
import com.silverescort.order.dto.MilestoneResponse;
import com.silverescort.order.dto.OrderDetailResponse;
import com.silverescort.order.dto.OrderHallItemResponse;
import com.silverescort.order.dto.OrderSummaryResponse;
import com.silverescort.order.dto.RateOrderRequest;
import com.silverescort.order.dto.RecordMilestoneRequest;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/v1")
public class OrderController {

    private final OrderService orderService;
    private final OrderProgressSseService orderProgressSseService;

    public OrderController(OrderService orderService, OrderProgressSseService orderProgressSseService) {
        this.orderService = orderService;
        this.orderProgressSseService = orderProgressSseService;
    }

    @PostMapping("/orders")
    public ApiResponse<OrderDetailResponse> createOrder(
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody CreateOrderRequest request
    ) {
        return ApiResponse.ok(orderService.createOrder(SecurityUtils.currentUser(), request, idempotencyKey));
    }

    @GetMapping("/orders/hall")
    public ApiResponse<PageResponse<OrderHallItemResponse>> listOrderHall(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size
    ) {
        return ApiResponse.ok(orderService.listOrderHall(SecurityUtils.currentUser(), page, size));
    }

    @PostMapping("/orders/{orderId}/grab")
    public ApiResponse<OrderDetailResponse> grabOrder(@PathVariable Long orderId) {
        return ApiResponse.ok(orderService.grabOrder(orderId, SecurityUtils.currentUser()));
    }

    @GetMapping("/orders")
    public ApiResponse<PageResponse<OrderSummaryResponse>> listOrders(
            @RequestParam(required = false) OrderStatus status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size
    ) {
        return ApiResponse.ok(orderService.listOrders(SecurityUtils.currentUser(), status, page, size));
    }

    @GetMapping("/orders/{orderId}")
    public ApiResponse<OrderDetailResponse> getOrderDetail(@PathVariable Long orderId) {
        return ApiResponse.ok(orderService.getOrderDetail(orderId, SecurityUtils.currentUser()));
    }

    @PostMapping("/orders/{orderId}/milestones")
    public ApiResponse<MilestoneResponse> recordMilestone(
            @PathVariable Long orderId,
            @Valid @RequestBody RecordMilestoneRequest request
    ) {
        return ApiResponse.ok(orderService.recordMilestone(orderId, SecurityUtils.currentUser(), request));
    }

    @GetMapping("/orders/{orderId}/milestones/incremental")
    public ApiResponse<IncrementalMilestonesResponse> listIncrementalMilestones(
            @PathVariable Long orderId,
            @RequestParam(defaultValue = "0") Long afterId
    ) {
        return ApiResponse.ok(orderService.listIncrementalMilestones(orderId, afterId, SecurityUtils.currentUser()));
    }

    @GetMapping(value = "/orders/{orderId}/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamOrderProgress(@PathVariable Long orderId) {
        OrderDetailResponse snapshot = orderService.getOrderDetail(orderId, SecurityUtils.currentUser());
        return orderProgressSseService.subscribe(orderId, snapshot);
    }

    @PostMapping("/orders/{orderId}/complete")
    public ApiResponse<OrderDetailResponse> completeOrder(@PathVariable Long orderId) {
        return ApiResponse.ok(orderService.completeOrder(orderId, SecurityUtils.currentUser()));
    }

    @PostMapping("/orders/{orderId}/cancel")
    public ApiResponse<OrderDetailResponse> cancelOrder(
            @PathVariable Long orderId,
            @Valid @RequestBody(required = false) CancelOrderRequest request
    ) {
        return ApiResponse.ok(orderService.cancelOrder(orderId, SecurityUtils.currentUser(), request));
    }

    @PostMapping("/orders/{orderId}/rate")
    public ApiResponse<OrderDetailResponse> rateOrder(
            @PathVariable Long orderId,
            @Valid @RequestBody RateOrderRequest request
    ) {
        return ApiResponse.ok(orderService.rateOrder(orderId, SecurityUtils.currentUser(), request));
    }

    @PostMapping("/orders/{orderId}/dispute")
    public ApiResponse<OrderDetailResponse> disputeOrder(
            @PathVariable Long orderId,
            @Valid @RequestBody DisputeOrderRequest request
    ) {
        return ApiResponse.ok(orderService.disputeOrder(orderId, SecurityUtils.currentUser(), request));
    }

    @PostMapping("/admin/orders/{orderId}/arbitrate")
    public ApiResponse<OrderDetailResponse> arbitrateOrder(
            @PathVariable Long orderId,
            @Valid @RequestBody ArbitrateOrderRequest request
    ) {
        return ApiResponse.ok(orderService.arbitrateOrder(orderId, SecurityUtils.currentUser(), request));
    }
}
