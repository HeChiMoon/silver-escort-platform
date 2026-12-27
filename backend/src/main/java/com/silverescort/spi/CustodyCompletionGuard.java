package com.silverescort.spi;

public interface CustodyCompletionGuard {

    void assertOrderCanComplete(Long orderId);

    long countUnreturnedItems(Long orderId);
}
