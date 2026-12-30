package me.jadenp.notbounties.ui.gui;

import me.jadenp.notbounties.data.Bounty;
import me.jadenp.notbounties.NotBounties;
import me.jadenp.notbounties.features.*;
import me.jadenp.notbounties.features.settings.display.BountyTracker;
import me.jadenp.notbounties.features.settings.display.map.BountyMap;
import me.jadenp.notbounties.features.settings.money.NumberFormatting;
import net.md_5.bungee.api.chat.*;
import net.md_5.bungee.api.chat.hover.content.Text;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;


import static me.jadenp.notbounties.features.LanguageOptions.*;

public class GUIClicks {
    enum ClickAction {
        POSTER, TRACKER, VIEW, REMOVE, EDIT, NONE
    }
    private static String playerRight;
    private static String playerLeft;
    private static String playerMiddle;
    private static String playerBedrock;
    private static String playerDrop;
    private static String adminRight;
    private static String adminLeft;
    private static String adminMiddle;
    private static String adminBedrock;
    private static String adminDrop;
    public static void loadConfiguration(ConfigurationSection configuration) {
        playerRight = configuration.getString("right");
        playerLeft = configuration.getString("left");
        playerMiddle = configuration.getString("middle");
        playerBedrock = configuration.getString("bedrock");
        playerDrop = configuration.getString("drop");
        adminRight = configuration.getString("admin.right");
        adminLeft = configuration.getString("admin.left");
        adminMiddle = configuration.getString("admin.middle");
        adminBedrock = configuration.getString("admin.bedrock");
        adminDrop = configuration.getString("admin.drop");
    }

    private static ClickAction getClickActionOrNone(@Nullable String action) {
        if (action == null)
            return ClickAction.NONE;
        try {
            return ClickAction.valueOf(action.toUpperCase());
        } catch (IllegalArgumentException e) {
            return ClickAction.NONE;
        }
    }

    public static CompletableFuture<List<String>> getClickLore(Player player, boolean buyBack, double buyBackPrice) {
        List<String> lore = new ArrayList<>();
        boolean admin = player.hasPermission(NotBounties.getAdminPermission());
        if (admin && usingActions(ClickAction.REMOVE, false, true))
            lore.addAll(getListMessage("remove-bounty-lore"));
        if (admin && usingActions(ClickAction.EDIT, false, true))
            lore.addAll(getListMessage("edit-bounty-lore"));
        if (buyBack && (!admin || !usingActions(ClickAction.REMOVE, false, true))) // only add buy back if there isn't an admin remove action
            lore.addAll(getListMessage("buy-back-lore").stream().map(bbLore -> bbLore.replace("{amount}", NumberFormatting.getCurrencyPrefix() + NumberFormatting.formatNumber(buyBackPrice) + NumberFormatting.getCurrencySuffix())).toList());
        if ((BountyMap.isGiveOwn() || player.hasPermission("notbounties.spawnposter")) && usingActions(ClickAction.POSTER, buyBack, admin))
            lore.addAll(getListMessage("give-poster-lore"));
        if ((BountyTracker.isEnabled() && (BountyTracker.isGiveOwnTracker() || BountyTracker.isWriteEmptyTrackers() || admin || player.hasPermission("notbounties.spawntracker") || player.hasPermission("notbounties.tracker.writeempty")) && player.hasPermission("notbounties.tracker")) && usingActions(ClickAction.TRACKER, buyBack, admin))
            lore.addAll(getListMessage("give-tracker-lore"));
        if (usingActions(ClickAction.VIEW, buyBack, admin))
            lore.addAll(getListMessage("view-bounty-lore"));
        return Messages.parse(lore, MessageContext.builder().receiver(player).build());
    }

    private static boolean usingActions(ClickAction clickAction, boolean buyBack, boolean admin) {
        if (admin)
            return getClickActionOrNone(adminRight) == clickAction || getClickActionOrNone(adminLeft) == clickAction || getClickActionOrNone(adminMiddle) == clickAction || getClickActionOrNone(adminDrop) == clickAction;
        return getClickActionOrNone(playerRight) == clickAction || (getClickActionOrNone(playerLeft) == clickAction && !buyBack) || getClickActionOrNone(playerMiddle) == clickAction || getClickActionOrNone(playerDrop) == clickAction;
    }

