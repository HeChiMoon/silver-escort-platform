package com.silverescort.profile.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record EscortProfileSubmitRequest(
        @NotBlank(message = "真实姓名不能为空")
        @Size(max = 64, message = "真实姓名不能超过 64 个字符")
        String realName,

        @NotBlank(message = "身份证号不能为空")
        @Size(min = 6, max = 32, message = "身份证号长度需在 6 到 32 个字符之间")
        String idCardNo,

        @NotBlank(message = "资质证书编号不能为空")
        @Size(max = 64, message = "资质证书编号不能超过 64 个字符")
        String certificateNo,

        @Size(max = 512, message = "证书照片地址不能超过 512 个字符")
        String certificatePhotoUrl,

        @NotBlank(message = "服务区域不能为空")
        @Size(max = 128, message = "服务区域不能超过 128 个字符")
        String serviceArea
) {
}
