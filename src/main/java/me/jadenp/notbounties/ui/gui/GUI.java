package me.jadenp.notbounties.ui.gui;

import me.jadenp.notbounties.data.Bounty;
import me.jadenp.notbounties.Leaderboard;
import me.jadenp.notbounties.NotBounties;
import me.jadenp.notbounties.data.Setter;
import me.jadenp.notbounties.data.player_data.ImpersistentPlayerData;
import me.jadenp.notbounties.data.player_data.PlayerData;
import me.jadenp.notbounties.features.settings.databases.BountySortType;
import me.jadenp.notbounties.features.settings.databases.DatabaseOperation;
import me.jadenp.notbounties.features.settings.databases.Databases;
import me.jadenp.notbounties.features.settings.databases.VoidDatabaseOperation;
import me.jadenp.notbounties.features.settings.display.BountyHunt;
import me.jadenp.notbounties.features.settings.immunity.ImmunityManager;
import me.jadenp.notbounties.features.settings.money.ExcludedItemException;
import me.jadenp.notbounties.features.settings.money.NumberFormatting;
import me.jadenp.notbounties.ui.gui.bedrock.BedrockGUI;
import me.jadenp.notbounties.ui.gui.bedrock.BedrockGUIOptions;
import me.jadenp.notbounties.ui.gui.display_items.*;
import me.jadenp.notbounties.utils.BountyManager;
import me.jadenp.notbounties.utils.DataManager;
import me.jadenp.notbounties.utils.LoggedPlayers;
import me.jadenp.notbounties.data.Whitelist;
import me.jadenp.notbounties.features.challenges.ChallengeManager;
import me.jadenp.notbounties.features.*;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.api.chat.hover.content.Text;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.components.CustomModelDataComponent;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

import static me.jadenp.notbounties.features.ConfigOptions.runGUIPluginCommand;
import static me.jadenp.notbounties.features.ConfigOptions.saveConfigurationSection;

public class GUI implements Listener {

    public static final Map<UUID, PlayerGUInfo> playerInfo = new HashMap<>();
    private static final Map<UUID, Long> lastPageSwitch = new HashMap<>();
    private static final Map<String, GUIOptions> customGuis = new HashMap<>();
    private static final String[] allowedPausedGUIs = new String[]{"bounty-gui", "leaderboard", "view-bounty", "selection-gui"};
    private static final String GENERAL_CURRENCY_ITEM_NAME = "general-currency-item";
    private static final Map<String, CustomItem> customItems = new HashMap<>();
    private static long GUI_TIMEOUT_MS = 1000L;

    public static void loadConfiguration(YamlConfiguration guiConfig) throws IOException {
        NotBounties bounties = NotBounties.getInstance();
        boolean guiChanges = false;

        customItems.clear();


        if (!guiConfig.isSet("set-whitelist")) {
            guiConfig.set("set-whitelist.sort-type", 3);
            guiConfig.set("set-whitelist.size", 54);
            guiConfig.set("set-whitelist.gui-name", "&d&lSelect &7&lWhitelisted &9&lPlayers");
            guiConfig.set("set-whitelist.add-page", false);
            guiConfig.set("set-whitelist.remove-page-items", true);
            guiConfig.set("set-whitelist.player-slots", Collections.singletonList("0-44"));
            guiConfig.set("set-whitelist.head-name", "&e&l{player}");
            guiConfig.set("set-whitelist.head-lore", Arrays.asList("", "&6Immunity: {amount}", "&7Click to toggle whitelist", ""));
            guiConfig.set("set-whitelist.layout.1.item", "fill");
            guiConfig.set("set-whitelist.layout.1.slot", "45-53");
            guiConfig.set("set-whitelist.layout.2.item", "return");
            guiConfig.set("set-whitelist.layout.2.slot", "49");
            guiConfig.set("set-whitelist.layout.3.item", "next");
            guiConfig.set("set-whitelist.layout.3.slot", "53");
            guiConfig.set("set-whitelist.layout.4.item", "back");
            guiConfig.set("set-whitelist.layout.4.slot", "45");
            guiConfig.set("set-whitelist.layout.5.item", "add-offline-whitelist");
            guiConfig.set("set-whitelist.layout.5.slot", "51");
            guiConfig.set("set-whitelist.layout.6.item", "reset-whitelist");
            guiConfig.set("set-whitelist.layout.6.slot", "47");
            guiConfig.set("custom-items.add-offline-whitelist.material", "LEVER");
            guiConfig.set("custom-items.add-offline-whitelist.amount", 1);
            guiConfig.set("custom-items.add-offline-whitelist.name", "&7See all players");
            guiConfig.set("custom-items.add-offline-whitelist.commands", Collections.singletonList("[gui] set-whitelist 1 offline"));
            guiConfig.set("custom-items.reset-whitelist.material", "MILK_BUCKET");
            guiConfig.set("custom-items.reset-whitelist.amount", 1);
            guiConfig.set("custom-items.reset-whitelist.name", "&fReset whitelist");
            guiConfig.set("custom-items.reset-whitelist.commands", Arrays.asList("[p] bounty whitelist reset", "[gui] set-whitelist 1"));
            guiChanges = true;
        }
        if (!guiConfig.isSet("confirm-bounty.layout")) {
            guiConfig.set("confirm-bounty.sort-type", 1);
            guiConfig.set("confirm-bounty.size", 54);
            guiConfig.set("confirm-bounty.gui-name", "&6&lBounty Cost: &2{amount_tax}");
            guiConfig.set("confirm-bounty.add-page", false);
            guiConfig.set("confirm-bounty.remove-page-items", true);
            guiConfig.set("confirm-bounty.player-slots", Collections.singletonList("13"));
            guiConfig.set("confirm-bounty.head-name", "&e&lSet bounty of {amount}");
            guiConfig.set("confirm-bounty.head-lore", Arrays.asList("", "&7{player}", ""));
            guiConfig.set("confirm-bounty.layout.1.item", "fill");
            guiConfig.set("confirm-bounty.layout.1.slot", "0-53");
            guiConfig.set("confirm-bounty.layout.2.item", "return-select-price");
            guiConfig.set("confirm-bounty.layout.2.slot", "49");
            guiConfig.set("confirm-bounty.layout.3.item", "false");
            guiConfig.set("confirm-bounty.layout.3.slot", "19-21");
            guiConfig.set("confirm-bounty.layout.4.item", "false");
            guiConfig.set("confirm-bounty.layout.4.slot", "37-39");
            guiConfig.set("confirm-bounty.layout.5.item", "false");
            guiConfig.set("confirm-bounty.layout.5.slot", "28-30");
            guiConfig.set("confirm-bounty.layout.6.item", "yes-bounty");
            guiConfig.set("confirm-bounty.layout.6.slot", "23-25");
            guiConfig.set("confirm-bounty.layout.7.item", "yes-bounty");
            guiConfig.set("confirm-bounty.layout.7.slot", "32-34");
            guiConfig.set("confirm-bounty.layout.8.item", "yes-bounty");
            guiConfig.set("confirm-bounty.layout.8.slot", "41-43");
            guiConfig.set("custom-items.yes-bounty.material", "LIME_STAINED_GLASS_PANE");
            guiConfig.set("custom-items.yes-bounty.amount", 1);
            guiConfig.set("custom-items.yes-bounty.name", "&a&lYes");
            guiConfig.set("custom-items.yes-bounty.commands", Arrays.asList("[p] notbounties {slot13} {page} --confirm", "[close]"));
            guiConfig.set("custom-items.return-set-bounty.material", "WHITE_BED");
            guiConfig.set("custom-items.return-set-bounty.amount", 1);
            guiConfig.set("custom-items.return-set-bounty.name", "&6&lReturn");
            guiConfig.set("custom-items.return-set-bounty.lore", Collections.singletonList("&7Return to player selection"));
            guiConfig.set("custom-items.return-set-bounty.commands", Collections.singletonList("[gui] set-bounty 1"));
            guiConfig.set("custom-items.return-select-price.material", "WHITE_BED");
            guiConfig.set("custom-items.return-select-price.amount", 1);
            guiConfig.set("custom-items.return-select-price.name", "&6&lReturn");
            guiConfig.set("custom-items.return-select-price.lore", Collections.singletonList("&7Return to price selection"));
            guiConfig.set("custom-items.return-select-price.commands", Collections.singletonList("[gui] select-price {page}"));
            guiChanges = true;
        }
        if (!guiConfig.isSet("bounty-item-select")) {
            saveConfigurationSection("gui.yml", guiConfig, "bounty-item-select");
            saveConfigurationSection("gui.yml", guiConfig, "custom-items.yes-bounty-item");
            saveConfigurationSection("gui.yml", guiConfig, "custom-items.cancel");
            guiChanges = true;
        }
        if (!guiConfig.isSet("challenges")) {
            saveConfigurationSection("gui.yml", guiConfig, "challenges");
            guiChanges = true;
        }
        if (!guiConfig.isSet("view-bounty")) {
            saveConfigurationSection("gui.yml", guiConfig, "view-bounty");
            saveConfigurationSection("gui.yml", guiConfig, "custom-items.general-currency-item");
            guiChanges = true;
        }
        if (!guiConfig.isSet("confirm-remove-immunity")) {
            saveConfigurationSection("gui.yml", guiConfig, "confirm-remove-immunity");
            saveConfigurationSection("gui.yml", guiConfig, "custom-items.remove-immunity");
            saveConfigurationSection("gui.yml", guiConfig, "custom-items.yes-remove-immunity");
            saveConfigurationSection("gui.yml", guiConfig, "custom-items.no-setting");
            guiChanges = true;
        }
        if (!guiConfig.isSet("bounty-hunt-player")) {
            saveConfigurationSection("gui.yml", guiConfig, "bounty-hunt-player");
            saveConfigurationSection("gui.yml", guiConfig, "bounty-hunt-time");
            saveConfigurationSection("gui.yml", guiConfig, "custom-items.enter-hunt-time");
            saveConfigurationSection("gui.yml", guiConfig, "custom-items.return-hunt-player");
            guiChanges = true;
        }
        File guiFile = new File(bounties.getDataFolder() + File.separator + "gui.yml");
        if (guiChanges) {
            guiConfig.save(guiFile);
        }
        for (String key : Objects.requireNonNull(guiConfig.getConfigurationSection("custom-items")).getKeys(false)) {
            CustomItem customItem = new CustomItem(Objects.requireNonNull(guiConfig.getConfigurationSection("custom-items." + key)));
            customItems.put(key, customItem);
        }
    }

