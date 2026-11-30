package me.jadenp.notbounties.features.settings.integrations.external_api;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import me.jadenp.notbounties.data.Bounty;
import me.jadenp.notbounties.Leaderboard;
import me.jadenp.notbounties.NotBounties;
import me.jadenp.notbounties.data.player_data.ImpersistentPlayerData;
import me.jadenp.notbounties.data.player_data.PlayerData;
import me.jadenp.notbounties.features.*;
import me.jadenp.notbounties.ui.gui.GUI;
import me.jadenp.notbounties.utils.DataManager;
import me.jadenp.notbounties.utils.LoggedPlayers;
import me.jadenp.notbounties.features.challenges.ChallengeManager;
import me.jadenp.notbounties.features.settings.display.WantedTags;
import me.jadenp.notbounties.features.settings.auto_bounties.TimedBounties;
import me.jadenp.notbounties.features.settings.databases.BountySortType;
import me.jadenp.notbounties.features.settings.money.NumberFormatting;
import me.jadenp.notbounties.data.Whitelist;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.jetbrains.annotations.NotNull;
import org.jspecify.annotations.NonNull;

import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

public class BountyExpansion extends PlaceholderExpansion {

    private final Cache<PlaceholderCacheKey, String> placeholderCache = CacheBuilder.newBuilder()
            .expireAfterWrite(1, TimeUnit.SECONDS)
            .maximumSize(1000)
            .build();

    private enum PlaceholderFormat {
        DEFAULT(""),
        FULL("_full"),
        FORMATTED("_formatted"),
        VALUE("_value"),
        NAME("_name"),
        RANK("_rank"),
        DISPLAY_NAME("_displayname"),
        MIN_EXPIRE("_min_expire"),
        MAX_EXPIRE("_max_expire"),
        SEEN("_seen");

        private final String suffix;

        PlaceholderFormat(String suffix) {
            this.suffix = suffix;
        }

        public String getSuffix() {
            return suffix;
        }
    }

    @Override
    public @NotNull String getAuthor() {
        return "Not_Jaden";
    }

    @Override
    public @NotNull String getIdentifier() {
        return "notbounties";
    }

    @Override
    public @NotNull String getVersion() {
        return NotBounties.getInstance().getDescription().getVersion();
    }

    @Override
    public boolean persist() {
        return true; // This is required or else PlaceholderAPI will unregister the Expansion on reload
    }

    /**
     * Add "_formatted" to the end to add the currency prefix and suffix.
     * Add "_full" to the end of leaderboard to add what the stat is about.
     * Add "_value" to the end of leaderboard to get the raw value.
     * Add "_name" to the end of top placeholder to get the name of the player in that position.
     * Add "_displayname" to the end of top placeholder to get the display name of the player in that position.
     * Add "_min_expire" to the end of top placeholder to get the lowest expiry time of the bounty in that position.
     * Add "_max_expire" to the end of top placeholder to get the highest expiry time of the bounty in that position.
     * <p>%notbounties_bounty%</p>
     * <p>%notbounties_bounty_rank%</p>
     * <p>%notbounties_total%</p>
     * <p>%notbounties_(all/kills/claimed/deaths/set/immunity/current)%</p>
     * <p>%notbounties_top_[x]_(all/kills/claimed/deaths/set/immunity/current)%</p>
     * <p>%notbounties_wanted%</p> Wanted tag
     * <p>%notbounties_notification%</p> Bounty broadcast -> EXTENDED, SHORT, or DISABLED
     * <p>%notbounties_mode%</p> Whitelist/Blacklist
     * <p>%notbounties_timed_bounty%</p>
     * <p>%notbounties_challenge_[x/time]%</p>
     * <p>%notbounties_current_page%</p>
     * <p>%notbounties_total_pages%</p>
     * <p>%notbounties_sort(_gui)%</p>
     * <p>%notbounties_sort_name(_gui)%</p>
     * @Depricated <p>%notbounties_bounties_claimed%</p>
     * <p>%notbounties_bounties_set%</p>
     * <p>%notbounties_bounties_received%</p>
     * <p>%notbounties_immunity_spent%</p>
     * <p>%notbounties_all_time_bounty%</p>
     * <p>%notbounties_currency_gained%</p>
     */

