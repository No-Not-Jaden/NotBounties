package me.jadenp.notbounties.utils;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Coordinates ordinary bounty operations and local NPC settlement by victim UUID. */
public final class BountyOwnership {
    private static final Map<UUID, Lease> OWNERS = new HashMap<>();
    private static final Set<UUID> RESERVED = new HashSet<>();

    private BountyOwnership() {}

    public static synchronized Lease tryOrdinary(UUID victim) {
        return RESERVED.contains(victim) ? null : acquire(victim, false);
    }

    static synchronized Lease trySettlement(UUID victim) {
        return acquire(victim, true);
    }

    private static Lease acquire(UUID victim, boolean settlement) {
        var current = OWNERS.get(victim);
        if (current != null && (settlement || current.settlement || current.thread != Thread.currentThread())) {
            return null;
        }
        var lease = new Lease(victim, settlement, current);
        OWNERS.put(victim, lease);
        return lease;
    }

    public static synchronized void restoreReservations(Path directory) throws IOException {
        List<OfflineClaimJournal.Reservation> pending = Files.notExists(directory)
                ? List.of() : new OfflineClaimJournal(directory).pending();
        RESERVED.clear();
        pending.forEach(row -> RESERVED.add(row.candidate().victim()));
    }

    static synchronized void setReserved(UUID victim, boolean reserved) {
        requireSettlement(victim);
        if (reserved) {
            RESERVED.add(victim);
        } else {
            RESERVED.remove(victim);
        }
    }

    static synchronized void requireSettlement(UUID victim) {
        var owner = OWNERS.get(victim);
        if (owner == null || !owner.settlement || owner.thread != Thread.currentThread()) {
            throw new IllegalStateException("Settlement ownership is required");
        }
    }

    public static final class Lease implements AutoCloseable {
        private final UUID victim;
        private final boolean settlement;
        private final Thread thread = Thread.currentThread();
        private final Lease parent;

        private Lease(UUID victim, boolean settlement, Lease parent) {
            this.victim = victim;
            this.settlement = settlement;
            this.parent = parent;
        }

        @Override
        public void close() {
            synchronized (BountyOwnership.class) {
                if (thread != Thread.currentThread() || OWNERS.get(victim) != this) {
                    throw new IllegalStateException("Bounty ownership must be closed by its owner, innermost lease first");
                }
                if (parent == null) {
                    OWNERS.remove(victim);
                } else {
                    OWNERS.put(victim, parent);
                }
            }
        }
    }
}
