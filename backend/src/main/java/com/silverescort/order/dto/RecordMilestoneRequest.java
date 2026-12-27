package com.silverescort.order.dto;

import com.silverescort.domain.enums.MilestoneType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

public record RecordMilestoneRequest(
        @NotNull(message = "履约节点类型不能为空")
        MilestoneType milestoneType,
        @Size(max = 512, message = "照片地址长度不能超过 512 个字符")
        String photoUrl,
        @Size(max = 64, message = "照片 SHA-256 长度不能超过 64 个字符")
        String photoSha256,
        @Size(max = 500, message = "节点备注不能超过 500 个字符")
        String remark,
        LocalDateTime occurredAt
) {
}