    public static CustomItem getGeneralCurrencyItem() {
        return customItems.computeIfAbsent(GENERAL_CURRENCY_ITEM_NAME, k -> new CustomItem(Material.SUNFLOWER, 1, Collections.emptyList(), null, "{currency}", new ArrayList<>(), true, true, false, new ArrayList<>(), null));
    }

    public static Map<String, CustomItem> getCustomItems() {
        return customItems;
    }

    public static void setCustomModel(List<Float> customModelData, String itemModel, ItemMeta meta) {
        if (!customModelData.isEmpty()) {
            if (NotBounties.isAboveVersion(21, 4)) {
                CustomModelDataComponent customModelDataComponent = meta.getCustomModelDataComponent();
                customModelDataComponent.setFloats(customModelData);
                meta.setCustomModelDataComponent(customModelDataComponent);
            } else {
                meta.setCustomModelData(customModelData.getFirst().intValue());
            }
        }
        if (NotBounties.isAboveVersion(21, 3) && itemModel != null)
            meta.setItemModel(CustomItem.getItemModel(itemModel));
    }

    public static void addGUI(GUIOptions gui, String name) {
        customGuis.put(name, gui);
    }

    public static GUIOptions getGUI(String guiName) {
        if (customGuis.containsKey(guiName))
            return customGuis.get(guiName);
        Bukkit.getLogger().warning("[NotBounties] Invalid GUI requested: \"" + guiName + "\"");
        Bukkit.getLogger().warning("[NotBounties] Ensure that you have this GUI configured in the plugins/NotBounties/gui.yml file.");
        if (NotBounties.isDebug()) {
            Arrays.stream(Thread.currentThread().getStackTrace()).forEach(stackTraceElement -> NotBounties.debugMessage(stackTraceElement.toString(), true));
        }
        return null;
    }

    public static Set<String> getGUITypes() {
        return customGuis.keySet();
    }

    public static int getMaxBountyItemSlots() {
        if (customGuis.containsKey("bounty-item-select")) {
            return customGuis.get("bounty-item-select").getPlayerSlots().size() - 1;
        }
        return 54;
    }

    // TODO: make page zero indexed

