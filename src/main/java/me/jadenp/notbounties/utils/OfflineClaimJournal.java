package me.jadenp.notbounties.utils;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** Local-store journal for the offline claim workflow. The payout ID is the NPC death ID. */
final class OfflineClaimJournal {
    enum Phase { RESERVED, CREDITED, CONSUMED }

    record Reservation(OfflineBountySelection.Candidate candidate, Phase phase) {
        Reservation {
            Objects.requireNonNull(candidate);
            Objects.requireNonNull(phase);
        }
    }

    private static final Gson GSON = new Gson();
    private final Path file;
    private final Path lock;

    OfflineClaimJournal(Path directory) throws IOException {
        Files.createDirectories(directory);
        file = directory.resolve("npc-claims.json");
        lock = directory.resolve("npc-claims.lock");
    }

    synchronized Reservation reserve(OfflineBountySelection.Candidate candidate) throws IOException {
        validate(candidate);
        return edit(rows -> {
            var recorded = find(rows, candidate.deathId());
            if (recorded.isPresent()) {
                var existing = recorded.get();
                if (!existing.candidate().equals(candidate)) {
                    throw new IllegalArgumentException("Death ID already has a different reservation");
                }
                return existing;
            }
            var newSetterIds = setterIds(candidate);
            for (var row : rows) {
                var existing = row.candidate();
                if (!existing.victim().equals(candidate.victim())) {
                    continue;
                }
                if (row.phase() != Phase.CONSUMED) {
                    throw new IllegalStateException("Victim already has an unresolved reservation");
                }
                if (existing.entries().stream().anyMatch(entry -> newSetterIds.contains(entry.setterId()))) {
                    throw new IllegalStateException("Bounty entry already settled for victim");
                }
            }
            var reservation = new Reservation(candidate, Phase.RESERVED);
            rows.add(reservation);
            return reservation;
        });
    }

    synchronized Optional<Reservation> find(UUID deathId) throws IOException {
        return edit(rows -> find(rows, deathId));
    }

    synchronized boolean isVictimReserved(UUID victim) throws IOException {
        return edit(rows -> rows.stream().anyMatch(row -> row.phase() != Phase.CONSUMED
                && row.candidate().victim().equals(victim)));
    }

    synchronized List<Reservation> pending() throws IOException {
        return edit(rows -> rows.stream().filter(row -> row.phase() != Phase.CONSUMED).toList());
    }

    /** Call only with the acknowledged currency writer's durable receipt. */
    synchronized Reservation recordCredit(UUID payoutId, UUID recipient, long amount) throws IOException {
        return edit(rows -> {
            var current = require(rows, payoutId);
            var candidate = current.candidate();
            if (!candidate.killer().equals(recipient) || candidate.units() != amount) {
                throw new IllegalArgumentException("Credit receipt does not match the reservation");
            }
            return current.phase() == Phase.RESERVED ? replace(rows, current, Phase.CREDITED) : current;
        });
    }

    /** Call after the originally reserved entries have been durably consumed by the provider. */
    synchronized Reservation recordConsumption(UUID deathId) throws IOException {
        return edit(rows -> {
            var current = require(rows, deathId);
            if (current.phase() == Phase.RESERVED) {
                throw new IllegalStateException("Cannot finalize without a credit receipt");
            }
            return current.phase() == Phase.CREDITED ? replace(rows, current, Phase.CONSUMED) : current;
        });
    }

    private static Reservation require(List<Reservation> rows, UUID deathId) {
        return find(rows, deathId)
                .orElseThrow(() -> new IllegalArgumentException("Unknown death ID"));
    }

    private static Optional<Reservation> find(List<Reservation> rows, UUID deathId) {
        return rows.stream().filter(row -> row.candidate().deathId().equals(deathId)).findFirst();
    }

    private static HashSet<String> setterIds(OfflineBountySelection.Candidate candidate) {
        var ids = new HashSet<String>();
        candidate.entries().forEach(entry -> ids.add(entry.setterId()));
        return ids;
    }

    private static Reservation replace(List<Reservation> rows, Reservation current, Phase phase) {
        var replacement = new Reservation(current.candidate(), phase);
        rows.set(rows.indexOf(current), replacement);
        return replacement;
    }

