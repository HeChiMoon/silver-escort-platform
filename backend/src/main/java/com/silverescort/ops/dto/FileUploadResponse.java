package com.silverescort.ops.dto;

public record FileUploadResponse(
        String fileName,
        String url,
        String sha256,
        String contentType,
        long size
) {
}
