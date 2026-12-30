package me.jadenp.notbounties.features;

import me.jadenp.notbounties.NotBounties;
import me.jadenp.notbounties.data.player_data.ImpersistentPlayerData;
import me.jadenp.notbounties.data.Whitelist;
import me.jadenp.notbounties.data.player_data.PlayerData;
import me.jadenp.notbounties.features.challenges.ChallengeManager;
import me.jadenp.notbounties.features.settings.immunity.ImmunityManager;
import me.jadenp.notbounties.features.settings.integrations.external_api.LocalTime;
import me.jadenp.notbounties.features.settings.integrations.external_api.PlaceholderAPIClass;
import me.jadenp.notbounties.features.settings.money.NumberFormatting;
import me.jadenp.notbounties.ui.gui.GUI;
import me.jadenp.notbounties.ui.gui.PlayerGUInfo;
import me.jadenp.notbounties.ui.gui.display_items.PlayerItem;
import me.jadenp.notbounties.utils.DataManager;
import me.jadenp.notbounties.utils.LoggedPlayers;
import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;

import static me.jadenp.notbounties.features.settings.integrations.external_api.LocalTime.formatTime;

public class Messages {

    public static void log(Logger logger, Level level, String message, MessageContext context) {
        parse(message, context).thenAccept(parsed -> NotBounties.getServerImplementation().global().run(() -> logger.log(level, parsed)));
    }

    public static void send(CommandSender sender, List<String> messages, MessageContext context) {
        parse(messages, context).thenAccept(parsed -> {
            if (sender instanceof Player player) {
                NotBounties.getServerImplementation().entity(player).run(() -> parsed.forEach(sender::sendMessage));
            } else {
                NotBounties.getServerImplementation().global().run(() -> parsed.forEach(sender::sendMessage));
            }
        });
    }

    public static void send(CommandSender sender, String message, MessageContext context) {
        parse(message, context).thenAccept(parsed -> {
            if (sender instanceof Player player) {
                NotBounties.getServerImplementation().entity(player).run(() -> player.sendMessage(parsed));
            } else {
                NotBounties.getServerImplementation().global().run(() -> sender.sendMessage(parsed));
            }
        });
    }

    public static void sendActionBar(Player player, String message, MessageContext context) {
        getTextComponent(message, context).thenAccept(
                parsed -> NotBounties.getServerImplementation().entity(player).run(
                        () -> player.spigot().sendMessage(ChatMessageType.ACTION_BAR, parsed)
                )
        );
    }

    public static CompletableFuture<ItemStack> setItemText(@NotNull ItemStack itemStack, String displayName, List<String> lore, MessageContext context) {
        List<CompletableFuture<String>> lines = new java.util.ArrayList<>();
        if (displayName != null) {
            lines.add(parse(displayName, context));
        }
        if (lore != null) {
            lore.forEach(s -> lines.add(parse(s, context)));
        }
        return CompletableFuture.allOf(lines.toArray(new CompletableFuture[0])).thenApply(v -> {
            ItemMeta meta = itemStack.getItemMeta();
            if (meta == null) {
                return itemStack;
            }
            if (displayName != null) {
                meta.setDisplayName(lines.removeFirst().join());
            }
            if (lore != null) {
                List<String> newLore = lines.stream().map(CompletableFuture::join).toList();
                meta.setLore(newLore);
            }
            itemStack.setItemMeta(meta);
            return itemStack;
        });
    }

    public static CompletableFuture<TextComponent> getTextComponent(String message, MessageContext context) {
        return parse(message, context).thenApply(msg -> {
            TextComponent textComponent;
            try {
                textComponent = (TextComponent) TextComponent.fromLegacy(msg);
            } catch (Exception | NoSuchMethodError e) {
                // not using a version that supports fromLegacy
                textComponent = new TextComponent(msg);
            }
            return textComponent;
        });
    }

    @FunctionalInterface
    public interface ExcludePlayersOperation {
        boolean isExcluded(Player player);
    }

