package com.silverescort.order.dto;

import jakarta.validation.constraints.*;

public record DisputeEvidenceUpload(@NotBlank @Size(max = 512) @Pattern(regexp = "/api/v1/files/[A-Za-z0-9._-]+") String photoUrl,
                                    String photoSha256, @Size(max = 500) String caption) {}
