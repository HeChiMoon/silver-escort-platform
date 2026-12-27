package com.silverescort.order;

import com.silverescort.common.BizException;
import com.silverescort.common.ErrorCode;
import com.silverescort.domain.enums.OrderStatus;
import org.junit.jupiter.api.Test;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OrderStateMachineTest {

    @Test
    void shouldAllowOnlyExplicitlyDefinedTransitionsAcrossAllStatusPairs() {
        Map<OrderStatus, Set<OrderStatus>> expected = new EnumMap<>(OrderStatus.class);
        expected.put(OrderStatus.PENDING, EnumSet.of(OrderStatus.ACCEPTED, OrderStatus.CANCELLED));
        expected.put(OrderStatus.ACCEPTED, EnumSet.of(OrderStatus.ARRIVED, OrderStatus.CANCELLED, OrderStatus.DISPUTED));
        expected.put(OrderStatus.ARRIVED, EnumSet.of(OrderStatus.IN_SERVICE, OrderStatus.DISPUTED));
        expected.put(OrderStatus.IN_SERVICE, EnumSet.of(OrderStatus.COMPLETED, OrderStatus.DISPUTED));
        expected.put(OrderStatus.DISPUTED, EnumSet.of(OrderStatus.COMPLETED, OrderStatus.CANCELLED));
        expected.put(OrderStatus.COMPLETED, EnumSet.noneOf(OrderStatus.class));
        expected.put(OrderStatus.CANCELLED, EnumSet.noneOf(OrderStatus.class));

        for (OrderStatus from : OrderStatus.values()) {
            Set<OrderStatus> allowed = expected.get(from);
            assertThat(OrderStateMachine.allowedTargets(from)).containsExactlyInAnyOrderElementsOf(allowed);

            for (OrderStatus to : OrderStatus.values()) {
                if (allowed.contains(to)) {
                    assertThat(OrderStateMachine.canTransition(from, to))
                            .as("Expected transition %s -> %s to be allowed", from, to)
                            .isTrue();
                    assertThatCode(() -> OrderStateMachine.assertTransition(from, to))
                            .doesNotThrowAnyException();
                } else {
                    assertThat(OrderStateMachine.canTransition(from, to))
                            .as("Expected transition %s -> %s to be rejected", from, to)
                            .isFalse();
                    assertThatThrownBy(() -> OrderStateMachine.assertTransition(from, to))
                            .isInstanceOf(BizException.class)
                            .extracting(ex -> ((BizException) ex).getErrorCode())
                            .isEqualTo(ErrorCode.INVALID_STATE_TRANSITION);
                }
            }
        }
    }

    @Test
    void shouldRejectCriticalIllegalJumpsAndTerminalMutations() {
        assertIllegal(OrderStatus.PENDING, OrderStatus.COMPLETED);
        assertIllegal(OrderStatus.PENDING, OrderStatus.IN_SERVICE);
        assertIllegal(OrderStatus.PENDING, OrderStatus.ARRIVED);
        assertIllegal(OrderStatus.PENDING, OrderStatus.DISPUTED);
        assertIllegal(OrderStatus.ACCEPTED, OrderStatus.IN_SERVICE);
        assertIllegal(OrderStatus.ACCEPTED, OrderStatus.COMPLETED);
        assertIllegal(OrderStatus.ARRIVED, OrderStatus.COMPLETED);
        assertIllegal(OrderStatus.ARRIVED, OrderStatus.CANCELLED);
        assertIllegal(OrderStatus.IN_SERVICE, OrderStatus.CANCELLED);
        assertIllegal(OrderStatus.COMPLETED, OrderStatus.CANCELLED);
        assertIllegal(OrderStatus.COMPLETED, OrderStatus.DISPUTED);
        assertIllegal(OrderStatus.CANCELLED, OrderStatus.PENDING);
        assertIllegal(OrderStatus.CANCELLED, OrderStatus.COMPLETED);
        assertIllegal(null, OrderStatus.ACCEPTED);
        assertIllegal(OrderStatus.PENDING, null);

        assertThat(OrderStateMachine.isTerminal(OrderStatus.COMPLETED)).isTrue();
        assertThat(OrderStateMachine.isTerminal(OrderStatus.CANCELLED)).isTrue();
        assertThat(OrderStateMachine.isTerminal(OrderStatus.IN_SERVICE)).isFalse();
        assertThat(OrderStateMachine.isTerminal(OrderStatus.DISPUTED)).isFalse();
    }

    private void assertIllegal(OrderStatus from, OrderStatus to) {
        assertThat(OrderStateMachine.canTransition(from, to)).isFalse();
        assertThatThrownBy(() -> OrderStateMachine.assertTransition(from, to))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_STATE_TRANSITION);
    }
}
