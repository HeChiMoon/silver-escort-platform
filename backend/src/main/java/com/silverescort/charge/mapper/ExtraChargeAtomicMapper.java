package com.silverescort.charge.mapper;

import com.silverescort.domain.enums.ExtraChargeStatus;
import com.silverescort.domain.enums.OrderStatus;
import org.apache.ibatis.annotations.Param;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public interface ExtraChargeAtomicMapper {

    OrderStatus lockOrderForExtraCharge(@Param("orderId") Long orderId);

    int reviewChargeAtomically(
            @Param("chargeId") Long chargeId,
            @Param("orderId") Long orderId,
            @Param("newStatus") ExtraChargeStatus newStatus,
            @Param("reviewedBy") Long reviewedBy,
            @Param("reviewRemark") String reviewRemark,
            @Param("reviewedAt") LocalDateTime reviewedAt,
            @Param("expectedVersion") Integer expectedVersion
    );

    int addApprovedExtraAmountToOrder(
            @Param("orderId") Long orderId,
            @Param("deltaAmount") BigDecimal deltaAmount,
            @Param("updatedAt") LocalDateTime updatedAt
    );
}