    /**
     * Get the display items for a GUI.
     * @apiNote This method is not meant to be run on the main thread.
     * @param player Player to open the GUI for.
     * @param name Name of the GUI.
     * @param page Page of the GUI.
     * @param data Extra data to pass to the GUI.
     * @return The display items for the GUI.
     */
    public static List<DisplayItem> getGUIValues(Player player, String name, long page, Object[] data) {
        if (Bukkit.isPrimaryThread()) {
            NotBounties.debugMessage("GUI values being loaded on main thread.", true);
            Arrays.stream(Thread.currentThread().getStackTrace()).forEach(stackTraceElement -> NotBounties.debugMessage(stackTraceElement.toString(), true));
        }
        List<DisplayItem> displayItems = new ArrayList<>();
        if (!customGuis.containsKey(name))
            return displayItems;
        GUIOptions gui = customGuis.get(name);
        if (page < 1)
            page = 1;

        boolean online = (data.length == 0 || !(data[0] instanceof String) || !((String) data[0]).equalsIgnoreCase("offline"));
        Set<UUID> onlinePlayers = NotBounties.getNetworkPlayers().keySet();
        int sortType = ImpersistentPlayerData.get(player.getUniqueId()).getGUISortType(name);
        boolean playerHasAdmin = player.hasPermission(NotBounties.getAdminPermission());
        switch (name) {
            case "bounty-gui":
                // public bounties?
                List<Bounty> sortedList = DataManager.getPublicBountiesAsync(BountySortType.values()[Math.clamp(sortType, 0, BountySortType.values().length)], gui.getPlayerSlots().size() * (page-1), gui.getPlayerSlots().size()).join();
                for (int i = 0; i < sortedList.size(); i++) {
                    Bounty bounty = sortedList.get(i);
                    double bountyAmount = (Whitelist.isShowWhitelistedBounties() || playerHasAdmin) ? bounty.getTotalDisplayBounty() : bounty.getTotalDisplayBounty(player);
                    if (bountyAmount > 0) {
                        List<String> additionalLore = GUIClicks.getClickLore(player, ConfigOptions.getMoney().isBuyOwn() && bounty.getUUID().equals(player.getUniqueId()) && player.hasPermission("notbounties.buyown"), (bounty.getTotalDisplayBounty() * ConfigOptions.getMoney().getBuyOwnCostMultiply()));
                        if (bounty.getAllWhitelists().contains(player.getUniqueId()) && Whitelist.isAllowTogglingWhitelist()) {
                            additionalLore.addAll(LanguageOptions.getListMessage("whitelist-notify"));
                        } else if (!bounty.getAllBlacklists().isEmpty() && !bounty.getAllBlacklists().contains(player.getUniqueId()) && Whitelist.isEnabled()) {
                            additionalLore.addAll(LanguageOptions.getListMessage("whitelist-notify"));
                        } else if (Whitelist.isShowWhitelistedBounties() || playerHasAdmin) {
                            // not whitelisted
                            for (Setter setter : bounty.getSetters()) {
                                if (!setter.canClaim(player)) {
                                    additionalLore.addAll(LanguageOptions.getListMessage("not-whitelisted"));
                                    break;
                                }
                            }
                        }
                        if (onlinePlayers.contains(bounty.getUUID())) {
                            displayItems.add(new WhitelistedPlayerItem(bounty.getName(), bounty.getUUID(), bountyAmount, Leaderboard.CURRENT, i, bounty.getLatestUpdate(), additionalLore, ""));
                        } else {
                            displayItems.add(new PlayerItem(bounty.getName(), bounty.getUUID(), bountyAmount, Leaderboard.CURRENT, i, bounty.getLatestUpdate(), additionalLore));
                        }

                    }
                    if (ConfigOptions.isReducePageCalculations() && displayItems.size() > gui.getPlayerSlots().size() * page)
                        break;
                }
                break;
            case "view-bounty":
                if (data.length > 0 && data[0] instanceof UUID uuid) {
                    Bounty viewedBounty = DataManager.getBountyAsync(uuid).join();
                    if (viewedBounty != null) {
                        List<Setter> setters = new ArrayList<>(viewedBounty.getSetters());
                        List<String> additionalLore = playerHasAdmin ? new ArrayList<>(LanguageOptions.getListMessage("admin-edit-lore")) : new ArrayList<>();
                        setters.sort(Comparator.comparing(Setter::getUuid)); // same setters will be next to each other
                        List<ItemStack> concurrentItems = new ArrayList<>();
                        double concurrentAmount = 0;
                        double concurrentDisplay = 0;
                        long latestSet = 0;
                        int settersAdded = 0;
                        for (int i = 0; i < setters.size(); i++) {
                            List<String> whitelistLore = new ArrayList<>();
                            Setter currentSetter = setters.get(i);
                            if (!currentSetter.canClaim(player) && !Whitelist.isShowWhitelistedBounties())
                                continue;

                            if (!currentSetter.getWhitelist().isBlacklist() && !currentSetter.getWhitelist().getList().isEmpty() && currentSetter.getWhitelist().getList().contains(player.getUniqueId()) && Whitelist.isEnabled()) {
                                whitelistLore.addAll(LanguageOptions.getListMessage("whitelist-notify"));
                            } else if (currentSetter.getWhitelist().isBlacklist() && !currentSetter.getWhitelist().getList().isEmpty() && !currentSetter.getWhitelist().getList().contains(player.getUniqueId()) && Whitelist.isEnabled()) {
                                whitelistLore.addAll(LanguageOptions.getListMessage("whitelist-notify"));
                            } else if (Whitelist.isShowWhitelistedBounties() || playerHasAdmin) {
                                // not whitelisted
                                for (Setter setter : viewedBounty.getSetters()) {
                                    if (!setter.canClaim(player)) {
                                        whitelistLore.addAll(LanguageOptions.getListMessage("not-whitelisted"));
                                        break;
                                    }
                                }
                            }
                            List<String> combinedLore = new ArrayList<>(additionalLore);
                            combinedLore.addAll(whitelistLore);
                            concurrentItems.addAll(currentSetter.getItems().join());
                            concurrentAmount += currentSetter.getAmount();
                            concurrentDisplay += currentSetter.getDisplayAmount();
                            if (currentSetter.getTimeCreated() > latestSet)
                                latestSet = currentSetter.getTimeCreated();
                            if (i == setters.size() - 1 || !currentSetter.getUuid().equals(setters.get(i + 1).getUuid())) {
                                // at the end of the list, or next setter is different
                                displayItems.add(new PlayerItem(currentSetter.getName(), currentSetter.getUuid(), concurrentDisplay, Leaderboard.CURRENT, settersAdded++, latestSet, combinedLore)); // add player head item
                                // add items for everything added
                                if (concurrentAmount != 0) {
                                    // add currency

                                    if (NumberFormatting.getCurrency().size() == 1 && !NumberFormatting.shouldUseDecimals()) {
                                        // change material and amount (possible multiple items) to represent a physical item
                                        ItemStack item = getGeneralCurrencyItem().getFormattedItem(player, null, name);
                                        try {
                                            Material material = Material.valueOf(NumberFormatting.getCurrency().getFirst().toUpperCase());
                                            item.setType(material);
                                        } catch (IllegalArgumentException ignored) {
                                            // currency is not a placeholder and isn't a currency
                                        }
                                        // split items into groups of max stack size
                                        float valuePerItem = NumberFormatting.getCurrencyValues().get(NumberFormatting.getCurrency().getFirst());
                                        int stacks = (int) (concurrentAmount / valuePerItem / item.getMaxStackSize());
                                        int remainder = (int) (concurrentAmount / valuePerItem % item.getMaxStackSize());

                                        // add items, ignoring the fact that we are using the unmodified class with a heavily modified item
                                        if (stacks > 0) {
                                            ItemStack parsedItem = item.clone();
                                            parsedItem.setAmount(parsedItem.getMaxStackSize());
                                            ItemMeta meta = parsedItem.getItemMeta();
                                            if (meta != null) {
                                                meta.setDisplayName(meta.getDisplayName().replace("{amount}", NumberFormatting.getCurrencyPrefix() + NumberFormatting.formatNumber(valuePerItem * item.getMaxStackSize()) + NumberFormatting.getCurrencySuffix()));
                                                if (meta.hasLore() && meta.getLore() != null) {
                                                    List<String> lore = meta.getLore();
                                                    meta.setLore(lore.stream().map(string -> Messages.parse(string, MessageContext.builder().amount(valuePerItem * item.getMaxStackSize()).withPrefix(false).receiver(player).build()).join()).toList());
                                                }
                                                parsedItem.setItemMeta(meta);
                                            }
                                            for (int j = 0; j < stacks; j++) {
                                                displayItems.add(new UnmodifiedItem(currentSetter.getUuid(), parsedItem, whitelistLore));
                                            }
                                        }
                                        if (remainder > 0) {
                                            ItemStack parsedItem = item.clone();
                                            parsedItem.setAmount(remainder);
                                            ItemMeta meta = parsedItem.getItemMeta();
                                            if (meta != null) {
                                                meta.setDisplayName(meta.getDisplayName().replace("{amount}", NumberFormatting.getCurrencyPrefix() + NumberFormatting.formatNumber(valuePerItem * remainder) + NumberFormatting.getCurrencySuffix()));
                                                if (meta.hasLore() && meta.getLore() != null) {
                                                    List<String> lore = meta.getLore();
                                                    meta.setLore(lore.stream().map(string -> Messages.parse(string, MessageContext.builder().amount(valuePerItem * remainder).withPrefix(false).receiver(player).build()).join()).toList());
                                                }
                                                parsedItem.setItemMeta(meta);
                                            }
                                            displayItems.add(new UnmodifiedItem(currentSetter.getUuid(), parsedItem, whitelistLore));
                                        }
                                    } else {
                                        // add default currency items
                                        displayItems.add(new CurrencyItem(currentSetter.getUuid(), concurrentAmount, whitelistLore));
                                    }
                                }
                                for (ItemStack item : concurrentItems) {
                                    displayItems.add(new UnmodifiedItem(currentSetter.getUuid(), item, whitelistLore));
                                }
                                // reset concurrent values
                                concurrentItems.clear();
                                concurrentAmount = 0;
                                concurrentDisplay = 0;
                                latestSet = 0;
                            }
                        }
                    }
                }
                break;
            case "leaderboard":
                Leaderboard leaderboard = data.length > 0 && data[0] instanceof Leaderboard board ? board : Leaderboard.ALL;
                int rankIndex = 0;
                for (Map.Entry<UUID, Double> entry : leaderboard.getSortedList(0, gui.getPlayerSlots().size(), sortType).join().entrySet()) {
                    displayItems.add(new PlayerItem(entry.getKey(), entry.getValue(), leaderboard, rankIndex++, System.currentTimeMillis(), new ArrayList<>()));
                }
                break;
            case "set-bounty":
                NotBounties.debugMessage("Viewing Online players: " + online + "  Online: " + onlinePlayers, false);
                    Set<UUID> addedPlayers = new HashSet<>();
                    for (Map.Entry<UUID, Double> entry : Leaderboard.IMMUNITY.getSortedList(0, gui.getPlayerSlots().size(), sortType).join().entrySet()) {
                        if (online && cantSeePlayer(player, onlinePlayers, entry.getKey())) {
                            // skip if offline or vanished
                            continue;
                        }
                        displayItems.add(new PlayerItem(entry.getKey(), entry.getValue(), Leaderboard.IMMUNITY, addedPlayers.size(), System.currentTimeMillis(), new ArrayList<>()));
                        addedPlayers.add(entry.getKey());
                    }
                    if (online) {
                        for (UUID uuid : onlinePlayers) {
                            if (ConfigOptions.isReducePageCalculations() && displayItems.size() > gui.getPlayerSlots().size() * page)
                                break;
                            if (!addedPlayers.contains(uuid) && !cantSeePlayer(player, onlinePlayers, uuid)) {
                                if (checkPermImmunity(uuid)) continue;
                                displayItems.add(new PlayerItem(uuid, 0, Leaderboard.IMMUNITY, addedPlayers.size(), System.currentTimeMillis(), new ArrayList<>()));
                                addedPlayers.add(uuid);
                            }
                        }
                    } else {
                        for (Map.Entry<UUID, String> entry : LoggedPlayers.getLoggedPlayers().entrySet()) {
                            if (ConfigOptions.isReducePageCalculations() && displayItems.size() > gui.getPlayerSlots().size() * page)
                                break;
                            if (!addedPlayers.contains(entry.getKey())) {

                                ImmunityManager.ImmunityType immunityType = ImmunityManager.getAppliedImmunity(entry.getKey(), 69).join();
                                if (immunityType == ImmunityManager.ImmunityType.PERMANENT
                                        || immunityType == ImmunityManager.ImmunityType.GRACE_PERIOD
                                        || immunityType == ImmunityManager.ImmunityType.TIME
                                        || immunityType == ImmunityManager.ImmunityType.NEW_PLAYER) {
                                    // skip if they are immune
                                    continue;
                                }
                                displayItems.add(new PlayerItem(entry.getValue(), entry.getKey(), 0, Leaderboard.IMMUNITY, addedPlayers.size(), System.currentTimeMillis(), new ArrayList<>()));
                                addedPlayers.add(entry.getKey());
                            }
                        }
                    }
                break;
            case "bounty-hunt-player":
                Set<UUID> addedBountyPlayers = new HashSet<>();
                for (Map.Entry<UUID, Double> entry : Leaderboard.CURRENT.getSortedList(0, gui.getPlayerSlots().size(), sortType).join().entrySet()) {
                    if (online && cantSeePlayer(player, onlinePlayers, entry.getKey())) {
                        // skip if offline or vanished
                        continue;
                    }
                    displayItems.add(new PlayerItem(entry.getKey(), entry.getValue(), Leaderboard.IMMUNITY, addedBountyPlayers.size(), System.currentTimeMillis(), new ArrayList<>()));
                    addedBountyPlayers.add(entry.getKey());
                }
                if (online) {
                    for (UUID uuid : onlinePlayers) {
                        if (ConfigOptions.isReducePageCalculations() && displayItems.size() > gui.getPlayerSlots().size() * page)
                            break;
                        if (!addedBountyPlayers.contains(uuid) && !cantSeePlayer(player, onlinePlayers, uuid)) {
                            if (checkPermImmunity(uuid)) continue;
                            displayItems.add(new PlayerItem(uuid, 0, Leaderboard.CURRENT, addedBountyPlayers.size(), System.currentTimeMillis(), new ArrayList<>()));
                            addedBountyPlayers.add(uuid);
                        }
                    }
                } else {
                    for (Map.Entry<UUID, String> entry : LoggedPlayers.getLoggedPlayers().entrySet()) {
                        if (ConfigOptions.isReducePageCalculations() && displayItems.size() > gui.getPlayerSlots().size() * page)
                            break;
                        if (!addedBountyPlayers.contains(entry.getKey())) {

                            ImmunityManager.ImmunityType immunityType = ImmunityManager.getAppliedImmunity(entry.getKey(), 69).join();
                            if (immunityType == ImmunityManager.ImmunityType.PERMANENT
                                    || immunityType == ImmunityManager.ImmunityType.GRACE_PERIOD
                                    || immunityType == ImmunityManager.ImmunityType.TIME
                                    || immunityType == ImmunityManager.ImmunityType.NEW_PLAYER) {
                                // skip if they are immune
                                continue;
                            }
                            displayItems.add(new PlayerItem(entry.getValue(), entry.getKey(), 0, Leaderboard.CURRENT, addedBountyPlayers.size(), System.currentTimeMillis(), new ArrayList<>()));
                            addedBountyPlayers.add(entry.getKey());
                        }
                    }
                }
                break;
            case "set-whitelist":
                List<UUID> playersAdded = new ArrayList<>();
                Whitelist whitelist = DataManager.getPlayerDataAsync(player.getUniqueId()).join().getWhitelist();
                for (UUID uuid : whitelist.getList()) {
                    List<String> additionalLore = whitelist.isBlacklist() ? LanguageOptions.getListMessage("blacklist-lore") : LanguageOptions.getListMessage("whitelist-lore");
                    displayItems.add(new WhitelistedPlayerItem(uuid, Leaderboard.IMMUNITY.getStat(uuid).join(), Leaderboard.IMMUNITY, playersAdded.size(), System.currentTimeMillis(), additionalLore, "&a"));
                    playersAdded.add(uuid);
                }
                for (Map.Entry<UUID, Double> entry : Leaderboard.IMMUNITY.getSortedList(0, gui.getPlayerSlots().size(), sortType).join().entrySet()) {
                    if (!playersAdded.contains(entry.getKey())) {
                        if (online && cantSeePlayer(player, onlinePlayers, entry.getKey())) {
                            // skip if offline or vanished
                            continue;
                        }
                        displayItems.add(new PlayerItem(entry.getKey(), entry.getValue(), Leaderboard.IMMUNITY, playersAdded.size(), System.currentTimeMillis(), new ArrayList<>()));
                        playersAdded.add(entry.getKey());
                    }
                }
                for (Map.Entry<UUID, String> entry : LoggedPlayers.getLoggedPlayers().entrySet()) {
                    if (ConfigOptions.isReducePageCalculations() && playersAdded.size() > gui.getPlayerSlots().size() * page)
                        break;
                    if (!playersAdded.contains(entry.getKey())) {
                        if (online && cantSeePlayer(player, onlinePlayers, entry.getKey())) {
                            // skip if offline or vanished
                            continue;
                        }

                        displayItems.add(new PlayerItem(entry.getValue(), entry.getKey(), 0, Leaderboard.IMMUNITY, playersAdded.size(), System.currentTimeMillis(), new ArrayList<>()));
                        playersAdded.add(entry.getKey());
                    }
                }

                break;
            case "select-price":
                if (data.length > 0 && data[0] instanceof String string) {
                    displayItems.add(new PlayerItem(UUID.fromString(string), page, Leaderboard.CURRENT, 0, System.currentTimeMillis(), new ArrayList<>()));
                } else {
                    displayItems.add(new PlayerItem(player.getName(), player.getUniqueId(), page, Leaderboard.CURRENT, 0, System.currentTimeMillis(), new ArrayList<>()));
                }
                break;
            case "bounty-hunt-time":
                if (data.length > 0 && data[0] instanceof UUID uuid) {
                    displayItems.add(new PlayerItem(uuid, page, Leaderboard.CURRENT, 0, System.currentTimeMillis(), new ArrayList<>()));
                } else {
                    displayItems.add(new PlayerItem(player.getName(), player.getUniqueId(), page, Leaderboard.CURRENT, 0, System.currentTimeMillis(), new ArrayList<>()));
                }
                break;
            case "bounty-item-select":
                UUID uuid3 = data.length > 0 && data[0] instanceof UUID uuid ? uuid : player.getUniqueId();
                double total = 0;
                ItemStack[][] items = data.length > 1 && data[1] instanceof ItemStack[][] itemStacks ? itemStacks : new ItemStack[1][getMaxBountyItemSlots()];
                for (ItemStack[] item : items) {
                    total += NumberFormatting.getTotalValue(Arrays.asList(item));
                }
                displayItems.add(new PlayerItem(uuid3, total, Leaderboard.CURRENT, 0, System.currentTimeMillis(), new ArrayList<>()));
                break;
            case "confirm":
                UUID uuid1 = data.length > 0 && data[0] instanceof UUID uuid ? uuid : player.getUniqueId();
                double price = data.length > 1 && data[1] instanceof Double ? (double) data[1] : 0;
                displayItems.add(new PlayerItem(uuid1, price, Leaderboard.CURRENT, 0, System.currentTimeMillis(), new ArrayList<>()));
                break;
            case "confirm-bounty":
                UUID uuid2 = data.length > 0 && data[0] instanceof UUID uuid ? uuid : player.getUniqueId();
                long price2 = data.length > 1 && data[1] instanceof Long ? (long) data[1] : 0;
                displayItems.add(new PlayerItem(uuid2, price2, Leaderboard.CURRENT, 0, System.currentTimeMillis(), new ArrayList<>()));
                break;
            default:
                break;
        }
        return displayItems;
    }

