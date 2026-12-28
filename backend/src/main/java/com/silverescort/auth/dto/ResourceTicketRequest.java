package com.silverescort.auth.dto;

import com.silverescort.domain.enums.ResourceTicketType;

public record ResourceTicketRequest(@jakarta.validation.constraints.NotNull ResourceTicketType resourceType, @jakarta.validation.constraints.NotBlank String resourceId) {}
