package me.jadenp.notbounties.features;

import com.cjcrafter.foliascheduler.util.ServerVersions;
import me.jadenp.notbounties.data.Bounty;
import me.jadenp.notbounties.Leaderboard;
import me.jadenp.notbounties.NotBounties;
import me.jadenp.notbounties.data.player_data.PlayerData;
import me.jadenp.notbounties.features.MessageContext;
import me.jadenp.notbounties.features.Messages;
import me.jadenp.notbounties.features.settings.money.ExcludedItemException;
import me.jadenp.notbounties.features.settings.money.NumberFormatting;
import me.jadenp.notbounties.ui.gui.CompatabilityUtils;
import me.jadenp.notbounties.ui.gui.GUI;
import me.jadenp.notbounties.ui.gui.GUIOptions;
import me.jadenp.notbounties.ui.gui.PlayerGUInfo;
import me.jadenp.notbounties.ui.gui.display_items.PlayerItem;
import me.jadenp.notbounties.utils.BountyManager;
import me.jadenp.notbounties.features.settings.auto_bounties.CommandPrompt;
import me.jadenp.notbounties.utils.DataManager;
import me.jadenp.notbounties.utils.LoggedPlayers;
import me.jadenp.notbounties.features.settings.auto_bounties.Prompt;
import me.jadenp.notbounties.features.settings.integrations.external_api.PlaceholderAPIClass;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.concurrent.CompletableFuture;

import static me.jadenp.notbounties.features.settings.money.NumberFormatting.*;
import static me.jadenp.notbounties.ui.gui.GUI.*;

public class ActionCommands { // TODO: refractor duplicate code
    private static List<String> bountyClaimCommands;
    private static List<String> bigBountyCommands;
    private static List<String> bountySetCommands;
    private static List<String> bountyRemoveCommands;
    private static List<String> bountyJoinCommands;
    private static List<String> bountyQuitCommands;
    private static Plugin plugin;

    private ActionCommands(){}

    public static void loadConfiguration(Plugin plugin, List<String> bountyClaimCommands, List<String> bigBountyCommands, List<String> bountySetCommands, List<String> bountyRemoveCommands, List<String> bountyJoinCommands, List<String> bountyQuitCommands) {
        ActionCommands.plugin = plugin;
        ActionCommands.bountyClaimCommands = bountyClaimCommands;
        ActionCommands.bigBountyCommands = bigBountyCommands;
        ActionCommands.bountySetCommands = bountySetCommands;
        ActionCommands.bountyRemoveCommands = bountyRemoveCommands;
        ActionCommands.bountyJoinCommands = bountyJoinCommands;
        ActionCommands.bountyQuitCommands = bountyQuitCommands;
    }

    public static void executeBountyRemove(UUID uuid, Bounty bounty) {
        List<CommandOptions> options = new ArrayList<>();
        for (String command : bountyRemoveCommands) {
            CommandOptions commandOptions = new CommandOptions(uuid, command);
            commandOptions.setBounty(bounty);
            options.add(commandOptions);
        }
        commandPreprocess(options);
    }

    public static void executeBountyJoin(Player player, Bounty bounty) {
        NotBounties.getServerImplementation().entity(player).runDelayed(() ->
                commandPreprocess(bountyJoinCommands.stream().map(command -> {
                    CommandOptions commandOptions = new CommandOptions(player.getUniqueId(), command);
                    commandOptions.setBounty(bounty);
                    commandOptions.setPlayer(player);
                    return commandOptions;
                }
        ).toList()), 10);
    }

    public static void executeBountyQuit(Player player, Bounty bounty) {
        commandPreprocess(
                bountyQuitCommands.stream().map(command -> {
                    CommandOptions commandOptions = new CommandOptions(player.getUniqueId(), command);
                    commandOptions.setBounty(bounty);
                    commandOptions.setPlayer(player);
                    return commandOptions;
                }).toList()
        );
    }

    public static void executeBountyClaim(Player player, Player killer, Bounty bounty) {
        NotBounties.getServerImplementation().entity(player).runDelayed(task -> {
            commandPreprocess(
                    bountyClaimCommands.stream().map(command -> {
                        CommandOptions commandOptions = new CommandOptions(player.getUniqueId(), command);
                        commandOptions.setBounty(bounty);
                        commandOptions.setPlayer(player);
                        commandOptions.setKiller(killer);
                        return commandOptions;
                    }).toList()
            );
        }, 10);
    }

    public static void executeBountySet(UUID receiver, Player setter, Bounty bounty) {
        NotBounties.getServerImplementation().entity(setter).runDelayed(task -> {
            // This might get executed on the receiver's thread later if they are online. Dont think it matters
            commandPreprocess(
                    bountySetCommands.stream().map(command -> {
                        CommandOptions commandOptions = new CommandOptions(receiver, command);
                        commandOptions.setBounty(bounty);
                        commandOptions.setKiller(setter);
                        return commandOptions;
                    }).toList()
            );
        }, 10);
    }

