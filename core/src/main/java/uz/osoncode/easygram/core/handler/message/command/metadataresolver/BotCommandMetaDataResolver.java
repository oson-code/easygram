package uz.osoncode.easygram.core.handler.message.command.metadataresolver;

import uz.osoncode.easygram.core.bind.annotation.BotCommand;
import uz.osoncode.easygram.core.handler.metadataresolver.BotMetaDataSpecResolver;
import uz.osoncode.easygram.core.model.BotMetadata;
import uz.osoncode.easygram.core.model.BotRequest;

import java.util.Objects;

/**
 * Metadata resolver for the {@link BotCommand} annotation.
 *
 * <p>Determines whether an incoming {@link BotRequest} contains a bot command message
 * whose command name matches one of the values declared in the {@link BotCommand} annotation.
 * The leading {@code "/"} character is stripped from both the message text and the annotation
 * values before comparison, so both {@code "/start"} and {@code "start"} are treated equally.
 *
 * @author Islom Mirsaburov
 * @since 0.0.1
 */
public class BotCommandMetaDataResolver implements BotMetaDataSpecResolver<BotCommand> {

    /**
     * Returns the annotation type handled by this resolver.
     *
     * @return the {@link BotCommand} annotation class.
     */
    @Override
    public Class<BotCommand> getAnnotationType() {
        return BotCommand.class;
    }

    /**
     * Returns {@code true} if the update contains a message that starts with {@code "/"}
     * and whose command name (the first token, without the leading slash) equals one of
     * the values specified in the {@link BotCommand} annotation.
     *
     * <p>Annotation values may include or omit the leading {@code "/"} — both forms are
     * normalized before comparison. Only the command portion (before any whitespace) is compared,
     * so {@code "/start arg"} matches a handler declared for {@code "start"}. A
     * {@code @username} suffix is accepted only when it names this bot (or when the bot's username
     * is not yet known). An empty {@code value()} matches every command addressed to this bot.
     *
     * @param botRequest the current bot request containing the Telegram {@code Update}.
     * @param annotation the {@link BotCommand} annotation declared on the handler method.
     * @return {@code true} if the message command matches any of the annotation's values;
     *         {@code false} otherwise.
     */
    @Override
    public boolean support(BotRequest botRequest, BotCommand annotation) {
        if (botRequest.getUpdate().hasMessage()
                && botRequest.getUpdate().getMessage().hasText()
                && botRequest.getUpdate().getMessage().getText().startsWith("/")) {
            // The command ends at the first whitespace of any kind ("/start\npayload" is "/start").
            String commandPart = botRequest.getUpdate().getMessage().getText().split("\\s+", 2)[0].substring(1);
            // Strip the @BotUsername suffix used in group chats — but only when it addresses this
            // bot: "/start@OtherBot" is meant for another bot in the same group.
            int atIndex = commandPart.indexOf('@');
            String messageText = commandPart;
            if (atIndex >= 0) {
                if (!isAddressedToThisBot(botRequest, commandPart.substring(atIndex + 1))) {
                    return false;
                }
                messageText = commandPart.substring(0, atIndex);
            }
            // An empty value() is a catch-all for every command addressed to this bot.
            if (annotation.value().length == 0) return true;
            for (String text : annotation.value()) {
                text = text.startsWith("/") ? text.substring(1) : text;
                if (messageText.equals(text)) return true;
            }
        }
        return false;
    }

    /**
     * Returns {@code true} if the {@code @username} suffix of a command names this bot.
     * When the bot's username is not known (metadata not yet available), the suffix is accepted.
     */
    private static boolean isAddressedToThisBot(BotRequest botRequest, String addressedUsername) {
        BotMetadata metadata = botRequest.getBotMetadata();
        if (Objects.isNull(metadata) || Objects.isNull(metadata.getUsername())) {
            return true;
        }
        return metadata.getUsername().equalsIgnoreCase(addressedUsername);
    }
}
