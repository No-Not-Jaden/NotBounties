package me.jadenp.notbounties.utils;

import com.google.gson.stream.JsonReader;
import me.jadenp.notbounties.data.Bounty;
import me.jadenp.notbounties.data.Setter;
import me.jadenp.notbounties.data.Whitelist;
import me.jadenp.notbounties.features.settings.databases.LocalData;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.TreeSet;
import java.util.UUID;

/** Disposable test of the provider's real JSON snapshot and active store. */
public final class OfflineClaimConsumptionProbe {
    public static void main(String[] args) throws Exception {
        Path directory = Path.of(args[0]);
        BountyOwnership.restoreReservations(directory);
        UUID victim = UUID.randomUUID();
        UUID killer = UUID.randomUUID();
        UUID server = UUID.randomUUID();
        var first = setter(60, 1);
        var second = setter(40, 2);
        var unrelated = setter(30, 3);
        var original = new Bounty(victim, new ArrayList<>(List.of(first, second, unrelated)), "Victim", server);
        var candidate = new OfflineBountySelection.Candidate(UUID.randomUUID(), victim, killer,
                List.of(new OfflineBountySelection.Entry(first.getID(), 60),
                        new OfflineBountySelection.Entry(second.getID(), 40)), 100);
        var journal = new OfflineClaimJournal(directory);
        setDataField("databaseServerID", server);
        setDataField("localData", new FixtureLocalData(original));
        Path blockedFile = Files.createDirectory(directory.resolve("bounties.json.tmp"));
        try (var ownership = BountyOwnership.trySettlement(victim)) {
            require(ownership != null, "initial settlement ownership");
            SaveManager.reserveOfflineClaim(directory.toFile(), journal, candidate);
            throw new AssertionError("Reservation succeeded without a durable original snapshot");
        } catch (IOException expected) {
            require(journal.pending().isEmpty(), "failed original snapshot leaves no reservation");
        }
        Files.delete(blockedFile);
        try (var ownership = BountyOwnership.trySettlement(victim)) {
            require(BountyOwnership.tryOrdinary(victim) == null, "ordinary operation excluded during reservation");
            SaveManager.reserveOfflineClaim(directory.toFile(), journal, candidate);
        }
        require(BountyOwnership.tryOrdinary(victim) == null, "reservation excludes ordinary operations after lease release");
        journal.recordCredit(candidate.deathId(), killer, 100);
        Files.createDirectory(blockedFile);
        try (var ownership = BountyOwnership.trySettlement(victim)) {
            SaveManager.consumeOfflineClaim(directory.toFile(), journal, candidate.deathId());
            throw new AssertionError("Failed save was acknowledged");
        } catch (IOException expected) {
            require(DataManager.getLocalData().getBounty(victim).getSetters().size() == 3, "unchanged in-memory bounty");
            require(journal.pending().getFirst().phase() == OfflineClaimJournal.Phase.CREDITED, "retryable claim");
        }
        Files.delete(blockedFile);

        try {
            OfflineBountySelection.planConsumption(candidate, List.of(first, unrelated));
            throw new AssertionError("Partially missing reservation accepted");
        } catch (IllegalStateException expected) {
            // A partial removal cannot be accepted as a completed snapshot.
        }
        try {
            OfflineBountySelection.planConsumption(candidate, List.of(first, first, second));
            throw new AssertionError("Duplicate setter ID accepted");
        } catch (IllegalStateException expected) {
            // Ambiguous input must not remove any entries.
        }

        try (var ownership = BountyOwnership.trySettlement(victim)) {
            SaveManager.consumeOfflineClaim(directory.toFile(), journal, candidate.deathId());
        }
        require(DataManager.getLocalData().getBounty(victim).getSetters().getFirst().getID().equals(unrelated.getID()), "active remainder");
        Bounty reopened;
        try (var reader = new JsonReader(Files.newBufferedReader(directory.resolve("bounties.json")))) {
            reader.beginArray();
            reopened = new Bounty(reader);
            require(!reader.hasNext(), "one bounty in persisted snapshot");
            reader.endArray();
        }
        require(reopened.getSetters().size() == 1 && reopened.getSetters().getFirst().getID().equals(unrelated.getID()),
                "snapshot preserves only unrelated setter");
        require(journal.pending().isEmpty(), "completion follows snapshot commit");

        var replayJournal = new OfflineClaimJournal(directory.resolve("replay"));
        replayJournal.reserve(candidate);
        replayJournal.recordCredit(candidate.deathId(), killer, 100);
        setDataField("localData", new FixtureLocalData(reopened));
        BountyOwnership.restoreReservations(directory.resolve("replay"));
        require(BountyOwnership.tryOrdinary(victim) == null, "restart restores the reservation fence");
        try (var ownership = BountyOwnership.trySettlement(victim)) {
            SaveManager.consumeOfflineClaim(directory.toFile(), replayJournal, candidate.deathId());
        }
        require(replayJournal.pending().isEmpty(), "recovery accepts the already-written snapshot");
        try (var ordinary = BountyOwnership.tryOrdinary(victim);
             var nested = BountyOwnership.tryOrdinary(victim);
             var worker = java.util.concurrent.Executors.newSingleThreadExecutor()) {
            require(ordinary != null && nested != null, "existing ordinary operation can call its mutation path");
            require(BountyOwnership.trySettlement(victim) == null, "ordinary callback cannot start settlement");
            require(worker.submit(() -> BountyOwnership.trySettlement(victim) == null).get(), "concurrent settlement rejected");
        }
        System.out.println("Offline claim consumption checks passed");
    }

    private static Setter setter(long amount, long time) {
        return new Setter("Setter", UUID.randomUUID(), amount, List.of(), time, true,
                new Whitelist(new TreeSet<>(), false), 0, amount);
    }

    private static void setDataField(String name, Object value) throws Exception {
        var field = DataManager.class.getDeclaredField(name);
        field.setAccessible(true);
        field.set(null, value);
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private static final class FixtureLocalData extends LocalData {
        FixtureLocalData(Bounty bounty) {
            super(new ArrayList<>(List.of(bounty)), new HashMap<>(), new HashMap<>());
        }
    }
}