    public static void executeCommands(Player player, List<String> commands) {
        executeCommands(player, player, commands);
    }

    /**
     * Execute Action Commands. Any bounty placeholders will be taken from the killer's bounty.
     * @param player Player that was killed.
     * @param killer Player that killed.
     * @param commands Commands to run.
     */
    public static void executeCommands(Player player, Player killer, List<String> commands) {
        commandPreprocess(
                commands.stream().map(command -> {
                    CommandOptions commandOptions = new CommandOptions(player.getUniqueId(), command);
                    commandOptions.setPlayer(player);
                    commandOptions.setKiller(killer);
                    return commandOptions;
                }).toList()
        );
    }

    public static void executeBigBounty(Player player, Bounty bounty) {
        NotBounties.getServerImplementation().entity(player).runDelayed(task -> {
            commandPreprocess(
                    bigBountyCommands.stream().map(command -> {
                        CommandOptions commandOptions = new CommandOptions(player.getUniqueId(), command);
                        commandOptions.setBounty(bounty);
                        commandOptions.setPlayer(player);
                        return commandOptions;
                    }).toList()
            );
        }, 10);
    }

    private static class CommandOptions {
        private String command;
        private Bounty bounty;
        private Player player;
        private Player killer;
        private final UUID playerUUID;

        public CommandOptions(UUID playerUUID, String command) {
            this.playerUUID = playerUUID;
            this.command = command;
        }

        public String getCommand() {
            return command;
        }

        public void setCommand(String command) {
            this.command = command;
        }

        public Bounty getBounty() {
            return bounty;
        }

        public void setBounty(Bounty bounty) {
            this.bounty = bounty;
        }

        public Player getPlayer() {
            return player;
        }

        public void setPlayer(Player player) {
            this.player = player;
        }

        public Player getKiller() {
            return killer;
        }

        public void setKiller(Player killer) {
            this.killer = killer;
        }

        public UUID getPlayerUUID() {
            return playerUUID;
        }
    }
    
    private static MessageContext buildPreprocessContext(CommandOptions options) {
        double totalBounty = options.bounty != null ? options.bounty.getTotalDisplayBounty() : 0;
        return MessageContext.builder()
                .withPrefix(false)
                .withPlayerPrefix(false)
                .withPlayerSuffix(false)
                .player(options.player)
                .player(options.playerUUID)
                .receiver(options.player)
                .killer(options.killer)
                .bounty(options.bounty)
                .placeholder("bounty", NumberFormatting.formatNumber(totalBounty)) // override default placeholder that adds additional formatting
                .placeholder("amount", NumberFormatting.getValue(totalBounty))
                .build();
    }

