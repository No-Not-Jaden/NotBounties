package me.jadenp.notbounties.utils;

import me.jadenp.notbounties.NotBounties;
import me.jadenp.notbounties.bounty_events.BountyClaimEvent;
import me.jadenp.notbounties.data.Bounty;
import me.jadenp.notbounties.features.ConfigOptions;
import me.jadenp.notbounties.features.settings.auto_bounties.TrickleBounties;
import me.jadenp.notbounties.features.settings.money.NumberFormatting;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.io.IOException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.logging.Level;

/** Provider entry point for trusted combat NPC plugins. All provider operations run on the server thread. */
public final class OfflineNpcClaims {
    private static final Set<UUID> IN_FLIGHT = new HashSet<>();

    private OfflineNpcClaims() {}

    public static String prepare(UUID death, UUID victim, Player killer, Location deathLocation)
            throws IOException, ReflectiveOperationException {
        if (!Bukkit.isPrimaryThread()) {
            return null;
        }
        String unsupported = unsupportedReward(killer);
        if (unsupported != null) {
            return null;
        }
        if (gateway() == null) {
            return null;
        }
        var journal = journal();
        try (var lease = BountyOwnership.trySettlement(victim)) {
            if (lease == null || journal.isVictimReserved(victim) || journal.find(death).isPresent()) {
                throw new IllegalStateException("Cannot capture the bounty while its ownership is unresolved");
            }
            var selection = OfflineBountySelection.select(death, Bukkit.getOfflinePlayer(victim), killer, deathLocation);
            if (selection.candidate().isEmpty()) {
                return null;
            }
            var candidate = selection.candidate().orElseThrow();
            var bounty = DataManager.getLocalData().getBounty(victim);
            var selected = new ArrayList<>(bounty.getSetters());
            selected.removeIf(setter -> candidate.entries().stream().noneMatch(entry -> entry.setterId().equals(setter.getID())));
            var claimed = new Bounty(victim, selected, bounty.getName(), bounty.getServerID());
            var event = new BountyClaimEvent(killer, new Bounty(claimed));
            Bukkit.getPluginManager().callEvent(event);
            if (event.isCancelled()) {
                return null;
            }
            var rechecked = OfflineBountySelection.select(death, Bukkit.getOfflinePlayer(victim), killer, deathLocation);
            if (rechecked.candidate().filter(candidate::equals).isEmpty() || unsupportedReward(killer) != null) {
                throw new IllegalStateException("Bounty changed during its claim event");
            }
            SaveManager.persistOfflineClaimInputs(dataDirectory(), candidate);
            return OfflineClaimJournal.encodeCandidate(candidate);
        }
    }

    /** Replays only the snapshot written with the committed NPC death. */
    public static boolean submitPrepared(UUID death, UUID victim, UUID killer, String payload)
            throws IOException, ReflectiveOperationException {
        if (!Bukkit.isPrimaryThread()) {
            return false;
        }
        var candidate = OfflineClaimJournal.decodeCandidate(payload);
        if (!candidate.deathId().equals(death) || !candidate.victim().equals(victim) || !candidate.killer().equals(killer)) {
            throw new IllegalArgumentException("Prepared bounty identity disagrees with committed death");
        }
        var journal = journal();
        OfflineClaimJournal.Reservation reserved;
        try (var lease = BountyOwnership.trySettlement(victim)) {
            if (lease == null) {
                return false;
            }
            reserved = SaveManager.reserveOfflineClaim(dataDirectory(), journal, candidate);
        }
        settle(journal, reserved);
        return true;
    }

    public static void recoverPending() {
        if (!Bukkit.isPrimaryThread() || java.nio.file.Files.notExists(journalDirectory())) {
            return;
        }
        try {
            var journal = journal();
            for (var reservation : journal.pending()) {
                settle(journal, reservation);
            }
        } catch (IOException | ReflectiveOperationException | RuntimeException failure) {
            logFailure(null, failure);
        }
    }

