package com.silverescort.profile.dto;

import java.time.LocalDateTime;

public record ElderProfileResponse(
        Long id,
        Long familyUserId,
        String name,
        Integer age,
        String phone,
        String phoneMasked,
        String emergencyContactName,
        String emergencyContactPhone,
        String careTags,
        String mobilityNote,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
}