    /**
     *
     * @apiNote Run asynchronously
     * @param uuid UUID of the player to check
     * @return true if the player is online, false otherwise
     */
    private static boolean checkPermImmunity(UUID uuid) {
        ImmunityManager.ImmunityType immunityType = ImmunityManager.getAppliedImmunity(uuid, 69).join();
        if (immunityType == ImmunityManager.ImmunityType.PERMANENT
                || immunityType == ImmunityManager.ImmunityType.GRACE_PERIOD
                || immunityType == ImmunityManager.ImmunityType.TIME
                || immunityType == ImmunityManager.ImmunityType.NEW_PLAYER) {
            // skip if they would be immune to this bounty regardless of the bounty amount
            NotBounties.debugMessage(uuid + " has immunity.", false);
            return true;
        }
        return false;
    }

    /**
     * Check if a player can see another player.
     * @param guiViewer Player that is viewing the other player.
     * @param onlinePlayers Current online players.
     * @param playerUUID Player to be viewed.
     * @return True if the player is offline, or is vanished.
     */
    private static boolean cantSeePlayer(Player guiViewer, Set<UUID> onlinePlayers, UUID playerUUID) {
        if (!onlinePlayers.contains(playerUUID))
            return true;
        if (NotBounties.getServerVersion() >= 17 && ConfigOptions.isSeePlayerList()) {
            Player player = Bukkit.getPlayer(playerUUID);
            if (player == null)
                return true;
            return !guiViewer.canSee(player);
        }
        return false;
    }

