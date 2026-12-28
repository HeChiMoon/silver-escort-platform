package com.silverescort.auth.dto;

import com.silverescort.domain.enums.ResourceTicketType;

public record ResourceTicketResponse(String ticket, ResourceTicketType resourceType, String resourceId, long expiresInSeconds) {}
