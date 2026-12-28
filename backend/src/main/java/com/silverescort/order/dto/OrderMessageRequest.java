package com.silverescort.order.dto;

import com.silverescort.domain.enums.OrderMessageType;
import jakarta.validation.constraints.*;

public record OrderMessageRequest(@NotNull OrderMessageType messageType, @NotBlank @Size(max = 500) String content) {}