    public static void openGUI(Player player, String name, long page, Object... data) {
        if (NotBounties.isPaused()) {
            boolean allowed = false;
            for (String str : allowedPausedGUIs) {
                if (str.equalsIgnoreCase(name)) {
                    allowed = true;
                    break;
                }
            }
            if (!allowed) {
                if (player.hasPermission(NotBounties.getAdminPermission()))
                    Messages.send(player, LanguageOptions.getMessage("paused"), MessageContext.builder().receiver(player).build());
                return;
            }
        }

        if (!player.hasPermission("notbounties.gui") && !player.hasPermission("notbounties.gui." + name)) {
            Messages.send(player, LanguageOptions.getMessage("no-permission"), MessageContext.builder().receiver(player).build());
            return;
        }

        // check if previously in a GUI
        if (playerInfo.containsKey(player.getUniqueId())) {
            String title = CompatabilityUtils.getTitle(player);
            PlayerGUInfo info = playerInfo.get(player.getUniqueId());
            if (title.equals(info.title()) && !info.guiType().equals(name) && info.guiType().equals("bounty-item-select")) {
                NotBounties.debugMessage("Returning GUI items.", false);
                // titles match
                // return items they have place in the inventory
                // (only works for bounty-item-select)
                returnGUIItems(player, player.getOpenInventory().getTopInventory(), false);
                playerInfo.remove(player.getUniqueId());
            }
        }

        if (page < 1)
            page = 1;

        long finalPage = page;
        NotBounties.getServerImplementation().async().runNow(() -> {
            List<DisplayItem> displayItems = getGUIValues(player, name, finalPage, data);

            if ((ConfigOptions.getIntegrations().isFloodgateEnabled() || ConfigOptions.getIntegrations().isGeyserEnabled()) && NotBounties.isBedrockPlayer(player.getUniqueId()) && BedrockGUI.isEnabled() && BedrockGUI.isGUIEnabled(name)) {
                // open bedrock gui
                BedrockGUI.openGUI(player, name, finalPage, displayItems, data);
            } else {
                // open java gui
                if (!customGuis.containsKey(name)) {
                    NotBounties.debugMessage(player.getName() + " is attempting to open a GUI that doesn't exist: " + name, true);
                    return;
                }
                GUIOptions gui = customGuis.get(name);
                long maxPage = estimateMaxPage(gui.getType(), player, gui.getPlayerSlots().size(), displayItems, data);
                // update page so it will be parsed in text
                if (playerInfo.containsKey(player.getUniqueId())) {
                    playerInfo.computeIfPresent(player.getUniqueId(), (k, info) -> new PlayerGUInfo(finalPage, maxPage, info.guiType(), info.data(), info.displayItems(), info.title()));
                } else {
                    playerInfo.put(player.getUniqueId(), new PlayerGUInfo(finalPage, maxPage, "", new Object[0], Collections.emptyList(), ""));
                }
                String title = createTitle(gui, player, finalPage, maxPage, displayItems, data);
                PlayerGUInfo info = new PlayerGUInfo(finalPage, maxPage, name, data, displayItems, title);
                Inventory inventory = gui.createInventory(player, finalPage, maxPage, displayItems, title, data);
                NotBounties.getServerImplementation().entity(player).run(() -> {
                    boolean guiOpen = playerInfo.containsKey(player.getUniqueId()) && gui.getType().equals(playerInfo.get(player.getUniqueId()).guiType()) && CompatabilityUtils.getTitle(player).equals(playerInfo.get(player.getUniqueId()).title());
                    playerInfo.put(player.getUniqueId(), info);
                    if (guiOpen) {
                        // already has the gui type open - update contents
                        Inventory topInventory = CompatabilityUtils.getTopInventory(player);
                        topInventory.setContents(inventory.getContents());
                        if (NotBounties.getServerVersion() >= 19)
                            CompatabilityUtils.setTitle(player, title);
                    } else {
                        player.openInventory(inventory);
                    }
                    playerInfo.put(player.getUniqueId(), info);
                });

            }
        });


    }

