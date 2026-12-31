package me.jadenp.notbounties.utils;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

/** Run reserve, settle, and replay in successive JVMs with the same disposable directory. */
public final class OfflineClaimJournalProbe {
    private static final UUID DEATH = UUID.fromString("f06d2b40-49c5-4011-9ac2-6a4f2fb70c42");
    private static final UUID VICTIM = UUID.fromString("234e8b2d-832d-4609-a68e-565848205ab2");
    private static final UUID KILLER = UUID.fromString("07a7c3be-d866-4115-82b0-66d88d780c28");
    private static final UUID LOOTER = UUID.fromString("bef1b5da-71ff-4458-ad57-422ad28fcb39");

    public static void main(String[] args) throws Exception {
        Path directory = Path.of(args[1]);
        var journal = new OfflineClaimJournal(directory);
        var entries = List.of(new OfflineBountySelection.Entry("fixture-setter:1000", 100L));
        var candidate = new OfflineBountySelection.Candidate(DEATH, VICTIM, KILLER, entries, 100L);
        if (args[0].equals("reserve")) {
            require(journal.find(DEATH).isEmpty(), "fresh journal");
            require(journal.reserve(candidate).phase() == OfflineClaimJournal.Phase.RESERVED, "reserve");
            require(journal.isVictimReserved(VICTIM), "victim is fenced");
            reject(() -> journal.recordConsumption(DEATH));
        } else if (args[0].equals("settle")) {
            require(journal.isVictimReserved(VICTIM), "fence survived restart");
            require(journal.pending().equals(List.of(journal.find(DEATH).orElseThrow())), "startup can discover reserved death");
            require(journal.reserve(candidate).phase() == OfflineClaimJournal.Phase.RESERVED, "stable replay");
            reject(() -> journal.reserve(new OfflineBountySelection.Candidate(DEATH, VICTIM, LOOTER, entries, 100L)));
            reject(() -> journal.reserve(new OfflineBountySelection.Candidate(UUID.randomUUID(), VICTIM, LOOTER, entries, 100L)));
            reject(() -> journal.recordCredit(DEATH, LOOTER, 100L));
            reject(() -> journal.recordCredit(DEATH, KILLER, 99L));
            require(journal.recordCredit(DEATH, KILLER, 100L).phase() == OfflineClaimJournal.Phase.CREDITED, "credit recorded");
            require(journal.isVictimReserved(VICTIM), "credit alone keeps fence");
        } else if (args[0].equals("consume")) {
            require(journal.pending().size() == 1 && journal.pending().getFirst().phase() == OfflineClaimJournal.Phase.CREDITED,
                    "startup can discover credited claim awaiting consumption");
            require(journal.recordConsumption(DEATH).phase() == OfflineClaimJournal.Phase.CONSUMED, "consumption recorded");
            require(journal.recordCredit(DEATH, KILLER, 100L).phase() == OfflineClaimJournal.Phase.CONSUMED, "credit replay");
            require(!journal.isVictimReserved(VICTIM), "completed victim released");

            Path corrupt = Files.createDirectory(directory.resolve("corrupt"));
            Files.writeString(corrupt.resolve("npc-claims.json"), "{");
            try {
                new OfflineClaimJournal(corrupt).reserve(candidate);
                throw new AssertionError("corrupt journal accepted");
            } catch (java.io.IOException expected) {
                require(Files.readString(corrupt.resolve("npc-claims.json")).equals("{"), "corrupt input preserved");
            }
        } else if (args[0].equals("replay")) {
            require(journal.pending().isEmpty(), "consumed claim requires no recovery");
            require(!journal.isVictimReserved(VICTIM), "completed victim fence stays released");
            require(journal.reserve(candidate).phase() == OfflineClaimJournal.Phase.CONSUMED, "consumed replay after restart");
            reject(() -> journal.reserve(new OfflineBountySelection.Candidate(UUID.randomUUID(), VICTIM, LOOTER, entries, 100L)));
            var nextEntries = List.of(new OfflineBountySelection.Entry("fixture-setter:2000", 200L));
            var next = new OfflineBountySelection.Candidate(UUID.randomUUID(), VICTIM, KILLER, nextEntries, 200L);
            require(journal.reserve(next).phase() == OfflineClaimJournal.Phase.RESERVED, "new bounty can be reserved");
            require(journal.reserve(candidate).phase() == OfflineClaimJournal.Phase.CONSUMED, "old replay during a new claim");
        } else {
            throw new IllegalArgumentException("Expected reserve, settle, consume, or replay");
        }
        System.out.println(args[0] + ": offline bounty reservation checks passed");
    }

    private static void require(boolean valid, String message) {
        if (!valid) {
            throw new AssertionError(message);
        }
    }

    private static void reject(Operation operation) throws Exception {
        try {
            operation.run();
            throw new AssertionError("Conflicting claim operation was accepted");
        } catch (IllegalArgumentException | IllegalStateException expected) {
            // Expected policy rejection.
        }
    }

    private interface Operation {
        void run() throws Exception;
    }
}