    private <T> T edit(java.util.function.Function<List<Reservation>, T> operation) throws IOException {
        try (var channel = FileChannel.open(lock, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
             var ignored = channel.lock()) {
            var before = read();
            var updated = new ArrayList<>(before);
            T result = operation.apply(updated);
            if (!before.equals(updated)) {
                write(updated);
            }
            return result;
        }
    }

    private List<Reservation> read() throws IOException {
        if (Files.notExists(file)) {
            return List.of();
        }
        try {
            var saved = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), JsonArray.class);
            var rows = new ArrayList<Reservation>();
            var deaths = new HashSet<UUID>();
            var pending = new HashSet<UUID>();
            var reservedEntries = new HashMap<UUID, HashSet<String>>();
            for (var value : Objects.requireNonNull(saved)) {
                var stored = value.getAsJsonObject();
                var candidate = readCandidate(stored.getAsJsonObject("candidate"));
                var row = new Reservation(candidate, Phase.valueOf(stored.get("phase").getAsString()));
                validate(row.candidate());
                if (!deaths.add(row.candidate().deathId())
                        || (row.phase() != Phase.CONSUMED && !pending.add(row.candidate().victim()))) {
                    throw new IllegalArgumentException("Conflicting claim records");
                }
                var victimEntries = reservedEntries.computeIfAbsent(row.candidate().victim(), ignored -> new HashSet<>());
                for (var entry : row.candidate().entries()) {
                    if (!victimEntries.add(entry.setterId())) {
                        throw new IllegalArgumentException("Conflicting reserved bounty entries");
                    }
                }
                rows.add(row);
            }
            return rows;
        } catch (JsonParseException | IllegalArgumentException | IllegalStateException | UnsupportedOperationException
                 | NullPointerException | ArithmeticException | ClassCastException malformed) {
            throw new IOException("Offline bounty journal is invalid", malformed);
        }
    }

    private static long readUnits(JsonObject object) {
        var units = object.getAsJsonPrimitive("units");
        if (!units.isNumber()) {
            throw new IllegalArgumentException("Bounty units must be numeric");
        }
        return units.getAsBigDecimal().longValueExact();
    }

    static String encodeCandidate(OfflineBountySelection.Candidate candidate) {
        validate(candidate);
        return GSON.toJson(writeCandidate(candidate));
    }

    static OfflineBountySelection.Candidate decodeCandidate(String payload) {
        var candidate = readCandidate(GSON.fromJson(payload, JsonObject.class));
        validate(candidate);
        return candidate;
    }

    private static OfflineBountySelection.Candidate readCandidate(JsonObject details) {
        var entries = new ArrayList<OfflineBountySelection.Entry>();
        for (var item : details.getAsJsonArray("entries")) {
            var entry = item.getAsJsonObject();
            entries.add(new OfflineBountySelection.Entry(entry.get("setterId").getAsString(), readUnits(entry)));
        }
        return new OfflineBountySelection.Candidate(UUID.fromString(details.get("deathId").getAsString()),
                UUID.fromString(details.get("victim").getAsString()), UUID.fromString(details.get("killer").getAsString()),
                entries, readUnits(details));
    }

    private static JsonObject writeCandidate(OfflineBountySelection.Candidate candidate) {
        var entries = new JsonArray();
        for (var entry : candidate.entries()) {
            var item = new JsonObject();
            item.addProperty("setterId", entry.setterId());
            item.addProperty("units", entry.units());
            entries.add(item);
        }
        var details = new JsonObject();
        details.addProperty("deathId", candidate.deathId().toString());
        details.addProperty("victim", candidate.victim().toString());
        details.addProperty("killer", candidate.killer().toString());
        details.add("entries", entries);
        details.addProperty("units", candidate.units());
        return details;
    }

    private static void validate(OfflineBountySelection.Candidate candidate) {
        Objects.requireNonNull(candidate.deathId());
        Objects.requireNonNull(candidate.victim());
        Objects.requireNonNull(candidate.killer());
        long total = 0;
        var setterIds = new HashSet<String>();
        for (var entry : candidate.entries()) {
            if (entry.setterId() == null || entry.setterId().isBlank() || entry.units() <= 0
                    || !setterIds.add(entry.setterId())) {
                throw new IllegalArgumentException("Invalid reserved bounty entry");
            }
            total = Math.addExact(total, entry.units());
        }
        if (candidate.victim().equals(candidate.killer()) || total <= 0 || total != candidate.units()) {
            throw new IllegalArgumentException("Invalid reserved bounty identity or amount");
        }
    }

    private void write(List<Reservation> rows) throws IOException {
        var saved = new JsonArray();
        for (var row : rows) {
            var stored = new JsonObject();
            stored.add("candidate", writeCandidate(row.candidate()));
            stored.addProperty("phase", row.phase().name());
            saved.add(stored);
        }
        Path staged = Files.createTempFile(file.getParent(), "npc-claims-", ".tmp");
        try {
            try (var channel = FileChannel.open(staged, StandardOpenOption.WRITE)) {
                var bytes = ByteBuffer.wrap(GSON.toJson(saved).getBytes(StandardCharsets.UTF_8));
                while (bytes.hasRemaining()) {
                    channel.write(bytes);
                }
                channel.force(true);
            }
            Files.move(staged, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(staged);
        }
    }
}
