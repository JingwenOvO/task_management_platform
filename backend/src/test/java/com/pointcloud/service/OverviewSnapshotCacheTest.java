package com.pointcloud.service;

import com.pointcloud.dto.OverviewResponse;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

class OverviewSnapshotCacheTest {
    @Test
    void reusesFreshSnapshotAndReloadsAfterInvalidationOrExpiry() {
        AtomicLong clock = new AtomicLong(1000L);
        AtomicInteger loads = new AtomicInteger();
        OverviewSnapshotCache cache = new OverviewSnapshotCache(5000L, clock::get);

        OverviewResponse first = cache.get(() -> response(loads.incrementAndGet()));
        OverviewResponse second = cache.get(() -> response(loads.incrementAndGet()));
        cache.invalidate();
        OverviewResponse afterInvalidation = cache.get(() -> response(loads.incrementAndGet()));
        clock.addAndGet(5001L);
        OverviewResponse afterExpiry = cache.get(() -> response(loads.incrementAndGet()));

        assertThat(first).isSameAs(second);
        assertThat(afterInvalidation).isNotSameAs(first);
        assertThat(afterExpiry).isNotSameAs(afterInvalidation);
        assertThat(loads.get()).isEqualTo(3);
    }

    private OverviewResponse response(int packageCount) {
        return new OverviewResponse(new OverviewResponse.Global(packageCount, 0, 0, 0, 0, 0, 0), null, null, null, null, null);
    }
}