    @Override
    public String onRequest(OfflinePlayer player, @NonNull String params) {
        String special = parseSpecialPlaceholder(player, params);

        if (special != null) {
            return special;
        }

        ParsedPlaceholder parsed = parsePlaceholder(params);

        if (parsed == null) {
            return null;
        }

        if (parsed.base.equals("bounty")) {
            return parseBounty(player, parsed, params);
        }

        // what remains now should only be leaderboards in base

        return parseLeaderboard(player, parsed, params);
    }

    private String getCachedOrCompute(UUID uuid, String params, Supplier<String> supplier) {
        PlaceholderCacheKey key = new PlaceholderCacheKey(uuid, params.toLowerCase(Locale.ROOT));
        String cached = placeholderCache.getIfPresent(key);
        if (cached != null) {
            return cached;
        }
        String result = supplier.get();
        if (result != null) {
            placeholderCache.put(key, result);
        }
        return result;
    }

    private String parseLeaderboard(OfflinePlayer player, ParsedPlaceholder parsed, String params) {
        if (!parsed.isTop() && player == null)
            return "";
        UUID cacheUuid = parsed.isTop() ? null : player.getUniqueId();
        return getCachedOrCompute(cacheUuid, params, () -> {
            Leaderboard leaderboard;
            try {
                leaderboard = Leaderboard.valueOf(parsed.base.toUpperCase());
            } catch (IllegalArgumentException e) {
                leaderboard = Leaderboard.CURRENT;
            }

            UUID uuid;
            double amount;
            OfflinePlayer parser;

            if (parsed.isTop()) {
                Map<UUID, Double> stat = leaderboard.getTop(parsed.rank - 1, 1).join();
                if (stat.isEmpty())
                    return "";
                Map.Entry<UUID, Double> entry = stat.entrySet().iterator().next();
                uuid = entry.getKey();
                amount = entry.getValue();
                parser = Bukkit.getOfflinePlayer(uuid);
            } else {
                uuid = player.getUniqueId();
                amount = 0;
                parser = player;
            }

            return switch (parsed.format) {
                case FULL -> Messages.parse(leaderboard.getStatMsg(true).replace("{amount}", (leaderboard.getFormattedStat(uuid).join())), MessageContext.builder().withPrefix(false).receiver(parser).build()).join();
                case FORMATTED -> Messages.parse(leaderboard.getFormattedStat(uuid).join(), MessageContext.builder().withPrefix(false).receiver(parser).build()).join();
                case VALUE -> NumberFormatting.getValue(leaderboard.getStat(uuid).join());
                case NAME -> LoggedPlayers.getPlayerName(parser);
                case DISPLAY_NAME -> LoggedPlayers.getDisplayName(parser);
                case RANK -> {
                    if (parsed.isTop()) yield NumberFormatting.formatNumber(parsed.rank);
                    yield NumberFormatting.formatNumber(leaderboard.getRank(uuid).join());
                }
                case MIN_EXPIRE -> LocalTime.formatTime(BountyExpire.getLowestExpireTime(DataManager.getBountyAsync(uuid).join()), LocalTime.TimeFormat.RELATIVE);
                case MAX_EXPIRE -> LocalTime.formatTime(BountyExpire.getHighestExpireTime(DataManager.getBountyAsync(uuid).join()), LocalTime.TimeFormat.RELATIVE);
                case SEEN -> {
                    PlayerData playerData = DataManager.getPlayerDataAsync(uuid).join();
                    yield LocalTime.formatTime(System.currentTimeMillis() - playerData.getLastSeen(), LocalTime.TimeFormat.RELATIVE);
                }
                default -> {
                    if (parsed.isTop()) {
                        yield Leaderboard.parseBountyTopString(parsed.rank, LoggedPlayers.getPlayerName(parser), amount, leaderboard.isMoney(), parser);
                    } else {
                        yield NumberFormatting.formatNumber(leaderboard.getStat(player.getUniqueId()).join());
                    }
                }
            };
        });
    }

