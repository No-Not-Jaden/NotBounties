package me.jadenp.notbounties.utils.tasks;

import me.jadenp.notbounties.NotBounties;
import me.jadenp.notbounties.features.MessageContext;
import me.jadenp.notbounties.features.Messages;
import me.jadenp.notbounties.ui.SkinManager;
import me.jadenp.notbounties.utils.LoggedPlayers;
import me.jadenp.notbounties.features.LanguageOptions;
import me.jadenp.notbounties.features.webhook.DiscordWebhook;
import me.jadenp.notbounties.features.webhook.Webhook;
import me.jadenp.notbounties.features.webhook.WebhookField;
import me.jadenp.notbounties.features.webhook.WebhookOptions;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;

import java.io.IOException;
import java.net.URISyntaxException;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

public class WebhookBuilder extends CancelableTask{
    private final Webhook webhook;
    private final WebhookOptions webhookOptions;
    private final UUID receiver;
    private final UUID player;
    private final double amount;
    private final double total;
    private int maxRequests = 50;

    public WebhookBuilder(Webhook webhook, WebhookOptions webhookOptions, UUID receiver, UUID player, double amount, double total) {
        super();
        this.webhook = webhook;
        this.webhookOptions = webhookOptions;
        this.receiver = receiver;
        this.player = player;
        this.amount = amount;
        this.total = total;
    }

    @Override
    public void run() {

        boolean sendEmbed = !webhook.getTitle().isEmpty() || !webhook.getDescription().isEmpty() || !webhook.getFooterText().isEmpty() || webhook.isSendImage();
        UUID avatarUUID = webhook.isSwitchImages() ? receiver : player;
        UUID imageUUID = webhook.isSwitchImages() ? player : receiver;

        boolean avatarLoaded = SkinManager.isSkinLoaded(avatarUUID);
        boolean imageLoaded = SkinManager.isSkinLoaded(imageUUID);
        if ((!avatarLoaded || !imageLoaded) && maxRequests > 0) {
            // check if max requests hit
            maxRequests--;
            if (maxRequests <= 0) {
                NotBounties.debugMessage("Timed out loading skin for " + LoggedPlayers.getPlayerName(avatarUUID) + " or " + LoggedPlayers.getPlayerName(imageUUID), true);
            }
            return;
        }
        this.cancel();
        String avatarURL = LanguageOptions.parseImageURL(WebhookOptions.getAvatarURL(), avatarUUID, avatarLoaded);
        String imageURL = LanguageOptions.parseImageURL(WebhookOptions.getImageURL(), imageUUID, imageLoaded);

        CompletableFuture<String> username = Messages.parse(webhook.getUsername(), MessageContext.builder().player(player).amount(amount).bounty(total).receiver(Bukkit.getOfflinePlayer(receiver)).build());
        CompletableFuture<String> content = Messages.parse(webhook.getMessage(), MessageContext.builder().player(player).amount(amount).bounty(total).receiver(Bukkit.getOfflinePlayer(receiver)).build());

        if (sendEmbed) {
            sendEmbedMessage(username, content, imageURL, avatarURL);
        } else {
            CompletableFuture.allOf(username, content).thenAccept(v -> {
                sendWebhook(null, username.join(), avatarURL, content.join());
            });
        }


    }

    private void sendEmbedMessage(CompletableFuture<String> username, CompletableFuture<String> content, String imageURL, String avatarURL) {
        CompletableFuture<String> title = Messages.parse(webhook.getTitle(), MessageContext.builder().player(player).amount(amount).bounty(total).receiver(Bukkit.getOfflinePlayer(receiver)).build());
        CompletableFuture<String> description = Messages.parse(webhook.getDescription(), MessageContext.builder().player(player).amount(amount).bounty(total).receiver(Bukkit.getOfflinePlayer(receiver)).build());
        CompletableFuture<String> footer = Messages.parse(webhook.getFooterText(), MessageContext.builder().player(player).amount(amount).bounty(total).receiver(Bukkit.getOfflinePlayer(receiver)).build());
        List<CompletableFuture<String>> contentNames = Messages.parse(webhook.getContent().stream().map(WebhookField::getName).toList(), MessageContext.builder().player(player).amount(amount).bounty(total).receiver(Bukkit.getOfflinePlayer(receiver)).build());
        List<CompletableFuture<String>> contentValues = Messages.parse(webhook.getContent().stream().map(WebhookField::getValue).toList(), MessageContext.builder().player(player).amount(amount).bounty(total).receiver(Bukkit.getOfflinePlayer(receiver)).build());
        CompletableFuture.allOf(Stream.of(List.of(title, description, footer, username, content), contentNames, contentValues).flatMap(List::stream).toArray(CompletableFuture[]::new)).thenAccept(v -> {
            DiscordWebhook.EmbedObject embed = new DiscordWebhook.EmbedObject()
                    .setTitle(ChatColor.stripColor(title.join()))
                    .setDescription(ChatColor.stripColor(description.join()))
                    .setColor(webhook.getColor())
                    .setFooter(ChatColor.stripColor(footer.join()), webhook.getFooterURL());
            for (int i = 0; i < webhook.getContent().size(); i++) {
                embed.addField(
                        ChatColor.stripColor(contentNames.get(i).join()),
                        ChatColor.stripColor(contentValues.get(i).join()),
                        webhook.getContent().get(i).isInline()
                );
            }
            if (webhook.isSendImage())
                embed.setImage(imageURL);

            sendWebhook(embed, username.join(), avatarURL, content.join());
        });
    }

    private void sendWebhook(DiscordWebhook.EmbedObject embed, String username, String avatarURL, String content) {
        try {
            webhookOptions.sendEmbed(embed, username, avatarURL, content);
        } catch (IOException | URISyntaxException e) {
            NotBounties.debugMessage("Could not send a discord webhook!", true);

        }
    }
}
