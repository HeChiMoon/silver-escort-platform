package com.silverescort.custody.mapper;

import com.silverescort.domain.entity.CustodyChainLogEntity;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;

public interface CustodyAtomicMapper {

    Long lockOrderForCustodyChain(@Param("orderId") Long orderId);

    CustodyChainLogEntity findLatestChainLog(@Param("orderId") Long orderId);

    int reissueHandoverCodeAtomically(
            @Param("itemId") Long itemId,
            @Param("orderId") Long orderId,
            @Param("handoverCode") String handoverCode,
            @Param("expiresAt") LocalDateTime expiresAt,
            @Param("updatedAt") LocalDateTime updatedAt,
            @Param("expectedVersion") Integer expectedVersion
    );

    int confirmHandoverAtomically(
            @Param("itemId") Long itemId,
            @Param("orderId") Long orderId,
            @Param("handoverCode") String handoverCode,
            @Param("confirmedBy") Long confirmedBy,
            @Param("confirmedAt") LocalDateTime confirmedAt,
            @Param("photoUrl") String photoUrl,
            @Param("photoSha256") String photoSha256,
            @Param("expectedVersion") Integer expectedVersion
    );

    int requestReturnAtomically(
            @Param("itemId") Long itemId,
            @Param("orderId") Long orderId,
            @Param("returnCode") String returnCode,
            @Param("expiresAt") LocalDateTime expiresAt,
            @Param("photoUrl") String photoUrl,
            @Param("photoSha256") String photoSha256,
            @Param("updatedAt") LocalDateTime updatedAt,
            @Param("expectedVersion") Integer expectedVersion
    );

    int confirmReturnAtomically(
            @Param("itemId") Long itemId,
            @Param("orderId") Long orderId,
            @Param("returnCode") String returnCode,
            @Param("confirmedBy") Long confirmedBy,
            @Param("confirmedAt") LocalDateTime confirmedAt,
            @Param("photoUrl") String photoUrl,
            @Param("photoSha256") String photoSha256,
            @Param("expectedVersion") Integer expectedVersion
    );
}