    public static String createTitle(BedrockGUIOptions guiOptions, Player viewer, long page, long maxPage, List<DisplayItem> displayItems, Object[] data) {
        return createTitle(guiOptions.getName(), guiOptions.getType(), maxPage, guiOptions.isAddPage(), viewer, page, displayItems, data);
    }
    private static String createTitle(GUIOptions guiOptions, Player viewer, long page, long maxPage, List<DisplayItem> displayItems, Object[] data) {
        return createTitle(guiOptions.getName(), guiOptions.getType(), maxPage, guiOptions.isAddPage(), viewer, page, displayItems, data);
    }
    private static String createTitle(String name, String type, long maxPage, boolean addPage, Player viewer, long page, List<DisplayItem> displayItems, Object[] data) {
        String title = name;
        if (type.equals("leaderboard") && data.length > 0 && data[0] instanceof String string) {
            try {
                Leaderboard leaderboard = Leaderboard.valueOf(string.toUpperCase());
                title = title.replace("{leaderboard}", leaderboard.toString()).replace("{leaderboard_name}", leaderboard.getDisplayName());
            } catch (IllegalArgumentException ignored) {}
        }
        if (type.equals("view-bounty") && data.length > 0 && data[0] instanceof UUID uuid) {
            double amount = 0;
            Bounty bounty = DataManager.getBountyAsync(uuid).join();
            if (bounty != null) {
                amount = Whitelist.isShowWhitelistedBounties() ? bounty.getTotalDisplayBounty() : bounty.getTotalDisplayBounty(viewer);
            }
            String playerName = LoggedPlayers.getPlayerName(uuid);
            title = title.replace("{player}", playerName)
                    .replace("{amount}", NumberFormatting.getCurrencyPrefix() + NumberFormatting.formatNumber(amount) + NumberFormatting.getCurrencySuffix())
                    .replace("{player_displayname}", LoggedPlayers.getDisplayName(uuid));
        } else {
            for (DisplayItem displayItem : displayItems) {
                if (displayItem instanceof PlayerItem playerItem) {
                    title = playerItem.parseText(title, viewer);
                    break;
                }
            }
        }
        title = title.replace("{page}", (page + ""))
                .replace("{page_max}", (maxPage + ""))
                .replace("%notbounties_current_page%", (page + ""))
                .replace("%notbounties_total_pages%", (maxPage + ""));
        if (addPage)
            title = title + " " + page;
        return Messages.parse(title, MessageContext.builder().withPrefix(false).receiver(viewer).build()).join();
    }

    public static int estimateMaxPage(String type, Player viewer, int numPlayerSlots, List<DisplayItem> displayItems, Object[] data) {
        int maxPage;
        if (type.equals("select-price")) {
            maxPage = (int) NumberFormatting.getBalance(viewer);
        } else if (type.equals("bounty-hunt-time")) {
            maxPage = (int) (NumberFormatting.getBalance(viewer) * BountyHunt.getCostPerMinute());
        } else if (type.equals("confirm-bounty") || type.equals("confirm-remove-immunity") || type.equals("confirm") || type.equals("settings-gui")) {
            maxPage = 1;
        } else if (type.equals("bounty-item-select")) {
            if (data.length > 1 && data[1] instanceof ItemStack[][] itemStacks) {
                maxPage = itemStacks.length;
            } else {
                maxPage = 1;
            }
        } else if (type.equals("bounty-gui")) {
            int numBounties = DataManager.getActiveBountyNames().size();
            int playerSlots = Math.max(numPlayerSlots, 1);
            maxPage = (int) ((double) numBounties / playerSlots);
            if (numBounties % playerSlots != 0) {
                maxPage++;
            }
        } else if (ConfigOptions.isReducePageCalculations()) {
            int totalPlayers = LoggedPlayers.getLoggedPlayers().size();
            int playerSlots = Math.max(numPlayerSlots, 1);
            maxPage = (int) ((double) totalPlayers / playerSlots);
            if (totalPlayers % playerSlots != 0) {
                maxPage++;
            }
        } else {
            int totalPlayers = displayItems.size();
            int playerSlots = Math.max(numPlayerSlots, 1);
            maxPage = (int) ((double) totalPlayers / playerSlots);
            if (totalPlayers % playerSlots != 0) {
                maxPage++;
            }
        }
        return maxPage;
    }


    @EventHandler
    public void onGUIClose(InventoryCloseEvent event) {
        ImpersistentPlayerData.get(event.getPlayer().getUniqueId()).setLastGUIClick(0); // reset GUI timeout on close
        String title = CompatabilityUtils.getTitle(event);

        if (playerInfo.containsKey(event.getPlayer().getUniqueId()) && playerInfo.get(event.getPlayer().getUniqueId()).title().equals(title)) {
            NotBounties.debugMessage("Returning GUI items.", false);
            // titles match
                // return items they have place in the inventory
                // (only works for bounty-item-select)
                returnGUIItems((Player) event.getPlayer(), event.getInventory(), false);
                playerInfo.remove(event.getPlayer().getUniqueId());
            }

    }

