package com.silverescort.order.mapper;

import com.silverescort.domain.entity.EscortProfileEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Mapper
public interface OrderAtomicMapper {

    int grabOrderAtomically(
            @Param("orderId") Long orderId,
            @Param("escortUserId") Long escortUserId,
            @Param("expectedVersion") Integer expectedVersion,
            @Param("acceptedAt") LocalDateTime acceptedAt
    );

    int incrementEscortCompletedOrders(
            @Param("escortUserId") Long escortUserId,
            @Param("updatedAt") LocalDateTime updatedAt
    );

    EscortProfileEntity lockEscortProfileForUpdate(@Param("escortUserId") Long escortUserId);

    int updateEscortRatingAtomically(
            @Param("escortUserId") Long escortUserId,
            @Param("ratingAvg") BigDecimal ratingAvg,
            @Param("ratingCount") Integer ratingCount,
            @Param("expectedRatingCount") Integer expectedRatingCount,
            @Param("updatedAt") LocalDateTime updatedAt
    );
}