    private String parseBounty(OfflinePlayer player, ParsedPlaceholder parsed, String params) {
        if (player == null)
            return "";
        return getCachedOrCompute(player.getUniqueId(), params, () -> switch (parsed.format) {
            case RANK -> {
                long rank = DataManager.getBountyRank(player.getUniqueId(), BountySortType.HIGHEST).join();
                if (rank == -1)
                    yield Messages.parse(LanguageOptions.getMessage("unranked"), MessageContext.builder().withPrefix(false).receiver(player).build()).join();
                yield NumberFormatting.formatNumber(rank);
            }
            case FORMATTED -> {
                Bounty bounty = DataManager.getBountyAsync(player.getUniqueId()).join();
                double amount = bounty != null ? bounty.getTotalDisplayBounty() : 0;
                yield LanguageOptions.color
                        (NumberFormatting.getCurrencyPrefix()
                        + NumberFormatting.formatNumber(amount)
                        + NumberFormatting.getCurrencySuffix());
            }
            case NAME -> LoggedPlayers.getPlayerName(player.getUniqueId());
            case DISPLAY_NAME -> LoggedPlayers.getDisplayName(player.getUniqueId());
            case MIN_EXPIRE -> {
                Bounty bounty = DataManager.getBountyAsync(player.getUniqueId()).join();
                yield LocalTime.formatTime(BountyExpire.getLowestExpireTime(bounty), LocalTime.TimeFormat.RELATIVE);
            }
            case MAX_EXPIRE -> {
                Bounty bounty = DataManager.getBountyAsync(player.getUniqueId()).join();
                yield LocalTime.formatTime(BountyExpire.getHighestExpireTime(bounty), LocalTime.TimeFormat.RELATIVE);
            }
            case SEEN -> {
                PlayerData playerData = DataManager.getPlayerDataAsync(player.getUniqueId()).join();
                yield LocalTime.formatTime(System.currentTimeMillis() - playerData.getLastSeen(), LocalTime.TimeFormat.RELATIVE);
            }
            default -> {
                Bounty bounty = DataManager.getBountyAsync(player.getUniqueId()).join();
                double amount = bounty != null ? bounty.getTotalDisplayBounty() : 0;
                yield NumberFormatting.getValue(amount);
            }
        });
    }