    /**
     * Broadcast a message to the server.
     * Players with {@link PlayerData.BroadcastSettings} set to DISABLE will not get this message.
     *
     * @param message   Message to broadcast.
     * @param operation Players to exclude from the broadcast.
     */
    public static void broadcastMessage(String message, MessageContext context, @Nullable ExcludePlayersOperation operation) {
        parse(message, context).thenAccept(parsedMessage -> NotBounties.getServerImplementation().global().run(() -> {
            Bukkit.getConsoleSender().sendMessage(parsedMessage);
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (operation == null || !operation.isExcluded(p)) {
                    DataManager.getPlayerDataAsync(p.getUniqueId()).thenAccept(playerData -> {
                        if (playerData.getBroadcastSettings() != PlayerData.BroadcastSettings.DISABLE) {
                            NotBounties.getServerImplementation().entity(p).run(() -> p.sendMessage(parsedMessage));
                        }
                    });
                }
            }
        }));

    }

    public static CompletableFuture<List<String>> parse(List<String> messages, MessageContext context) {
        List<CompletableFuture<String>> futures = new ArrayList<>();
        for (String message : messages) {
            futures.add(parse(message, context));
        }
        return CompletableFuture.supplyAsync(() -> futures.stream().map(CompletableFuture::join).toList());
    }

    public static CompletableFuture<String> parse(String message, MessageContext context) {
        if (message == null) {
            return CompletableFuture.completedFuture("");
        }

        return CompletableFuture.supplyAsync(() -> {


        MessageContext safeContext = context == null ? MessageContext.builder().build() : context;
        String parsed = safeContext.isAddPrefix() ? LanguageOptions.getMessage("prefix") + message : message;

        for (var entry : safeContext.getPlaceholders().entrySet()) {
            parsed = parsed.replace("{" + entry.getKey() + "}", entry.getValue());
        }

        parsed = parseConstants(parsed);

        if (safeContext.getTime() != null && safeContext.getTimeFormat() != null && parsed.contains("{time}")) {
            parsed = parsed.replace("{time}", formatTime(safeContext.getTime(), safeContext.getTimeFormat(), getPlayer(safeContext.getReceiver())));
        }

        if (safeContext.getAmount() != null) {
            parsed = parsed.replace("{amount}", NumberFormatting.getCurrencyPrefix() + NumberFormatting.formatNumber(safeContext.getAmount()) + NumberFormatting.getCurrencySuffix())
                    .replace("{amount_plain}", NumberFormatting.formatNumber(safeContext.getAmount()));
        }

        if (safeContext.getBountyAmount() != null) {
            parsed = parsed.replace("{bounty}", NumberFormatting.getCurrencyPrefix() + NumberFormatting.formatNumber(safeContext.getBountyAmount()) + NumberFormatting.getCurrencySuffix())
                    .replace("{bounty_plain}", NumberFormatting.formatNumber(safeContext.getBountyAmount()));
        }

        if (safeContext.getReceiver() != null) {
            parsed = parseReceiver(parsed, safeContext.getReceiver());
            parsed = parseBounty(parsed, safeContext.getReceiver().getUniqueId()).join();
        }


        // parse for players
        if (safeContext.getPlayer() != null) {
            parsed = parsePlayerName(
                    parsed,
                    new MessagePlayers(
                    LoggedPlayers.getPlayerName(safeContext.getPlayer()),
                    LoggedPlayers.getDisplayName(safeContext.getPlayer()),
                    safeContext.getReceiver() != null ? LoggedPlayers.getPlayerName(safeContext.getReceiver()) : null,
                    safeContext.getReceiver() != null ? LoggedPlayers.getDisplayName(safeContext.getReceiver()) : null,
                    safeContext.getKiller() != null ? LoggedPlayers.getPlayerName(safeContext.getKiller()) : null,
                    safeContext.getKiller() != null ? LoggedPlayers.getDisplayName(safeContext.getKiller()) : null,
                    safeContext.isPlayerPrefix(), safeContext.isPlayerSuffix()
                    )
            );
        } else {
            parsed = parsePlayerName(
                    parsed,
                    new MessagePlayers(
                    safeContext.getPlayerUUID() != null ? LoggedPlayers.getPlayerName(safeContext.getPlayerUUID()) : null,
                    safeContext.getPlayerUUID() != null ? LoggedPlayers.getDisplayName(safeContext.getPlayerUUID()) : null,
                    safeContext.getReceiver() != null ? LoggedPlayers.getPlayerName(safeContext.getReceiver()) : null,
                    safeContext.getReceiver() != null ? LoggedPlayers.getDisplayName(safeContext.getReceiver()) : null,
                    safeContext.getKiller() != null ? LoggedPlayers.getPlayerName(safeContext.getKiller()) : null,
                    safeContext.getKiller() != null ? LoggedPlayers.getDisplayName(safeContext.getKiller()) : null,
                    safeContext.isPlayerPrefix(), safeContext.isPlayerSuffix()
                    )
            );
        }

        parsed = parsePlayerData(parsed, safeContext.getPlayerUUID()).join();

        // papi parse
        if (ConfigOptions.getIntegrations().isPapiEnabled() && safeContext.isParsePapi()) {
            parsed = new PlaceholderAPIClass().parse(safeContext.getReceiver(), parsed);
        }

        return LanguageOptions.color(parsed);
        });
    }

    private static String parseReceiver(String str, @NotNull OfflinePlayer receiver) {
        if (str.contains("{balance}"))
            str = str.replace("{balance}", (NumberFormatting.getCurrencyPrefix() + NumberFormatting.formatNumber(NumberFormatting.getBalance(receiver)) + NumberFormatting.getCurrencySuffix()));
        str = str.replace("{sort_type_name}", GUI.getActiveSortTypeName(receiver.getUniqueId()))
                .replace("{sort_type}", GUI.getActiveSortType(receiver.getUniqueId()) + "");
        if (str.contains("{immunity}"))
            str = str.replace("{immunity}", NumberFormatting.formatNumber(ImmunityManager.getImmunity(receiver.getUniqueId()).join()));

        // {sort_type_(gui)} turns into the name of the sort type in the GUI
        while (str.contains("{sort_type_") && str.substring(str.indexOf("{sort_type_")).contains("}")) {
            String stringValue = str.substring(str.indexOf("{sort_type_") + 11, str.indexOf("{sort_type_") + str.substring(str.indexOf("{sort_type_")).indexOf("}"));
            str = str.replace("{sort_type_" + stringValue + "}", GUI.parseSortType(stringValue, ImpersistentPlayerData.get(receiver.getUniqueId()).getGUISortType(stringValue)));
        }

        // parsing for GUI
        if (receiver.isOnline() && GUI.playerInfo.containsKey(receiver.getUniqueId())) {
            PlayerGUInfo info = GUI.playerInfo.get(receiver.getUniqueId());
            str = str.replace("{page}", info.page() + "")
                    .replace("{page_max}", info.maxPage() + "")
                    .replace("{gui}", info.guiType());

            // check for {player<x>}
            while (str.contains("{player") && str.substring(str.indexOf("{player")).contains("}")) {
                String replacement = "";
                String slotString = str.substring(str.indexOf("{player") + 7, str.substring(str.indexOf("{player")).indexOf("}") + str.substring(0, str.indexOf("{player")).length());
                try {
                    int slot = Integer.parseInt(slotString);
                    if (info.displayItems().size() > slot-1 && info.displayItems().get(slot-1) instanceof PlayerItem playerItem) {
                        replacement = playerItem.getName();
                    }
                } catch (NumberFormatException e) {
                    Bukkit.getLogger().warning("Error getting player in command: \n" + str);
                }
                str = str.replace(("{player" + slotString + "}"), (replacement));
            }
        }

        return str;
    }

    private static String parseConstants(String str) {
        return str.replace("{next_challenges}", formatTime(ChallengeManager.getNextChallengeChange() - System.currentTimeMillis(), LocalTime.TimeFormat.RELATIVE))
                .replace("{min_bounty}", (NumberFormatting.getValue(ConfigOptions.getMoney().getMinBounty())))
                .replace("{c_prefix}", (NumberFormatting.getCurrencyPrefix()))
                .replace("{c_suffix}", (NumberFormatting.getCurrencySuffix()))
                .replace("{whitelist_cost}", NumberFormatting.getCurrencyPrefix() + NumberFormatting.formatNumber(Whitelist.getCost()) + NumberFormatting.getCurrencySuffix())
                .replace("{tax}", (NumberFormatting.formatNumber(ConfigOptions.getMoney().getBountyTax() * 100)))
                .replace("{buy_back_interest}", (NumberFormatting.formatNumber(ConfigOptions.getMoney().getBuyOwnCostMultiply() * 100)))
                .replace("{permanent_cost}", (NumberFormatting.getCurrencyPrefix() + NumberFormatting.formatNumber(ImmunityManager.getPermanentCost()) + NumberFormatting.getCurrencySuffix()))
                .replace("{scaling_ratio}", (NumberFormatting.formatNumber(ImmunityManager.getScalingRatio())))
                .replace("{time_immunity}", (formatTime((long) (ImmunityManager.getTime() * 1000L), LocalTime.TimeFormat.RELATIVE)));
    }

    private static final String[] playerDataPlaceholders = {"{whitelist", "{mode}", "{mode_raw}", "{notification}"};
    private static CompletableFuture<String> parsePlayerData(String str, UUID playerUUID) {
        if (playerUUID == null || Arrays.stream(playerDataPlaceholders).noneMatch(str::contains)) {
            return CompletableFuture.completedFuture(str);
        }
        final String temp = str;
        return DataManager.getPlayerDataAsync(playerUUID).thenApply(playerData -> {
            String parsed = temp;
            Whitelist whitelist = playerData.getWhitelist();
            String mode = whitelist.isBlacklist() ? "Blacklist" : "Whitelist";
            String notification = playerData.getBroadcastSettings().toString();
            parsed = parsed.replace("{whitelist}", (whitelist.toString()))
                    .replace("{mode}", mode).replace("{mode_raw}", (Boolean.toString(!whitelist.isBlacklist())))
                    .replace("{notification}", notification);
            // {whitelist2} turns into the name of the second player in the receiver's whitelist
            while (parsed.contains("{whitelist") && parsed.substring(parsed.indexOf("{whitelist")).contains("}")) {
                int num;
                String stringValue = parsed.substring(parsed.indexOf("{whitelist") + 10, parsed.indexOf("{whitelist") + parsed.substring(parsed.indexOf("{whitelist")).indexOf("}"));
                try {
                    num = Integer.parseInt(stringValue);
                } catch (NumberFormatException e) {
                    parsed = parsed.replace("{whitelist" + stringValue + "}", "<Error>");
                    continue;
                }
                if (num < 1)
                    num = 1;
                if (whitelist.getList().size() > num)
                    parsed = parsed.replace("{whitelist" + stringValue + "}", "");
                else
                    parsed = parsed.replace("{whitelist" + stringValue + "}", LoggedPlayers.getPlayerName(whitelist.getList().last()));
            }
            return parsed;
        });
    }

    private static final String[] bountyPlaceholders = {
            "{min_expire}",
            "{max_expire}",
            "{bounty}",
            "{bounty_value}",
            "{cost}",
            "{bounty_currency}",
            "{bounty_item_values}",
            "{bounty_items}"
    };
    private static CompletableFuture<String> parseBounty(String str, UUID bountyUUID) {
        if (bountyUUID == null || Arrays.stream(bountyPlaceholders).noneMatch(str::contains)) {
            return CompletableFuture.completedFuture(str);
        }
        final String temp = str;
        return DataManager.getBountyAsync(bountyUUID).thenApplyAsync(bounty -> {
            String parsed = temp;
            if (bounty != null) {
                parsed = parsed.replace("{min_expire}", (formatTime(BountyExpire.getLowestExpireTime(bounty), LocalTime.TimeFormat.RELATIVE)))
                        .replace("{max_expire}", (formatTime(BountyExpire.getHighestExpireTime(bounty), LocalTime.TimeFormat.RELATIVE)))
                        .replace("{bounty}", NumberFormatting.getCurrencyPrefix() + NumberFormatting.formatNumber(bounty.getTotalDisplayBounty()) + NumberFormatting.getCurrencySuffix())
                        .replace("{cost}", NumberFormatting.getCurrencyPrefix() + NumberFormatting.formatNumber(bounty.getTotalDisplayBounty()) + NumberFormatting.getCurrencySuffix())
                        .replace("{bounty_value}", NumberFormatting.getValue(bounty.getTotalDisplayBounty()) )
                        .replace("{bounty_currency}", NumberFormatting.getValue(bounty.getTotalBounty()));
                if (parsed.contains("{bounty_item")) {
                    List<ItemStack> items = bounty.getTotalItemBountyAsync().join();
                    parsed = parsed
                            .replace("{bounty_item_values}", NumberFormatting.formatNumber(NumberFormatting.getTotalValue(items)))
                            .replace("{bounty_items}", NumberFormatting.listItems(items, ':'));
                }
            } else {
                parsed = str.replace("{min_expire}", "")
                        .replace("{max_expire}", "");
            }
            return parsed;
        });
    }

    private static String firstNonNull(String... values) {
        for (String value : values) {
            if (value != null) {
                return value;
            }
        }

        return null;
    }

    private record MessagePlayers(String playerName, String playerDisplayName, String receiverName, String receiverDisplayName, String killerName, String killerDisplayName, boolean prefix, boolean suffix) {}

    private static String parsePlayerName(String str, MessagePlayers messagePlayers) {
        String nameFallback = firstNonNull(
                messagePlayers.playerName,
                messagePlayers.receiverName,
                messagePlayers.killerName,
                messagePlayers.playerDisplayName,
                messagePlayers.receiverDisplayName,
                messagePlayers.killerDisplayName
        );

        if (nameFallback == null) {
            return str;
        }

        String playerName = firstNonNull(messagePlayers.playerName, nameFallback);
        String receiverName = firstNonNull(messagePlayers.receiverName, nameFallback);
        String killerName = firstNonNull(messagePlayers.killerName, nameFallback);

        String playerDisplayName = firstNonNull(messagePlayers.playerDisplayName, nameFallback);
        String receiverDisplayName = firstNonNull(messagePlayers.receiverDisplayName, nameFallback);
        String killerDisplayName = firstNonNull(messagePlayers.killerDisplayName, nameFallback);

        if (playerName == null || receiverName == null || playerDisplayName == null || receiverDisplayName == null) {
            // should never happen, but just in case
            return str;
        }

        if (messagePlayers.prefix) {
            final String prefix = LanguageOptions.getMessage("player-prefix");
            playerName = prefix + playerName;
            playerDisplayName = prefix + playerDisplayName;
            receiverName = prefix + receiverName;
            receiverDisplayName = prefix + receiverDisplayName;
            killerName = prefix + killerName;
            killerDisplayName = prefix + killerDisplayName;
        }
        if (messagePlayers.suffix) {
            final String suffix = LanguageOptions.getMessage("player-suffix");
            playerName = playerName + suffix;
            playerDisplayName = playerDisplayName + suffix;
            receiverName = receiverName + suffix;
            receiverDisplayName = receiverDisplayName + suffix;
            killerName = killerName + suffix;
            killerDisplayName = killerDisplayName + suffix;
        }

        return str.replace("{player}", playerName).replace("{player_displayname}", playerDisplayName)
                .replace("{viewer}", playerName).replace("{viewer_displayname}", playerDisplayName)
                .replace("{receiver}", receiverName).replace("{receiver_displayname}", receiverDisplayName)
                .replace("{killer}", killerName).replace("{killer_displayname}", killerDisplayName);

    }

    private static org.bukkit.entity.Player getPlayer(OfflinePlayer offlinePlayer) {
        return offlinePlayer != null ? offlinePlayer.getPlayer() : null;
    }
}