    private static String settle(OfflineClaimJournal journal, OfflineClaimJournal.Reservation reservation)
            throws IOException, ReflectiveOperationException {
        var candidate = reservation.candidate();
        UUID death = candidate.deathId();
        if (reservation.phase() == OfflineClaimJournal.Phase.CONSUMED) {
            return "PAID";
        }
        if (reservation.phase() == OfflineClaimJournal.Phase.CREDITED) {
            try (var lease = BountyOwnership.trySettlement(candidate.victim())) {
                if (lease == null) {
                    return "BOUNTY_BUSY";
                }
                SaveManager.consumeOfflineClaim(dataDirectory(), journal, death);
            }
            NotBounties.getInstance().getLogger().info("NPC_BOUNTY_PAID death=" + death + " killer=" + candidate.killer() + " units=" + candidate.units());
            return "PAID";
        }
        if (!DataManager.getDatabases().isEmpty()) {
            return "UNSUPPORTED_PAYOUT";
        }
        var gateway = gateway();
        if (gateway == null || !IN_FLIGHT.add(death)) {
            return "PAYOUT_PENDING";
        }
        try {
            gateway.credit(candidate).whenComplete((receipt, failure) -> NotBounties.getServerImplementation().global().run(() -> {
                IN_FLIGHT.remove(death);
                if (failure != null) {
                    logFailure(death, failure);
                    return;
                }
                try {
                    journal.recordCredit(receipt.id(), receipt.recipient(), receipt.units());
                    settle(journal, journal.find(death).orElseThrow());
                } catch (IOException | ReflectiveOperationException | RuntimeException invalid) {
                    logFailure(death, invalid);
                }
            }));
        } catch (ReflectiveOperationException | RuntimeException failure) {
            IN_FLIGHT.remove(death);
            throw failure;
        }
        return "PAYOUT_PENDING";
    }

    private static String unsupportedReward(Player killer) {
        if (!DataManager.getDatabases().isEmpty()) {
            return "EXTERNAL_BOUNTY_STORE";
        }
        var money = ConfigOptions.getMoney();
        var rewards = money.getRedeemRewardLater();
        if (money.getDeathTax() != 0 || rewards.isVouchers() || rewards.getRewardDelay() != 0
                || NumberFormatting.getManualEconomy() != NumberFormatting.ManualEconomy.AUTOMATIC
                || ConfigOptions.getIntegrations().isDuelsEnabled()) {
            return "UNSUPPORTED_REWARD_MODE";
        }
        if (TrickleBounties.getGivenRewardRatio(killer) != 1 || TrickleBounties.getBountyTransferRatio(killer) != 0) {
            return "UNSUPPORTED_REWARD_RATIO";
        }
        return null;
    }

    private static Gateway gateway() throws ReflectiveOperationException {
        if (!NumberFormatting.isVaultEnabled() || NumberFormatting.isOverrideVault()) {
            return null;
        }
        var currency = Bukkit.getPluginManager().getPlugin("EnthusiaCurrency");
        var vault = Bukkit.getServicesManager().getRegistration(Economy.class);
        if (currency == null || !currency.isEnabled() || vault == null || vault.getPlugin() != currency) {
            return null;
        }
        Object storage = currency.getClass().getMethod("getBalanceStorage").invoke(currency);
        if (storage == null) {
            return null;
        }
        return new Gateway(storage, storage.getClass().getMethod("creditPayout", UUID.class, UUID.class, long.class));
    }

    private record Receipt(UUID id, UUID recipient, long units) {}

    private record Gateway(Object storage, Method payout) {
        CompletionStage<Receipt> credit(OfflineBountySelection.Candidate candidate) throws ReflectiveOperationException {
            var future = (CompletableFuture<?>) payout.invoke(storage, candidate.deathId(), candidate.killer(), candidate.units());
            return future.thenApply(receipt -> {
                try {
                    var type = receipt.getClass();
                    var saved = new Receipt((UUID) type.getMethod("payoutId").invoke(receipt),
                            (UUID) type.getMethod("recipient").invoke(receipt), (long) type.getMethod("amount").invoke(receipt));
                    if (!saved.id().equals(candidate.deathId()) || !saved.recipient().equals(candidate.killer())
                            || saved.units() != candidate.units()) {
                        throw new IllegalStateException("Currency receipt disagrees with NPC claim");
                    }
                    return saved;
                } catch (ReflectiveOperationException failure) {
                    throw new IllegalStateException("Cannot read the currency receipt", failure);
                }
            });
        }
    }

    private static java.io.File dataDirectory() {
        return new java.io.File(NotBounties.getInstance().getDataFolder(), "data");
    }

    private static OfflineClaimJournal journal() throws IOException {
        return new OfflineClaimJournal(journalDirectory());
    }

    private static java.nio.file.Path journalDirectory() {
        return dataDirectory().toPath().resolve("npc-claims");
    }

    private static void logFailure(UUID death, Throwable failure) {
        NotBounties.getInstance().getLogger().log(Level.WARNING, "NPC bounty remains pending for " + death, failure);
    }
}
