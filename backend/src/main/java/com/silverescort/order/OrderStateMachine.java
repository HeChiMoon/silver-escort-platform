package com.silverescort.order;

import com.silverescort.common.BizException;
import com.silverescort.common.ErrorCode;
import com.silverescort.domain.enums.OrderStatus;

import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

public final class OrderStateMachine {

    private static final Map<OrderStatus, Set<OrderStatus>> ALLOWED_TRANSITIONS = buildTransitions();

    private OrderStateMachine() {
    }

    private static Map<OrderStatus, Set<OrderStatus>> buildTransitions() {
        EnumMap<OrderStatus, Set<OrderStatus>> map = new EnumMap<>(OrderStatus.class);
        map.put(OrderStatus.PENDING, EnumSet.of(OrderStatus.ACCEPTED, OrderStatus.CANCELLED));
        map.put(OrderStatus.ACCEPTED, EnumSet.of(OrderStatus.ARRIVED, OrderStatus.CANCELLED, OrderStatus.DISPUTED));
        map.put(OrderStatus.ARRIVED, EnumSet.of(OrderStatus.IN_SERVICE, OrderStatus.DISPUTED));
        map.put(OrderStatus.IN_SERVICE, EnumSet.of(OrderStatus.COMPLETED, OrderStatus.DISPUTED));
        map.put(OrderStatus.DISPUTED, EnumSet.of(OrderStatus.COMPLETED, OrderStatus.CANCELLED));
        map.put(OrderStatus.COMPLETED, EnumSet.noneOf(OrderStatus.class));
        map.put(OrderStatus.CANCELLED, EnumSet.noneOf(OrderStatus.class));
        return Collections.unmodifiableMap(map);
    }

    public static boolean canTransition(OrderStatus from, OrderStatus to) {
        if (from == null || to == null) {
            return false;
        }
        Set<OrderStatus> allowed = ALLOWED_TRANSITIONS.get(from);
        return allowed != null && allowed.contains(to);
    }

    public static void assertTransition(OrderStatus from, OrderStatus to) {
        if (!canTransition(from, to)) {
            throw new BizException(
                    ErrorCode.INVALID_STATE_TRANSITION,
                    "不允许订单状态从 " + from + " 流转至 " + to
            );
        }
    }

    public static Set<OrderStatus> allowedTargets(OrderStatus from) {
        if (from == null) {
            return Set.of();
        }
        Set<OrderStatus> allowed = ALLOWED_TRANSITIONS.get(from);
        return allowed == null ? Set.of() : Collections.unmodifiableSet(allowed);
    }

    public static boolean isTerminal(OrderStatus status) {
        return status == OrderStatus.COMPLETED || status == OrderStatus.CANCELLED;
    }
}
