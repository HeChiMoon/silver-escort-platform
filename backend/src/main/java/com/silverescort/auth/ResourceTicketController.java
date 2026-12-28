package com.silverescort.auth;

import com.silverescort.auth.dto.*;
import com.silverescort.common.ApiResponse;
import org.springframework.web.bind.annotation.*;
import jakarta.validation.Valid;

@RestController
public class ResourceTicketController {
    private final ResourceTicketService tickets;
    public ResourceTicketController(ResourceTicketService tickets) { this.tickets = tickets; }
    @PostMapping("/api/v1/auth/resource-tickets")
    public ApiResponse<ResourceTicketResponse> issue(@Valid @RequestBody ResourceTicketRequest request) {
        return ApiResponse.ok(tickets.issue(request, SecurityUtils.currentUser()));
    }
}
