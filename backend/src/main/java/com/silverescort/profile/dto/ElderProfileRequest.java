package com.silverescort.profile.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ElderProfileRequest(
        @NotBlank(message = "老人姓名不能为空")
        @Size(max = 64, message = "老人姓名不能超过 64 个字符")
        String name,

        @NotNull(message = "年龄不能为空")
        @Min(value = 1, message = "年龄需在 1 到 130 之间")
        @Max(value = 130, message = "年龄需在 1 到 130 之间")
        Integer age,

        @NotBlank(message = "联系电话不能为空")
        @Size(max = 32, message = "联系电话不能超过 32 个字符")
        String phone,

        @NotBlank(message = "紧急联系人姓名不能为空")
        @Size(max = 64, message = "紧急联系人姓名不能超过 64 个字符")
        String emergencyContactName,

        @NotBlank(message = "紧急联系人电话不能为空")
        @Size(max = 32, message = "紧急联系人电话不能超过 32 个字符")
        String emergencyContactPhone,

        @Size(max = 255, message = "照护标签不能超过 255 个字符")
        String careTags,

        @Size(max = 500, message = "行动说明不能超过 500 个字符")
        String mobilityNote
) {
}
