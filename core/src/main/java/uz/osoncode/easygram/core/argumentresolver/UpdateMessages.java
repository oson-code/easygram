package uz.osoncode.easygram.core.argumentresolver;

import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.message.Message;

import java.util.Objects;

/**
 * Package-private helper that picks the {@link Message} carried by an {@link Update}.
 *
 * @author Islom Mirsaburov
 * @since 0.0.7
 */
final class UpdateMessages {

    private UpdateMessages() {
    }

    /**
     * Returns the message carried by {@code update}, checking in turn: message, edited message,
     * channel post, edited channel post, business message and edited business message.
     *
     * @param update the incoming update; may be {@code null}
     * @return the first message present, or {@code null} if the update carries none
     */
    static Message effectiveMessage(Update update) {
        if (Objects.isNull(update)) return null;
        if (update.hasMessage()) return update.getMessage();
        if (update.hasEditedMessage()) return update.getEditedMessage();
        if (update.hasChannelPost()) return update.getChannelPost();
        if (update.hasEditedChannelPost()) return update.getEditedChannelPost();
        if (update.hasBusinessMessage()) return update.getBusinessMessage();
        // telegrambots-meta spells this accessor "Buiness" (upstream typo).
        if (update.hasEditedBusinessMessage()) return update.getEditedBuinessMessage();
        return null;
    }
}
