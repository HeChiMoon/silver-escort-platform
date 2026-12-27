package com.silverescort.custody.dto;

import java.util.List;

public record CustodyChainVerifyResponse(
        Long orderId,
        boolean valid,
        int totalBlocks,
        Integer brokenSeqNo,
        String reason,
        List<CustodyChainLogResponse> blocks
) {
}
