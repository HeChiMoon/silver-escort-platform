package com.silverescort.domain.enums;

import java.math.BigDecimal;

public enum PackageType {

    HALF_DAY(new BigDecimal("199.00"), "半日陪诊"),
    FULL_DAY(new BigDecimal("369.00"), "全日陪诊"),
    EXAM_ESCORT(new BigDecimal("159.00"), "检查陪同"),
    REPORT_PICKUP(new BigDecimal("99.00"), "代取报告");

    private final BigDecimal basePrice;
    private final String displayName;

    PackageType(BigDecimal basePrice, String displayName) {
        this.basePrice = basePrice;
        this.displayName = displayName;
    }

    public BigDecimal getBasePrice() {
        return basePrice;
    }

    public String getDisplayName() {
        return displayName;
    }
}
