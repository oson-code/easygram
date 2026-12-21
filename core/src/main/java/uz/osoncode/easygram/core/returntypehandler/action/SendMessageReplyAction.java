package uz.osoncode.easygram.core.returntypehandler.action;

import lombok.extern.slf4j.Slf4j;
import uz.osoncode.easygram.core.markup.BotMarkupRegistry;
import uz.osoncode.easygram.core.model.BotRequest;
import uz.osoncode.easygram.core.model.BotResponse;
import uz.osoncode.easygram.core.reply.ReplyOptions;
import uz.osoncode.easygram.core.returntypehandler.BotReplyAction;
import uz.osoncode.easygram.core.returntypehandler.BotReplyMessageHelper;

import java.util.Objects;
import java.util.Optional;

/**
 * Default {@link BotReplyAction} that sends a new message via {@code sendMessage}.
 *
 * <p>Fires when the reply is not a callback alert for a callback query, and either the
 * {@code editMessage} flag is {@code false} or the current update is not a callback query (so
 * there is nothing to edit). When the update has no chat to send to, the message is skipped with
 * a warning instead of failing the remaining actions.</p>
 *
 * @author Islom Mirsaburov
 * @since 0.0.6
 */
@Slf4j
public class SendMessageReplyAction implements BotReplyAction {

    private final Optional<BotMarkupRegistry> markupRegistry;

    /**
     * Creates a new {@code SendMessageReplyAction}.
     *
     * @param markupRegistry the markup registry used to resolve pre-registered keyboards by ID;
     *                       may be {@link java.util.Optional#empty()} when no registry is configured
     */
    public SendMessageReplyAction(Optional<BotMarkupRegistry> markupRegistry) {
        this.markupRegistry = markupRegistry;
    }

    @Override
    public boolean supports(ReplyOptions options, BotRequest request) {
        boolean callbackUpdate = request.getUpdate().hasCallbackQuery();
        // A callback alert replaces the message only when there is a callback to answer;
        // on any other update the message is still sent.
        return !(options.callbackAlert() && callbackUpdate)
                && (!options.editMessage() || !callbackUpdate);
    }

    @Override
    public void execute(BotRequest request, BotResponse response, String resolvedText, ReplyOptions options) {
        if (Objects.isNull(request.getChat())) {
            // e.g. a callback from an inline-mode message or an inline query: there is no chat to
            // send to. Skip (instead of failing) so that later actions — such as answering the
            // callback query — still run.
            log.warn("Cannot send reply for update {}: no chat associated with this update — message skipped",
                    request.getUpdate().getUpdateId());
            return;
        }
        BotReplyMessageHelper.addReply(
                response, request, resolvedText,
                false,
                options.keyboard(), options.removeMarkup(),
                markupRegistry, options.markupId(), options.markupParams(),
                options.toSendReplyOptions());
    }

    @Override
    public int getOrder() {
        return 10;
    }
}
