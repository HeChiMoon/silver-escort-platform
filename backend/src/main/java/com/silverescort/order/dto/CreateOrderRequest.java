package com.silverescort.order.dto;

import com.silverescort.domain.enums.PackageType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

public record CreateOrderRequest(
        @NotNull(message = "老人档案 ID 不能为空")
        Long elderId,
        @NotBlank(message = "就诊医院不能为空")
        @Size(max = 128, message = "就诊医院名称不能超过 128 个字符")
        String hospitalName,
        @Size(max = 128, message = "院区名称不能超过 128 个字符")
        String hospitalCampus,
        @NotBlank(message = "就诊科室不能为空")
        @Size(max = 128, message = "就诊科室名称不能超过 128 个字符")
        String departmentName,
        @NotNull(message = "套餐类型不能为空")
        PackageType packageType,
        @NotNull(message = "预约就诊时间不能为空")
        LocalDateTime appointmentTime,
        @Size(max = 500, message = "服务备注不能超过 500 个字符")
        String serviceNote
) {
}