    /**
     * Run click actions for a player clicking on a bounty in the bounty-gui.
     * ClickType.UNKNOWN will run a bedrock click
     * @param player Player to execute the click actions
     * @param bounty Bounty that the player clicked,
     * @param clickType Type of click
     */
    public static void runClickActions(Player player, Bounty bounty, ClickType clickType) {
        NotBounties.debugMessage("Running " + clickType.name() + " click action for " + player.getName(), false);
        switch (clickType) {
            case RIGHT -> {
                if (player.hasPermission(NotBounties.getAdminPermission())) {
                    runAction(player, bounty, adminRight);
                } else {
                    runAction(player, bounty, playerRight);
                }
            }
            case LEFT -> {
                if (player.hasPermission(NotBounties.getAdminPermission())) {
                    runAction(player, bounty, adminLeft);
                } else {
                    if (player.getUniqueId().equals(bounty.getUUID()) && ConfigOptions.getMoney().isBuyOwn() && player.hasPermission("notbounties.buyown")) {
                        runAction(player, bounty, "REMOVE"); // buy back
                    } else {
                        runAction(player, bounty, playerLeft);
                    }
                }
            }
            case MIDDLE -> {
                if (player.hasPermission(NotBounties.getAdminPermission())) {
                    runAction(player, bounty, adminMiddle);
                } else {
                    runAction(player, bounty, playerMiddle);
                }
            }
            case UNKNOWN -> {
                // bedrock
                if (player.hasPermission(NotBounties.getAdminPermission())) {
                    runAction(player, bounty, adminBedrock);
                } else {
                    runAction(player, bounty, playerBedrock);
                }
            }
            case DROP -> {
                if (player.hasPermission(NotBounties.getAdminPermission())) {
                    runAction(player, bounty, adminDrop);
                } else {
                    runAction(player, bounty, playerDrop);
                }
            }
            default -> {
                // click type not registered - ignore
            }
        }
    }

    private static void runAction(Player player, Bounty bounty, String clickAction) {
        switch (getClickActionOrNone(clickAction)) {
            case EDIT:
                if (player.hasPermission(NotBounties.getAdminPermission())) {
                    player.closeInventory();
                    CompletableFuture<TextComponent> message =  Messages.getTextComponent(LanguageOptions.getMessage("edit-bounty-clickable"),
                            MessageContext.builder()
                                    .placeholder("receiver", bounty.getName())
                                    .receiver(player)
                                    .build());
                    message.thenAccept(msg -> {
                        msg.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, new Text(msg.getText())));
                        msg.setClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, "/" + ConfigOptions.getPluginBountyCommands().getFirst() + " edit " + bounty.getName() + " "));
                        NotBounties.getServerImplementation().entity(player).run(() -> player.spigot().sendMessage(msg));
                    });
                }
                break;
            case REMOVE:
                if (player.hasPermission(NotBounties.getAdminPermission())) {
                    GUI.openGUI(player, "confirm", 1, bounty.getUUID(), 0);
                } else if (player.getUniqueId().equals(bounty.getUUID()) && ConfigOptions.getMoney().isBuyOwn() && player.hasPermission("notbounties.buyown")) {
                    // buy back
                    double balance = NumberFormatting.getBalance(player);
                    if (balance >= (int) (bounty.getTotalDisplayBounty() * ConfigOptions.getMoney().getBuyOwnCostMultiply())) {
                        GUI.openGUI(player, "confirm", 1, bounty.getUUID(), (ConfigOptions.getMoney().getBuyOwnCostMultiply() * bounty.getTotalDisplayBounty()));
                    } else {
                        Messages.send(player, getMessage("broke"), MessageContext.builder().amount(bounty.getTotalDisplayBounty() * ConfigOptions.getMoney().getBuyOwnCostMultiply()).receiver(player).build());
                    }
                }
                break;
            case POSTER:
                if (BountyMap.isGiveOwn() || player.hasPermission("notbounties.spawnposter")) {
                    player.closeInventory();
                    ConfigOptions.runGUIPluginCommand(player, "poster " + bounty.getName());
                }
                break;
            case TRACKER:
                if (BountyTracker.isEnabled() && (player.hasPermission(NotBounties.getAdminPermission()) || player.hasPermission("notbounties.tracker"))) {
                    player.closeInventory();
                    ConfigOptions.runGUIPluginCommand(player, "tracker " + bounty.getName());
                }
                break;
            case VIEW:
                GUI.openGUI(player, "view-bounty", 1, bounty.getUUID());
                break;
            case NONE:
                // run command
                if (clickAction != null && !clickAction.isEmpty() && !clickAction.equalsIgnoreCase("none")) {
                    ActionCommands.executeCommands(player, Collections.singletonList(clickAction));
                }
                break;
        }
    }
}