    private static void commandPreprocess(List<CommandOptions> commands) {
        // check if any options are missing and generate
        // List of everything we are waiting on before we can execute the command
        List<CompletableFuture<?>> futures = new ArrayList<>();
        for (CommandOptions command : commands) {
            if (command.getCommand() == null)
                continue;
            if (command.getPlayer() == null)
                command.setPlayer(Bukkit.getPlayer(command.getPlayerUUID()));
            if (command.getKiller() == null)
                command.setKiller(command.getPlayer());
            if (command.getBounty() == null) {
                futures.add(DataManager.getBountyAsync(command.getPlayerUUID()).thenApplyAsync(bounty -> {
                    command.setBounty(bounty);
                    return Messages.parse(command.getCommand(), buildPreprocessContext(command)).thenAccept(command::setCommand).join();
                }));
            } else {
                futures.add(Messages.parse(command.getCommand(), buildPreprocessContext(command)).thenAccept(command::setCommand));
            }
        }
        // Wait for all futures to be completed
        CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).thenAccept(v -> {
            // Execute commands on player's thread or global thread if player is null
            // If we aren't on folia, just use the global thread
            // If we are on folia, group the commands by player and execute them together. Keep order
            // TODO

        });
    }
    
    private static void execute(CommandOptions options) {
        if (options.getCommand() == null || options.getCommand().isEmpty())
            return;
        String playerName = LoggedPlayers.getPlayerName(options.playerUUID);
        NotBounties.debugMessage("Executing Command for " + playerName + " : " + options.command, false);
        
        if (isCommandCanceled(options)) {
            NotBounties.debugMessage("Command canceled", false);
            return;
        }

        parseGUInfo(options);

        NotBounties.debugMessage("Parsed Action: \"" + options.command + "\"", false);
    }
    
    private static void parseGUInfo(CommandOptions options) {
        PlayerGUInfo info = playerInfo.get(options.playerUUID); // may be null if the player isn't in a GUI
        Player player = options.player;
        if (info == null || player == null)
            return;
        
        String command = options.command;
        command = command
                .replace("{page}", info.page() + "")
                .replace("{gui}", info.guiType());
        if (info.data().length > 0) {
            Object[] data = info.data();
            if (info.guiType().equals("bounty-item-select") && CompatabilityUtils.getTitle(player).equals(info.title())) {
                // update data with current item contents
                GUIOptions guiOptions = GUI.getGUI("bounty-item-select");
                if (guiOptions == null)
                    return; // this shouldn't be reached
                // read current inventory
                ItemStack[] currentContents = new ItemStack[GUI.getMaxBountyItemSlots()];
                for (int i = 0; i < currentContents.length; i++) {
                    currentContents[i] = CompatabilityUtils.getTopInventory(player).getContents()[guiOptions.getPlayerSlots().get(i + 1)];
                }
                // get all items
                ItemStack[][] allItems = data.length > 1 && data[1] instanceof ItemStack[][] itemStacks ? itemStacks : new ItemStack[GUI.getMaxBountyItemSlots()][(int) info.page()];
                allItems[(int) info.page() - 1] = currentContents; // set current content
                data = new Object[]{data[0], allItems};
                playerInfo.replace(player.getUniqueId(), new PlayerGUInfo(info.page(), info.maxPage(), info.guiType(), data, info.displayItems(), info.title()));
            }
            StringBuilder builder = new StringBuilder();
            for (int i = 0; i < data.length; i++) {
                if (data[i] == null)
                    data[i] = "";
                if (info.guiType().equals("bounty-item-select")) {
                    if (i == 0)
                        // player uuid to set bounty on
                        builder.append(data[0]).append(' ');
                    else if (i > 1)
                        builder.append(",");
                    if (i > 0) {
                        // items to set bounty
                        ItemStack[][] allItems = (ItemStack[][]) data[i];
                        List<ItemStack> listItems = new ArrayList<>();
                        Arrays.stream(allItems).forEach(itemStacks -> Arrays.stream(itemStacks).filter(Objects::nonNull).forEach(listItems::add));
                        builder.append(NumberFormatting.listItems(listItems, ':'));
                    }
                } else {
                    if (i > 0)
                        builder.append(' ');
                    builder.append(data[i].toString());
                }
            }
            command = command.replace("{data}", (builder.toString()));
        }
        
        // check for {slot<x>}
        while (CompatabilityUtils.getType(player) != InventoryType.CRAFTING && command.contains("{slot") && command.substring(command.indexOf("{slot")).contains("}")) {
            String replacement = "";
            try {
                int slot = Integer.parseInt(command.substring(command.indexOf("{slot") + 5, command.substring(command.indexOf("{slot")).indexOf("}") + command.substring(0, command.indexOf("{slot")).length()));
                ItemStack item = CompatabilityUtils.getTopInventory(player).getContents()[slot];
                if (item != null) {
                    if (item.getType() == Material.PLAYER_HEAD) {
                        if (!info.guiType().isEmpty()) {
                            GUIOptions guiOptions = GUI.getGUI(info.guiType());
                            if (guiOptions != null) {
                                if (guiOptions.getPlayerSlots().contains(slot) && info.displayItems().get(guiOptions.getPlayerSlots().indexOf(slot)) instanceof PlayerItem playerItem) {
                                    replacement = playerItem.getName();
                                }
                            } else {
                                plugin.getLogger().warning("Invalid player for slot " + slot);
                            }
                        } else {
                            plugin.getLogger().warning("Invalid player for slot " + slot);
                        }
                    }
                    if (replacement.isEmpty()) {
                        ItemMeta meta = item.getItemMeta();
                        if (meta != null)
                            replacement = meta.getDisplayName();
                    }
                }
            } catch (NumberFormatException e) {
                plugin.getLogger().warning("Error getting slot in command: \n" + command);
            }
            command = command.substring(0, command.indexOf("{slot")) + replacement + command.substring(command.substring(command.indexOf("{slot")).indexOf("}") + command.substring(0, command.indexOf("{slot")).length() + 1);
        }
        
        // check for {player<x>}
        while (command.contains("{player") && command.substring(command.indexOf("{player")).contains("}")) {
            String replacement = "";
            String slotString = command.substring(command.indexOf("{player") + 7, command.substring(command.indexOf("{player")).indexOf("}") + command.substring(0, command.indexOf("{player")).length());
            try {
                int slot = Integer.parseInt(slotString);
                if (info.displayItems().size() > slot - 1 && info.displayItems().get(slot - 1) instanceof PlayerItem playerItem) {
                    replacement = playerItem.getName();
                }
            } catch (NumberFormatException e) {
                plugin.getLogger().warning("Error getting player in command: \n" + command);
            }
            command = command.replace(("{player" + slotString + "}"), (replacement));
        }
        
        options.setCommand(command);
    }
    
    private static boolean isCommandCanceled(CommandOptions options) {
        String command = options.command;
        double totalBounty = options.bounty != null ? options.bounty.getTotalDisplayBounty() : 0;
        Player player = options.player;
        Player killer = options.killer;
        
        int loops = 100; // to stop an infinite loop if the command isn't formatted correctly
        while (command.startsWith("<(") || command.startsWith(">(") || command.startsWith("@(") || command.startsWith("!@(") || command.startsWith("~player(") || command.startsWith("~killer(") || (player != null && killer != null && player.getUniqueId().equals(killer.getUniqueId()) && (command.startsWith("@") || command.startsWith("!@")))) {
            if (command.startsWith("<(") && command.contains(") ")) {
                double amount;
                try {
                    amount = NumberFormatting.tryParse(command.substring(2, command.indexOf(") ")));
                } catch (NumberFormatException e) {
                    amount = 0;
                }
                command = command.substring(command.indexOf(") ") + 2);
                if (totalBounty >= amount)
                    return true;
            } else if (command.startsWith(">(") && command.contains(") ")) {
                double amount;
                try {
                    amount = NumberFormatting.tryParse(command.substring(2, command.indexOf(") ")));
                } catch (NumberFormatException e) {
                    amount = 0;
                }
                command = command.substring(command.indexOf(") ") + 2);
                if (totalBounty <= amount)
                    return true;
            }

            if (command.startsWith("@(player)") && player != null) {
                String permission = command.substring(9, command.indexOf(" "));
                if (!player.hasPermission(permission))
                    return true;
                command = command.substring(command.indexOf(" ") + 1);
            } else if (command.startsWith("!@(player)") && player != null) {
                String permission = command.substring(10, command.indexOf(" "));
                if (player.hasPermission(permission))
                    return true;
                command = command.substring(command.indexOf(" ") + 1);
            } else if (command.startsWith("@(killer)") && killer != null) {
                String permission = command.substring(9, command.indexOf(" "));
                if (!killer.hasPermission(permission))
                    return true;
                command = command.substring(command.indexOf(" ") + 1);
            } else if (command.startsWith("!@(killer)") && killer != null) {
                String permission = command.substring(10, command.indexOf(" "));
                if (killer.hasPermission(permission))
                    return true;
                command = command.substring(command.indexOf(" ") + 1);
            } else if (player != null && killer != null && player.getUniqueId().equals(killer.getUniqueId())) {
                if (command.startsWith("@")) {
                    String permission = command.substring(1, command.indexOf(" "));
                    if (!player.hasPermission(permission))
                        return true;
                    command = command.substring(command.indexOf(" ") + 1);
                } else if (command.startsWith("!@")) {
                    String permission = command.substring(2, command.indexOf(" "));
                    if (player.hasPermission(permission))
                        return true;
                    command = command.substring(command.indexOf(" ") + 1);
                }
            }

            if (command.startsWith("~player(") && command.contains(") ")) {
                OfflinePlayer player1 = player != null ? player : Bukkit.getOfflinePlayer(options.playerUUID);
                String requirement = command.substring(8, command.indexOf(") "));
                if (!isRequirementCompleted(requirement, player1))
                    return true;
                command = command.substring(command.indexOf(") ") + 2);
            } else if (killer != null && command.startsWith("~killer(") && command.contains(") ")) {
                String requirement = command.substring(8, command.indexOf(") "));
                if (!isRequirementCompleted(requirement, killer))
                    return true;
                command = command.substring(command.indexOf(") ") + 2);
            }

            if (loops == 0) {
                plugin.getLogger().warning("Could not complete bounty claim command! A conditional is not formatted correctly!");
                plugin.getLogger().warning("here -> " + command);
                return true;
            }
            loops--;
        }
        options.setCommand(command);
        return false;
    }

    // <TODO> move some string parsing to LanguageOptions.parse</TODO>
    private static void executeAction(CommandOptions options) {

        PlayerGUInfo info = playerInfo.get(options.playerUUID);
        Player player = options.player;
        Player killer = options.killer;
        String command = options.command;

        if (player != null && (command.startsWith("[player] ") || command.startsWith("[p] "))) {
            if (ConfigOptions.getIntegrations().isPapiEnabled())
                command = new PlaceholderAPIClass().parse(player, command);
            if (command.startsWith("[player] "))
                command = command.substring(9);
            else
                command = command.substring(4);
            runPlayerCommand(player, command);
        } else if (killer != null && command.startsWith("[killer] ")) {
            if (ConfigOptions.getIntegrations().isPapiEnabled())
                command = new PlaceholderAPIClass().parse(killer, command);
            runPlayerCommand(killer, command.substring(9));
        } else if (player != null && command.startsWith("[message_player] ")) {
            String message = command.substring(17);
            Messages.send(player, message, MessageContext.builder().receiver(player).player(player).build());
        } else if (killer != null && command.startsWith("[message_killer] ")) {
            String message = command.substring(17);
            Messages.send(killer, message, MessageContext.builder().receiver(killer).player(killer).build());
        } else if (command.startsWith("[broadcast] ")) {
            String message = command.substring(12);
            Messages.broadcastMessage(message, MessageContext.builder().receiver(player).player(killer).build(), null);
        } else if (player != null && command.startsWith("[sound_player] ")) {
            command = command.substring(15);
            double volume = 1;
            double pitch = 1;
            String sound;
            if (command.contains(" ")) {
                sound = command.substring(0, command.indexOf(" "));
                command = command.substring(sound.length() + 1);
                try {
                    if (command.contains(" ")) {
                        volume = NumberFormatting.tryParse(command.substring(0, command.indexOf(" ")));
                        command = command.substring(command.indexOf(" ") + 1);
                        pitch = NumberFormatting.tryParse(command);
                    } else {
                        volume = NumberFormatting.tryParse(command);
                    }
                } catch (NumberFormatException e) {
                    plugin.getLogger().warning("Unknown number for [sound_player] command : " + command);
                    return;
                }
            } else {
                sound = command;
            }
            Sound realSound = parseSound(sound);
            if (realSound == null) {
                plugin.getLogger().warning("Unknown sound for [sound_player] command : " + sound);
                return;
            }

            player.playSound(player.getEyeLocation(), realSound, (float) volume, (float) pitch);
        } else if (killer != null && command.startsWith("[sound_killer] ")) {
            command = command.substring(15);
            double volume = 1;
            double pitch = 1;
            String sound;
            if (command.contains(" ")) {
                sound = command.substring(0, command.indexOf(" "));
                command = command.substring(sound.length() + 1);
                try {
                    if (command.contains(" ")) {
                        volume = NumberFormatting.tryParse(command.substring(0, command.indexOf(" ")));
                        command = command.substring(command.indexOf(" ") + 1);
                        pitch = NumberFormatting.tryParse(command);
                    } else {
                        volume = NumberFormatting.tryParse(command);
                    }
                } catch (NumberFormatException e) {
                    plugin.getLogger().warning("Unknown number for [sound_killer] command in : " + command);
                    return;
                }
            } else {
                sound = command;
            }
            Sound realSound = parseSound(sound);
            if (realSound == null) {
                plugin.getLogger().warning("Unknown sound for [sound_killer] command : " + sound);
                return;
            }
            killer.playSound(killer.getEyeLocation(), realSound, (float) volume, (float) pitch);
        } else if (killer != null && command.startsWith("[sound] ")) {
            command = command.substring(8);
            double volume = 1;
            double pitch = 1;
            String sound;
            if (command.contains(" ")) {
                sound = command.substring(0, command.indexOf(" "));
                command = command.substring(sound.length() + 1);
                try {
                    if (command.contains(" ")) {
                        volume = NumberFormatting.tryParse(command.substring(0, command.indexOf(" ")));
                        command = command.substring(command.indexOf(" ") + 1);
                        pitch = NumberFormatting.tryParse(command);
                    } else {
                        volume = NumberFormatting.tryParse(command);
                    }
                } catch (NumberFormatException e) {
                    plugin.getLogger().warning("Unknown number for [sound] command : " + command);
                    return;
                }
            } else {
                sound = command;
            }
            Sound realSound = parseSound(sound);
            if (realSound == null) {
                plugin.getLogger().warning("Unknown sound for [sound] command : " + sound);
                return;
            }
            killer.getWorld().playSound(killer.getLocation(), realSound, (float) volume, (float) pitch);
        } else if (player != null && command.startsWith("[gui]")) {
            int amount = 1; // default page
            command = command.substring(6); // remove "[gui] "
            String guiName = command;
            if (guiName.contains(" ")) {
                // has additional parameters
                try {
                    String number = command.substring(command.indexOf(" ") + 1); // get everything after the gui name
                    command = command.substring(command.indexOf(" ") + 1); // remove gui name from command
                    if (number.contains(" ")) {
                        // has more parameters than just page number
                        amount = Integer.parseInt(number.substring(0, number.indexOf(" "))); // parse number
                        command = command.substring(command.indexOf(" ") + 1); // remove number from command
                    } else {
                        amount = Integer.parseInt(number); // parse number
                        command = ""; // no more arguments after
                    }
                } catch (IndexOutOfBoundsException | NumberFormatException ignored) {
                    // could not parse number or there was only a space and no number
                }
                guiName = guiName.substring(0, guiName.indexOf(" ")); // change gui name to remove number

            }
            if (guiName.equalsIgnoreCase("leaderboard")) {
                // this GUI can have the leaderboard type parameter
                // ex: [gui] leaderboard 1 kills
                Leaderboard l = Leaderboard.ALL; // default leaderboard
                try {
                    // try to parse leaderboard type from last parameter
                    l = Leaderboard.valueOf(command.toUpperCase());
                } catch (IllegalArgumentException ignored) {
                    // could not parse leaderboard type - default leaderboard is used
                }
                openGUI(player, guiName, amount, l); // open gui
            } else if (guiName.equalsIgnoreCase("set-bounty") || guiName.equalsIgnoreCase("set-whitelist")) {
                // these GUIs can have the offline parameter
                // ex: [gui] set-bounty 1 offline
                if (!command.isEmpty()) {
                    // additional parameters present
                    // check if the current GUI already has the offline parameter
                    // if so, set the last argument to nothing to toggle it
                    if (command.equalsIgnoreCase("offline") && info.data().length > 0 && info.data()[0] instanceof String data && data.equalsIgnoreCase("offline")) {
                        command = "";
                    }
                    openGUI(player, guiName, amount, command);
                } else {
                    openGUI(player, guiName, amount);
                }
            } else if (guiName.equalsIgnoreCase("select-price") && command.contains(" ")) {
                openGUI(player, guiName, amount, command.substring(0, command.indexOf(" ")));
            } else {
                if (!command.isEmpty())
                    openGUI(player, guiName, amount, command);
                else
                    openGUI(player, guiName, amount);
            }
        } else if (player != null && (command.startsWith("[cprompt] ") || command.startsWith("[pprompt] "))) {
            boolean playerPrompt = command.startsWith("[pprompt] ");
            if (!NotBounties.getServerImplementation().isOwnedByCurrentRegion(player)) {
                NotBounties.getServerImplementation().entity(player).run(player::closeInventory);
            } else {
                player.closeInventory();
            }
            command = command.substring(10);
            Prompt.addCommandPrompt(player.getUniqueId(), new CommandPrompt(player, command, playerPrompt));
        } else if (player != null && command.startsWith("[close]")) {
            if (!NotBounties.getServerImplementation().isOwnedByCurrentRegion(player)) {
                NotBounties.getServerImplementation().entity(player).run(player::closeInventory);
            } else {
                player.closeInventory();
            }
            playerInfo.remove(player.getUniqueId());  // would only do something for bedrock players

        } else if (info != null && command.startsWith("[next]")) {
            int amount = 1;
            try {
                amount = Integer.parseInt(command.substring(7));
            } catch (IndexOutOfBoundsException | NumberFormatException ignored) {
            }
            if (info.guiType().equals("select-price")) {
                GUIOptions gui = GUI.getGUI("select-price");
                String uuid;
                if (info.data().length > 0) {
                    uuid = (String) info.data()[0];
                } else {
                    if (gui != null)
                        uuid = ((PlayerItem) info.displayItems().getFirst()).getUuid().toString();
                    else
                        // select-price GUI hasn't been set up
                        uuid = DataManager.GLOBAL_SERVER_ID.toString();
                }
                openGUI(player, info.guiType(), info.page() + amount, uuid);
            } else if (info.guiType().equals("bounty-hunt-time")) {
                GUIOptions gui = GUI.getGUI("bounty-hunt-time");
                UUID uuid;
                if (info.data().length > 0) {
                    uuid = (UUID) info.data()[0];
                } else {
                    if (gui != null)
                        uuid = ((PlayerItem) info.displayItems().getFirst()).getUuid();
                    else
                        // select-price GUI hasn't been set up
                        uuid = DataManager.GLOBAL_SERVER_ID;
                }
                openGUI(player, info.guiType(), info.page() + amount, uuid);
            } else if (info.guiType().equals("leaderboard")) {
                Leaderboard leaderboard = (Leaderboard) info.data()[0];
                openGUI(player, info.guiType(), info.page() + amount, leaderboard);
            } else if (info.guiType().equals("bounty-item-select")) {
                // add current items to data
                GUIOptions gui = GUI.getGUI("bounty-item-select");
                if (gui == null) {
                    // gui not set up
                    plugin.getLogger().warning("bounty-item-select GUI not set up.");
                    return;
                }

                // get current inventory items from gui info
                ItemStack[][] allItems = (ItemStack[][]) info.data()[1];
                // get all items in player slots except first one
                ItemStack[] items = new ItemStack[allItems[0].length];
                for (int i = 1; i < gui.getPlayerSlots().size(); i++) {
                    ItemStack item = CompatabilityUtils.getTopInventory(player).getItem(gui.getPlayerSlots().get(i));
                    items[i-1] = item;
                }
                // create new array to fit a new page if needed
                ItemStack[][] newItems = new ItemStack[(int) Math.max(info.page() + amount, allItems.length)][allItems[0].length];
                // transfer all items into new items
                System.arraycopy(allItems,0,newItems,0,allItems.length);
                // set the current page's items in the array
                newItems[(int) (info.page()-1)] = items;

                // open GUI
                openGUI(player, info.guiType(), info.page() + amount, info.data()[0], newItems);
            } else if (!info.guiType().isEmpty()){
                openGUI(player, info.guiType(), info.page() + amount, info.data());
            }

        } else if (info != null && command.startsWith("[back]")) {
            int amount = 1;
            try {
                amount = Integer.parseInt(command.substring(7));
            } catch (IndexOutOfBoundsException | NumberFormatException ignored) {
            }
            switch (info.guiType()) {
                case "select-price" -> {
                    GUIOptions gui = GUI.getGUI("select-price");
                    String uuid;
                    if (info.data().length > 0) {
                        uuid = (String) info.data()[0];
                    } else {
                        if (gui != null)
                            uuid = ((PlayerItem) info.displayItems().getFirst()).getUuid().toString();
                        else
                            // select-price GUI hasn't been set up
                            uuid = new UUID(0, 0).toString();
                    }
                    openGUI(player, info.guiType(), info.page() - amount, uuid);
                }
                 case "bounty-hunt-time" -> {
                    GUIOptions gui = GUI.getGUI("bounty-hunt-time");
                    UUID uuid;
                    if (info.data().length > 0) {
                        uuid = (UUID) info.data()[0];
                    } else {
                        if (gui != null)
                            uuid = ((PlayerItem) info.displayItems().getFirst()).getUuid();
                        else
                            // select-price GUI hasn't been set up
                            uuid = DataManager.GLOBAL_SERVER_ID;
                    }
                    openGUI(player, info.guiType(), info.page() - amount, uuid);
                }
                case "leaderboard" -> {
                    Leaderboard leaderboard = (Leaderboard) info.data()[0];
                    openGUI(player, info.guiType(), info.page() - amount, leaderboard);
                }
                case "bounty-item-select" -> {
                    // add current items to data
                    GUIOptions gui = GUI.getGUI("bounty-item-select");
                    if (gui == null) {
                        // gui not set up
                        plugin.getLogger().warning("bounty-item-select GUI not set up.");
                        return;
                    }
                    // get current inventory items from gui info
                    ItemStack[][] allItems = (ItemStack[][]) info.data()[1];
                    // get all items in player slots except first one
                    ItemStack[] items = new ItemStack[allItems[0].length];
                    for (int i = 1; i < gui.getPlayerSlots().size(); i++) {
                        ItemStack item = CompatabilityUtils.getTopInventory(player).getItem(gui.getPlayerSlots().get(i));
                        items[i-1] = item;
                    }
                    // change current page in current inventory items
                    allItems[(int) (info.page()-1)] = items;
                    // open GUI
                    openGUI(player, info.guiType(), info.page() - amount, info.data()[0], allItems);
                }
                default -> openGUI(player, info.guiType(), info.page() - amount, info.data());
            }
        } else if (info != null && command.equalsIgnoreCase("[offline]")) {
            if (info.data().length > 0 && info.data()[0] instanceof String data && data.equalsIgnoreCase("offline"))
                openGUI(player, info.guiType(), info.page());
            else
                openGUI(player, info.guiType(), info.page(), "offline");

        } else if (player != null && command.equalsIgnoreCase("<respawn>")) {
            if (player.isDead())
                player.spigot().respawn();
        } else {
            if (ConfigOptions.getIntegrations().isPapiEnabled())
                command = new PlaceholderAPIClass().parse(player, command);
            runConsoleCommand(command);
        }
    }

    public static void runConsoleCommand(String command) {
        // for some reason, Bukkit.isPrimaryThread() may return true on folia, but an error will be thrown saying that the command was dispatched async
        NotBounties.getServerImplementation().global().run(() -> Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command));
    }

    public static void runPlayerCommand(Player player, String command) {
        if (!NotBounties.getServerImplementation().isOwnedByCurrentRegion(player)) {
            NotBounties.getServerImplementation().entity(player).run(() -> Bukkit.dispatchCommand(player, command));
        } else {
            Bukkit.dispatchCommand(player, command);
        }
    }


    public static boolean isRequirementCompleted(String requirement, OfflinePlayer player) {
        try {
            String placeholder = requirement.substring(0, requirement.indexOf(" "));
            String operator = requirement.substring(requirement.indexOf(" ") + 1, requirement.lastIndexOf(" "));
            String value = requirement.substring(requirement.lastIndexOf(" ") + 1);
            Object parsedValue = parseValue(value);

            if ((placeholder.contains("%") && ConfigOptions.getIntegrations().isPapiEnabled()) || (placeholder.contains("{") && placeholder.contains("}"))) {
                String parsed = Messages.parse(placeholder, MessageContext.builder().withPrefix(false).receiver(player).build()).join();
                Object parsedPlaceholder = parseValue(parsed);

                // value types don't match
                if (parsedValue instanceof Boolean && !(parsedPlaceholder instanceof Boolean)
                        || parsedValue instanceof Integer && !(parsedPlaceholder instanceof Integer)
                        || parsedValue instanceof Double && !(parsedPlaceholder instanceof Double)
                        || parsedValue instanceof String && !(parsedPlaceholder instanceof String)) {
                    return false;
                }
                return compareObjects(parsedValue, parsedPlaceholder, operator);
            } else {
                String customModelData = "-1";
                if (placeholder.contains("<") && placeholder.contains(">"))
                    customModelData = placeholder.substring(placeholder.indexOf("<") + 1, placeholder.indexOf(">"));
                placeholder = placeholder.substring(0, placeholder.indexOf("<"));
                // check if it is a material
                if (player.isOnline() && player.getPlayer() != null) {
                    Material m = Material.getMaterial(placeholder);
                    if (m != null && (parsedValue instanceof Integer || parsedValue instanceof Double)) {
                            int reqValue = parsedValue instanceof Double d ? d.intValue() : (int) parsedValue;
                            int playerValue = checkAmount(player.getPlayer(), m, customModelData);
                            return compareObjects(reqValue, playerValue, operator);
                        }

                }
            }
        } catch (IndexOutOfBoundsException e) {
            plugin.getLogger().warning("Could not check requirement: " + requirement + "\nIs it formatted properly?");
        }
        return false;
    }

    private static Object parseValue(String str) {
        if (str.equalsIgnoreCase("true"))
            return true;
        if (str.equalsIgnoreCase("false"))
            return false;

        try {
            return tryParse(str);
        } catch (NumberFormatException e) {
            return str;
        }
    }

    public static boolean compareObjects(Object parsedValue, Object parsedPlaceholder, String operator) {
        if (parsedValue instanceof Boolean) {
            boolean a = (boolean) parsedValue;
            boolean b = (boolean) parsedPlaceholder;
            if (operator.equalsIgnoreCase("!=")) {
                return a != b;
            }
            return a == b;
        } else if (parsedValue instanceof Integer) {
            int a = (int) parsedValue;
            int b = (int) parsedPlaceholder;
            if (operator.equalsIgnoreCase("!=")) {
                return a != b;
            }
            if (operator.equalsIgnoreCase("=") || operator.equalsIgnoreCase("==")) {
                return a == b;
            }
            if (operator.equalsIgnoreCase(">=")) {
                return b >= a;
            }
            if (operator.equalsIgnoreCase("<=")) {
                return b <= a;
            }
            if (operator.equalsIgnoreCase(">")) {
                return b > a;
            }
            if (operator.equalsIgnoreCase("<")) {
                return b < a;
            }
            return b >= a;
        } else if (parsedValue instanceof Double) {
            double a = (double) parsedValue;
            double b = (double) parsedPlaceholder;
            if (operator.equalsIgnoreCase("!=")) {
                return a != b;
            }
            if (operator.equalsIgnoreCase("=") || operator.equalsIgnoreCase("==")) {
                return a == b;
            }
            if (operator.equalsIgnoreCase(">=")) {
                return b >= a;
            }
            if (operator.equalsIgnoreCase("<=")) {
                return b <= a;
            }
            if (operator.equalsIgnoreCase(">")) {
                return b > a;
            }
            if (operator.equalsIgnoreCase("<")) {
                return b < a;
            }
            return b >= a;
        } else if (parsedValue instanceof String a) {
            String b = (String) parsedPlaceholder;
            if (operator.equalsIgnoreCase("!=")) {
                return !a.equalsIgnoreCase(b);
            }
            return a.equalsIgnoreCase(b);
        }
        return false;
    }

    private static Sound parseSound(String sound) {
        NamespacedKey key = NamespacedKey.fromString(sound.toLowerCase(Locale.ROOT));
        Sound realSound = key != null ? Registry.SOUNDS.get(key) : null;
        if (realSound == null) {
            try {
                realSound = Sound.valueOf(sound.toUpperCase());
            } catch (IllegalArgumentException e) {
                return null;
            }
        }
        return realSound;
    }
}
