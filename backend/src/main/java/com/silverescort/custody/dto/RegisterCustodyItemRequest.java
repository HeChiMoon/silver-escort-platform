package com.silverescort.custody.dto;

import com.silverescort.domain.enums.CustodyItemType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record RegisterCustodyItemRequest(
        @NotNull(message = "物件类型不能为空")
        CustodyItemType itemType,
        @NotBlank(message = "物件名称不能为空")
        @Size(max = 128, message = "物件名称不能超过128个字符")
        String itemName,
        @Size(max = 500, message = "物件描述不能超过500个字符")
        String description,
        @Size(max = 512, message = "交接照片URL不能超过512个字符")
        String handoverPhotoUrl,
        @Size(max = 64, message = "交接照片SHA-256长度不合法")
        String handoverPhotoSha256
) {
}