    public static void reopenBountiesGUI() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (CompatabilityUtils.getType(player) != InventoryType.CRAFTING) {
                if (!playerInfo.containsKey(player.getUniqueId()))
                    continue;
                PlayerGUInfo info = playerInfo.get(player.getUniqueId());
                if (!info.guiType().equals("bounty-item-select")) {
                    safeCloseGUI(player, false); // close GUI
                    // reopen GUI
                    openGUI(player, info.guiType(), info.page(), info.data());
                }
            }
        }
    }

    /**
     * Closes a player's inventory if they are in a NotBounties GUI.
     * Any items placed in the GUI will be returned
     * @param player Player who may have a GUI open
     */
    public static void safeCloseGUI(Player player, boolean shutdown) {
        if (!NotBounties.getServerImplementation().isOwnedByCurrentRegion(player) && !shutdown) {
            NotBounties.getServerImplementation().entity(player).run(() -> safeCloseGUI(player, false));
            return;
        }

            if (playerInfo.containsKey(player.getUniqueId())) {
                // return any items placed in the inventory
                Inventory topInventory = CompatabilityUtils.getTopInventory(player);
                returnGUIItems(player, topInventory, shutdown);
                playerInfo.remove(player.getUniqueId());
                player.closeInventory();
            }

    }

    private static void returnGUIItems(Player player, Inventory inventory, boolean shutdown) {
        if (!NotBounties.getInstance().isEnabled())
            shutdown = true;
        PlayerGUInfo guInfo = playerInfo.get(player.getUniqueId());
        if (guInfo.guiType().equals("bounty-item-select")){
            GUIOptions guiOptions = GUI.getGUI("bounty-item-select");
            if (guiOptions == null) {
                Bukkit.getLogger().warning("[NotBounties] bounty-item-select GUI not setup.");
                return;
            }
            // give back items
            if (guInfo.data().length > 1 && guInfo.data()[1] instanceof ItemStack[][] allItems) {
                // the data doesn't currently hold the correct items for the opened page
                // update current contents
                ItemStack[] currentContents = new ItemStack[getMaxBountyItemSlots()];
                for (int i = 0; i < currentContents.length; i++) {
                    currentContents[i] = inventory.getContents()[guiOptions.getPlayerSlots().get(i + 1)];
                }
                if (allItems.length >= guInfo.page()) {
                    // has space for the page
                    allItems[(int) (guInfo.page() - 1)] = currentContents;
                    currentContents = new ItemStack[0]; // clear contents because both lists will be added
                }

                // give items back
                if (shutdown) {
                    // plugin is shutting down, add to refund
                    for (ItemStack[] items : allItems) {
                        refindGUIShutdown(player, items);
                    }

                    // add current items (maybe empty)
                    refindGUIShutdown(player, currentContents);
                } else {
                    // can give items
                    for (ItemStack[] items : allItems) {
                        List<ItemStack> addedItems = Arrays.stream(items).filter(Objects::nonNull).toList();
                        if (!addedItems.isEmpty())
                            NumberFormatting.givePlayer(player, addedItems, true);
                    }

                    // add current items (maybe empty)
                    List<ItemStack> addedItems = Arrays.stream(currentContents).filter(Objects::nonNull).toList();
                    if (!addedItems.isEmpty())
                        NumberFormatting.givePlayer(player, addedItems, true);
                }
            }
        }
    }

    private static void refindGUIShutdown(Player player, ItemStack[] items) {
        List<ItemStack> addedItems = Arrays.stream(items).filter(Objects::nonNull).toList();
        if (!addedItems.isEmpty())
            Messages.parse(LanguageOptions.getMessage("refund-reason-gui-shutdown"), MessageContext.builder().withPrefix(false).receiver(player).build()).thenAccept(message -> BountyManager.refundPlayer(player.getUniqueId(), 0, addedItems, message));
    }

    /**
     * Execute a click action that required an async request.
     * When the request completes, the action is executed on the player's thread.
     * The player's GUI click timeout variable is set while the request is completing.
     * @param clickPlayer The player than is executing the action.
     * @param dataRequest The data that is being requested.
     * @param action The action to be executed with the data.
     * @param <T> Type of data being requested.
     */
    private <T> void runAsyncClickAction(Player clickPlayer, CompletableFuture<T> dataRequest, Function<T, Void> action) {
        // Set timeout, so additional clicks are not registered until this is complete or the timeout is reached
        ImpersistentPlayerData.get(clickPlayer.getUniqueId()).setLastGUIClick(System.currentTimeMillis());
        // Run data request operation and return to the player's thread after (main thread on spigot)
        dataRequest.thenAccept(result -> NotBounties.getServerImplementation().entity(clickPlayer).run(() -> {
            // Reset timeout
            ImpersistentPlayerData.get(clickPlayer.getUniqueId()).setLastGUIClick(0);
            // Execute click action if the player is still online
            if (clickPlayer.isOnline())
                action.apply(result);
        }));
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        Player clickPlayer = (Player) event.getWhoClicked();
            if (!playerInfo.containsKey(clickPlayer.getUniqueId())) // check if they are in a NotBounties GUI
                return;
            // TODO: some actions may need to be run async. Block any additional gui clicks until the first is completed or times out.

            PlayerGUInfo info = playerInfo.get(clickPlayer.getUniqueId());
            GUIOptions gui = getGUI(info.guiType());
            ImpersistentPlayerData playerData = ImpersistentPlayerData.get(clickPlayer.getUniqueId());

            if (gui == null || event.getRawSlot() == -999 || System.currentTimeMillis() - playerData.getLastGUIClick() < GUI_TIMEOUT_MS)
                return;
            String guiType = gui.getType();
            event.setCancelled(true);
            boolean bottomInventory = event.getRawSlot() >= CompatabilityUtils.getTopInventory(event).getSize();
            if (bottomInventory && !guiType.equals("bounty-item-select")) // make sure it is in the top inventory
                return;
            // check if it is a player slot
            int pageAddition = guiType.equals("select-price") || guiType.equals("confirm-bounty") || guiType.equals("bounty-hunt-time") ? 0 : (int) ((info.page() - 1) * gui.getPlayerSlots().size());
            if (gui.getPlayerSlots().contains(event.getRawSlot()) && (event.getCurrentItem() != null && gui.getPlayerSlots().indexOf(event.getRawSlot()) + pageAddition < info.displayItems().size() && event.getCurrentItem().getType() == Material.PLAYER_HEAD)) {
                DisplayItem displayItem = info.displayItems().get(gui.getPlayerSlots().indexOf(event.getRawSlot()) + pageAddition);
                UUID playerUUID;
                String playerName;
                if (displayItem instanceof PlayerItem playerItem) {
                    playerUUID = playerItem.getUuid();
                    playerName = playerItem.getName();
                } else {
                    playerUUID = clickPlayer.getUniqueId();
                    playerName = LoggedPlayers.getPlayerName(playerUUID);
                }
                switch (guiType) {
                    case "bounty-gui":
                        // do click actions
                        runAsyncClickAction(clickPlayer, DataManager.getBountyAsync(playerUUID), bounty -> {
                            if (bounty != null) {
                                GUIClicks.runClickActions(clickPlayer, bounty, event.getClick());
                            } else {
                                openGUI(clickPlayer, "bounty-gui", info.page());
                            }
                            return null;
                        });

                        break;
                    case "view-bounty":
                        // player is the setter that was clicked
                        if (event.getWhoClicked().hasPermission(NotBounties.getAdminPermission()) && info.data() != null && info.data().length > 0 && info.data()[0] instanceof UUID uuid) {
                            runAsyncClickAction(clickPlayer, DataManager.getBountyAsync(uuid), viewedBounty -> {
                                if (viewedBounty != null) {
                                    // bounty is valid
                                    if (event.isRightClick()) {
                                        event.getWhoClicked().closeInventory();
                                        CompletableFuture<TextComponent> message = Messages.getTextComponent(LanguageOptions.getMessage("edit-setter-clickable"),
                                                MessageContext.builder()
                                                .placeholder("player", playerName)
                                                .placeholder("receiver", viewedBounty.getName())
                                                .receiver(clickPlayer).build()
                                        );
                                        message.thenAccept(msg -> {
                                            msg.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, new Text(msg.getText())));
                                            msg.setClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, "/" + ConfigOptions.getPluginBountyCommands().getFirst() + " edit " + viewedBounty.getName() + " from " + playerName + " "));
                                            NotBounties.getServerImplementation().entity(clickPlayer).run(() -> clickPlayer.spigot().sendMessage(msg));
                                        });
                                    } else if (event.isLeftClick()) {
                                        event.getWhoClicked().closeInventory();
                                        Bukkit.dispatchCommand(event.getWhoClicked(), ConfigOptions.getPluginBountyCommands().getFirst() + " remove " + viewedBounty.getName() + " from " + playerName);
                                    }
                                } else {
                                    // no longer has a bounty
                                    openGUI((Player) event.getWhoClicked(), "bounty-gui", 1);
                                    Messages.send(clickPlayer, LanguageOptions.getMessage("no-bounty"), MessageContext.builder().receiver(Bukkit.getOfflinePlayer(uuid)).build());
                                }
                                return null;
                            });
                        }

                        break;
                    case "set-bounty":
                        if (NumberFormatting.isBountyItemsDefaultGUI()) {
                            openGUI(clickPlayer, "bounty-item-select", 1, playerUUID);
                        } else {
                            openGUI(clickPlayer, "select-price", (long) ConfigOptions.getMoney().getMinBounty(), playerUUID.toString());
                        }
                        break;
                    case "bounty-hunt-player":
                        openGUI(clickPlayer, "bounty-hunt-time", BountyHunt.getMinimumMinutes(), playerUUID);
                        break;
                    case "set-whitelist":
                        runAsyncClickAction(clickPlayer, DataManager.getPlayerDataAsync(clickPlayer.getUniqueId()), pd -> {
                            Set<UUID> whitelist = pd.getWhitelist().getList();
                            if (!whitelist.remove(playerUUID)) {
                                if (whitelist.size() < 10)
                                    whitelist.add(playerUUID);
                                else
                                    Messages.send(clickPlayer, LanguageOptions.getMessage("whitelist-max"), MessageContext.builder().receiver(clickPlayer).build());
                            }
                            openGUI((Player) event.getWhoClicked(), "set-whitelist", 1, info.data());
                            return null;
                        });

                        break;
                    case "select-price":
                        runGUIPluginCommand(clickPlayer, playerName + " " + info.page());
                        if (!ConfigOptions.isBountyConfirmation())
                            event.getWhoClicked().closeInventory();
                        break;
                    case "bounty-hunt-time":
                        runGUIPluginCommand(clickPlayer, "hunt " + playerName + " " + info.page());
                        event.getWhoClicked().closeInventory();
                        break;
                    case "bounty-item-select":
                        if (!gui.getPlayerSlots().isEmpty() && event.getRawSlot() == gui.getPlayerSlots().getFirst()) {
                            // set bounty
                            ActionCommands.executeCommands((Player) event.getWhoClicked(), new ArrayList<>(Collections.singletonList("[p] " + ConfigOptions.getPluginBountyCommands().getFirst() + " {data} --confirm")));
                        }
                        break;
                    default:
                        // no action for the player slots in the custom GUI
                        break;
                }
            } else {
                // not a player slot - custom item or inventory
                // current item may be null
                CustomItem customItem = gui.getCustomItem(event.getRawSlot(), info.page(), info.displayItems().size());
                if (guiType.equals("challenges") && gui.getPlayerSlots().contains(event.getRawSlot()) && gui.getPlayerSlots().indexOf(event.getRawSlot()) < ChallengeManager.getConcurrentChallenges()) {
                    // clicked on a challenge item - check if they can claim
                    if (ChallengeManager.tryClaim((Player) event.getWhoClicked(), gui.getPlayerSlots().indexOf(event.getRawSlot()))) {
                        // reopen gui
                        openGUI((Player) event.getWhoClicked(), "challenges", 1);
                    }
                    return;
                }
                if (customItem == null) {
                    // If in the bounty item select inventory, allow user to move non-custom items around and not the first player slot
                    if (guiType.equals("bounty-item-select") && (bottomInventory || (!gui.getPlayerSlots().isEmpty() && event.getRawSlot() != gui.getPlayerSlots().getFirst()))) {
                        event.setCancelled(false);
                        if (event.getCurrentItem() != null) {
                            try {
                                NumberFormatting.getItemValue(event.getCurrentItem());
                            } catch (ExcludedItemException e) {
                                Messages.send(clickPlayer, LanguageOptions.getMessage("excluded-bounty-item"), MessageContext.builder().placeholder("material", e.getMessage()).receiver(clickPlayer).build());
                                event.setCancelled(true);
                                return;
                            }
                        }


                        if (!bottomInventory)
                            // reopen gui to update tax
                            NotBounties.getServerImplementation().entity(event.getWhoClicked()).runDelayed(() -> {
                                // check to make sure the gui is still open
                                if (!((Player) event.getWhoClicked()).isOnline())
                                    return;
                                if (playerInfo.containsKey(event.getWhoClicked().getUniqueId())) {
                                    PlayerGUInfo newOptions = playerInfo.get(event.getWhoClicked().getUniqueId());
                                    if (info.page() == newOptions.page() && newOptions.guiType().equals(info.guiType())) {
                                        // page hasn't changed
                                        GUIOptions guiOptions = GUI.getGUI("bounty-item-select");
                                        if (guiOptions == null)
                                            return; // this shouldn't be reached
                                        // read current inventory
                                        ItemStack[] currentContents = new ItemStack[GUI.getMaxBountyItemSlots()];
                                        for (int i = 0; i < currentContents.length; i++) {
                                            currentContents[i] = event.getInventory().getContents()[guiOptions.getPlayerSlots().get(i + 1)];
                                        }
                                        // get all items
                                        ItemStack[][] allItems = newOptions.data().length > 1 && newOptions.data()[1] instanceof ItemStack[][] itemStacks ? itemStacks : new ItemStack[GUI.getMaxBountyItemSlots()][(int) newOptions.page()];
                                        allItems[(int) newOptions.page() - 1] = currentContents; // set current content
                                        // open gui
                                        openGUI((Player) event.getWhoClicked(), "bounty-item-select", newOptions.page(), newOptions.data()[0], allItems);
                                    }
                                }
                            }, 1);
                    }
                    return;
                }
                // check for page switch cooldown
                if (lastPageSwitch.containsKey(event.getWhoClicked().getUniqueId()) && System.currentTimeMillis() - lastPageSwitch.get(event.getWhoClicked().getUniqueId()) < 50) {
                    // clicking too fast
                    return;
                }
                ActionCommands.executeCommands((Player) event.getWhoClicked(), customItem.getCommands());
                lastPageSwitch.put(event.getWhoClicked().getUniqueId(), System.currentTimeMillis());
            }
    }

    /**
     * Gets the logical name of the active sort type for the player.
     * @param uuid Player to check
     * @return Sort type of the GUI, or "default" if no GUI is open.
     */
    public static String getActiveSortTypeName(UUID uuid) {
        if (playerInfo.containsKey(uuid)) {
            PlayerGUInfo info = playerInfo.get(uuid);
            return parseSortType(info.guiType(), ImpersistentPlayerData.get(uuid).getGUISortType(info.guiType()));
        }
        return LanguageOptions.getMessage("sort-type.player.-1");
    }

    public static int getActiveSortType(UUID uuid) {
        if (playerInfo.containsKey(uuid)) {
            PlayerGUInfo info = playerInfo.get(uuid);
            return ImpersistentPlayerData.get(uuid).getGUISortType(info.guiType());
        }
        return -1;
    }

    /**
     * Parse a sort type into its logical name set in the language.yml file.
     * @param guiType GUI type to parse.
     * @param sortType Sort type to parse.
     * @return The logical name of the sort type or "default" if one doesn't exist.
     */
    public static String parseSortType(@NotNull String guiType, int sortType) {
        if (guiType.equalsIgnoreCase("bounty-gui")) {
            if (LanguageOptions.isMessage("sort-type.bounty." + sortType)) {
                return LanguageOptions.getMessage("sort-type.bounty." + sortType);
            } else {
                return LanguageOptions.getMessage("sort-type.player.-1");
            }
        } else {
            if (LanguageOptions.isMessage("sort-type.player." + sortType)) {
                return LanguageOptions.getMessage("sort-type.player." + sortType);
            } else {
                return LanguageOptions.getMessage("sort-type.player.-1");
            }
        }
    }

}
