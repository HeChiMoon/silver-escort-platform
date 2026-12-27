package com.silverescort.custody;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.silverescort.common.BizException;
import com.silverescort.common.ErrorCode;
import com.silverescort.domain.entity.CustodyItemEntity;
import com.silverescort.domain.enums.CustodyItemStatus;
import com.silverescort.domain.mapper.CustodyItemMapper;
import com.silverescort.spi.CustodyCompletionGuard;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class CustodyCompletionGuardImpl implements CustodyCompletionGuard {

    private static final List<CustodyItemStatus> BLOCKING_STATUSES = List.of(
            CustodyItemStatus.PENDING_HANDOVER,
            CustodyItemStatus.IN_CUSTODY
    );

    private final CustodyItemMapper custodyItemMapper;

    public CustodyCompletionGuardImpl(CustodyItemMapper custodyItemMapper) {
        this.custodyItemMapper = custodyItemMapper;
    }

    @Override
    public void assertOrderCanComplete(Long orderId) {
        long unreturned = countUnreturnedItems(orderId);
        if (unreturned > 0) {
            throw new BizException(
                    ErrorCode.UNRETURNED_CUSTODY_ITEMS,
                    "存在 " + unreturned + " 件未归还的重要医疗物件，无法完成订单"
            );
        }
    }

    @Override
    public long countUnreturnedItems(Long orderId) {
        Long count = custodyItemMapper.selectCount(
                new LambdaQueryWrapper<CustodyItemEntity>()
                        .eq(CustodyItemEntity::getOrderId, orderId)
                        .in(CustodyItemEntity::getStatus, BLOCKING_STATUSES)
        );
        return count == null ? 0L : count;
    }
}
