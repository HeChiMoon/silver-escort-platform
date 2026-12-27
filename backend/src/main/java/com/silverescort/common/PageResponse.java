package com.silverescort.common;

import com.baomidou.mybatisplus.core.metadata.IPage;

import java.util.List;

public record PageResponse<T>(
        List<T> records,
        long total,
        long page,
        long size,
        long pages
) {

    public static <T> PageResponse<T> of(List<T> records, long total, long page, long size) {
        long safeSize = size <= 0 ? 10 : size;
        long totalPages = total <= 0 ? 0 : (total + safeSize - 1) / safeSize;
        return new PageResponse<>(records, total, page, safeSize, totalPages);
    }

    public static <T> PageResponse<T> from(IPage<T> page) {
        return new PageResponse<>(page.getRecords(), page.getTotal(), page.getCurrent(), page.getSize(), page.getPages());
    }
}