    public String parseSpecialPlaceholder(OfflinePlayer player, String params) {
        if (params.equalsIgnoreCase("current_page")) {
            if (player != null && GUI.playerInfo.containsKey(player.getUniqueId())) {
                return GUI.playerInfo.get(player.getUniqueId()).page() + "";
            }
            return "";
        }
        if (params.equalsIgnoreCase("total_pages")) {
            if (player != null && GUI.playerInfo.containsKey(player.getUniqueId())) {
                return GUI.playerInfo.get(player.getUniqueId()).maxPage() + "";
            }
            return "";
        }
        if (params.equalsIgnoreCase("timed_bounty")) {
            if (player == null)
                return "";
            return getCachedOrCompute(player.getUniqueId(), params, () -> {
                Bounty bounty = DataManager.getBountyAsync(player.getUniqueId()).join();
                if (bounty != null && TimedBounties.isMaxed(bounty.getTotalDisplayBounty()))
                    // maxed out, cant get any higher
                    return "";
                long next = TimedBounties.getUntilNextBounty(player.getUniqueId());
                if (next == -1)
                    return "";
                return LocalTime.formatTime(next, LocalTime.TimeFormat.RELATIVE);
            });
        }
        if (params.equalsIgnoreCase("wanted")) {
            if (player == null)
                return "";
            return getCachedOrCompute(player.getUniqueId(), params, () -> {
                Bounty bounty = DataManager.getBountyAsync(player.getUniqueId()).join();
                if (bounty == null)
                    return "";
                return WantedTags.getWantedDisplayText(player);
            });
        }

        if (params.startsWith("total")) {
            if (params.startsWith("total_unique")) {
                // notbounties_total_unique
                return getCachedOrCompute(null, "total_unique", () ->
                        NumberFormatting.formatNumber(ConfigOptions.getDatabases().getConfiguredDatabases().getFirst().getNumUniqueBountiesAsync().join()));
            } else {
                // notbounties_total
                return getCachedOrCompute(null, "total", () ->
                        NumberFormatting.formatNumber(ConfigOptions.getDatabases().getConfiguredDatabases().getFirst().getNumBountiesAsync().join()));
            }
        }

        if (params.startsWith("sort")){
            if (params.equalsIgnoreCase("sort")) {
                if (player == null)
                    return "";
                return GUI.getActiveSortType(player.getUniqueId()) + "";
            }
            if (params.startsWith("sort_name")) {
                if (player == null)
                    return "";
                return getCachedOrCompute(player.getUniqueId(), params, () -> {
                    if (params.equalsIgnoreCase("sort_name")) {
                        return Messages.parse(GUI.getActiveSortTypeName(player.getUniqueId()), MessageContext.builder().withPrefix(false).receiver(player).build()).join();
                    }
                    String guiName = params.substring(9);
                    return Messages.parse(GUI.parseSortType(guiName, ImpersistentPlayerData.get(player.getUniqueId()).getGUISortType(guiName)), MessageContext.builder().withPrefix(false).receiver(player).build()).join();
                });
            } else {
                if (player == null)
                    return "";
                String guiName = params.substring(5);
                return ImpersistentPlayerData.get(player.getUniqueId()).getGUISortType(guiName) + "";
            }
        }
        if (params.startsWith("challenge")) {
            if (params.length() < 11)
                return ChallengeManager.getTimeLeft();
            String challengeParam = params.substring(10);
            if (challengeParam.equalsIgnoreCase("time"))
                return ChallengeManager.getTimeLeft();
            try {
                int index = (int) NumberFormatting.tryParse(challengeParam);
                return ChallengeManager.getChallengeTitle(player, index);
            } catch (NumberFormatException e) {
                return "Placeholder Error";
            }
        }

        if (params.equalsIgnoreCase("notification")) {
            if (player == null)
                return "";
            return getCachedOrCompute(player.getUniqueId(), params, () ->
                    DataManager.getPlayerDataAsync(player.getUniqueId()).join().getBroadcastSettings() + "");
        }

        if (params.equalsIgnoreCase("mode")) {
            if (player == null)
                return "";
            return getCachedOrCompute(player.getUniqueId(), params, () -> {
                Whitelist whitelist = DataManager.getPlayerDataAsync(player.getUniqueId()).join().getWhitelist();
                return whitelist.isBlacklist() ? "Blacklist" : "Whitelist";
            });
        }

        return null;
    }


    private ParsedPlaceholder parsePlaceholder(String params) {

        ExtractedFormat extractedFormat = extractFormat(params.toLowerCase(Locale.ROOT));

        int rank = 0;

        String base = extractedFormat.base;

        if (base.startsWith("top_")) {
            String remainder = base.substring(4);
            int separator = remainder.indexOf('_');

            String rankString = separator == -1 ? remainder : remainder.substring(0, separator);

            try {
                rank = Math.max(1, Integer.parseInt(rankString));
            } catch (NumberFormatException e) {
                return null;
            }

            base = separator == -1
                    ? "current"
                    : remainder.substring(separator + 1);
        }

        return new ParsedPlaceholder(base, extractedFormat.format, rank);
    }

    private static ExtractedFormat extractFormat(String params) {
        for (PlaceholderFormat format : PlaceholderFormat.values()) {
            String suffix = format.getSuffix();

            if (!suffix.isEmpty() && params.endsWith(suffix)) {
                return new ExtractedFormat(
                        params.substring(0, params.length() - suffix.length()),
                        format
                );
            }
        }

        return new ExtractedFormat(
                params,
                PlaceholderFormat.DEFAULT
        );
    }

    private record ExtractedFormat(String base, PlaceholderFormat format) {}

    private record ParsedPlaceholder(String base, PlaceholderFormat format, int rank) {
        public boolean isTop() {
            return rank > 0;
        }
    }

    private record PlaceholderCacheKey(UUID uuid, String params) {}

}