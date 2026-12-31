package me.jadenp.notbounties.utils;

import me.jadenp.notbounties.features.settings.integrations.BountyClaimRequirements;
import me.jadenp.notbounties.data.Setter;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Resolves a candidate against local, currently eligible bounty entries. No funds are reserved here. */
public final class OfflineBountySelection {
    private OfflineBountySelection() {}

    public enum Status {
        DENIED, REQUIRES_LIVE_VICTIM, NO_ELIGIBLE_BOUNTY, UNSUPPORTED_REWARD, CANDIDATE
    }

    public record Entry(String setterId, long units) {}

    public record Candidate(UUID deathId, UUID victim, UUID killer, List<Entry> entries, long units) {
        public Candidate {
            entries = List.copyOf(entries);
        }
    }

    record Consumption(List<Setter> remaining, boolean alreadyConsumed) {
        Consumption {
            remaining = List.copyOf(remaining);
        }
    }

    public record Selection(Status status, Optional<Candidate> candidate) {
        private static Selection held(Status status) {
            return new Selection(status, Optional.empty());
        }
    }

    public static Selection select(UUID deathId, OfflinePlayer victim, Player killer, Location deathLocation) {
        var eligibility = BountyClaimRequirements.assessOffline(victim, killer, deathLocation);
        if (eligibility == BountyClaimRequirements.OfflineEligibility.DENIED) {
            return Selection.held(Status.DENIED);
        }
        if (eligibility == BountyClaimRequirements.OfflineEligibility.NEEDS_LIVE_VICTIM) {
            return Selection.held(Status.REQUIRES_LIVE_VICTIM);
        }
        var current = DataManager.getLocalData().getBounty(victim.getUniqueId());
        if (current == null) {
            return Selection.held(Status.NO_ELIGIBLE_BOUNTY);
        }

        UUID killerId = killer.getUniqueId();
        var entries = new ArrayList<Entry>();
        var identities = new HashSet<String>();
        long total = 0;
        for (var setter : List.copyOf(current.getSetters())) {
            if (!setter.canClaim(killerId)) {
                continue;
            }
            long amount;
            try {
                amount = wholeUnits(setter);
                total = Math.addExact(total, amount);
            } catch (ArithmeticException failure) {
                return Selection.held(Status.UNSUPPORTED_REWARD);
            }
            if (amount <= 0 || !identities.add(setter.getID())) {
                return Selection.held(Status.UNSUPPORTED_REWARD);
            }
            entries.add(new Entry(setter.getID(), amount));
        }
        if (entries.isEmpty()) {
            return Selection.held(Status.NO_ELIGIBLE_BOUNTY);
        }
        return new Selection(Status.CANDIDATE,
                Optional.of(new Candidate(deathId, victim.getUniqueId(), killerId, entries, total)));
    }

    /** Resolves consumption without altering the source list or discarding unrelated setters. */
    static Consumption planConsumption(Candidate candidate, List<Setter> current) {
        var reserved = new HashMap<String, Long>();
        for (var entry : candidate.entries()) {
            reserved.put(entry.setterId(), entry.units());
        }
        var present = new HashSet<String>();
        var remaining = new ArrayList<Setter>();
        for (var setter : current) {
            String id = setter.getID();
            Long units = reserved.get(id);
            if (units == null) {
                remaining.add(setter);
                continue;
            }
            if (!present.add(id) || wholeUnits(setter) != units) {
                throw new IllegalStateException("Reserved bounty entry changed: " + id);
            }
        }
        if (!present.isEmpty() && present.size() != reserved.size()) {
            throw new IllegalStateException("Only some reserved bounty entries remain");
        }
        return new Consumption(remaining, present.isEmpty());
    }

    private static long wholeUnits(Setter setter) {
        if (!setter.getItems().isEmpty() || !Double.isFinite(setter.getAmount())) {
            throw new ArithmeticException("Bounty entry is not a whole-unit currency reward");
        }
        return BigDecimal.valueOf(setter.getAmount()).longValueExact();
    }
}
