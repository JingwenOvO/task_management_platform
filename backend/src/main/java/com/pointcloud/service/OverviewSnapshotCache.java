package com.pointcloud.service;

import com.pointcloud.dto.OverviewResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronizationAdapter;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.function.LongSupplier;
import java.util.function.Supplier;

/** Short-lived process-local cache for the administrator overview. */
@Service
public class OverviewSnapshotCache {
    private static final long DEFAULT_TTL_MILLIS = 5_000L;
    private final long ttlMillis;
    private final LongSupplier clock;
    private volatile Entry entry;

    public OverviewSnapshotCache() {
        this(DEFAULT_TTL_MILLIS, System::currentTimeMillis);
    }

    OverviewSnapshotCache(long ttlMillis, LongSupplier clock) {
        this.ttlMillis = ttlMillis;
        this.clock = clock;
    }

    public OverviewResponse get(Supplier<OverviewResponse> loader) {
        long now = clock.getAsLong();
        Entry current = entry;
        if (current != null && current.expiresAt > now) return current.value;
        synchronized (this) {
            current = entry;
            if (current != null && current.expiresAt > now) return current.value;
            OverviewResponse value = loader.get();
            entry = new Entry(value, now + ttlMillis);
            return value;
        }
    }

    public void invalidate() { entry = null; }

    public void invalidateAfterCommit() {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            invalidate();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronizationAdapter() {
            @Override public void afterCommit() { invalidate(); }
        });
    }

    private static class Entry {
        private final OverviewResponse value;
        private final long expiresAt;
        private Entry(OverviewResponse value, long expiresAt) { this.value = value; this.expiresAt = expiresAt; }
    }
}
