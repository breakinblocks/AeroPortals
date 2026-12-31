package com.breakinblocks.aeroportals.portal;

import net.minecraft.core.BlockPos;

public record TransferResult(Status status, BlockPos blocker, String reason) {
    public enum Status {
        MOVED,
        ON_COOLDOWN,
        CANCELLED,
        BLOCKED,
        REJECTED,
        FAILED
    }

    static TransferResult of(Status status) {
        return new TransferResult(status, null, null);
    }

    static TransferResult cancelled(String reason) {
        return new TransferResult(Status.CANCELLED, null, reason);
    }

    static TransferResult blocked(BlockPos blocker) {
        return new TransferResult(Status.BLOCKED, blocker.immutable(), null);
    }

    public boolean moved() {
        return this.status == Status.MOVED;
    }
}
