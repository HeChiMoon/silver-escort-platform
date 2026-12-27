package com.silverescort.custody.dto;

import com.silverescort.domain.entity.CustodyChainLogEntity;
import com.silverescort.domain.enums.CustodyChainAction;

import java.time.LocalDateTime;

public record CustodyChainLogResponse(
        Long id,
        Long orderId,
        Long itemId,
        Integer seqNo,
        CustodyChainAction action,
        Long actorUserId,
        String photoSha256,
        String payloadSummary,
        String prevHash,
        String currentHash,
        Long recordedAtMs,
        LocalDateTime createdAt
) {

    public static CustodyChainLogResponse from(CustodyChainLogEntity entity) {
        return new CustodyChainLogResponse(
                entity.getId(),
                entity.getOrderId(),
                entity.getItemId(),
                entity.getSeqNo(),
                entity.getAction(),
                entity.getActorUserId(),
                entity.getPhotoSha256(),
                entity.getPayloadSummary(),
                entity.getPrevHash(),
                entity.getCurrentHash(),
                entity.getRecordedAtMs(),
                entity.getCreatedAt()
        );
    }
}
