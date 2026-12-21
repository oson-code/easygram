package uz.osoncode.easygram.core.returntypehandler.action;

import uz.osoncode.easygram.core.markup.BotMarkupRegistry;
import uz.osoncode.easygram.core.model.BotRequest;
import uz.osoncode.easygram.core.model.BotResponse;
import uz.osoncode.easygram.core.reply.ReplyOptions;
import uz.osoncode.easygram.core.returntypehandler.BotReplyAction;
import uz.osoncode.easygram.core.returntypehandler.BotReplyMessageHelper;

import java.util.Optional;

/**
 * Default {@link BotReplyAction} that edits the originating message via
 * {@code editMessageText} / {@code editMessageReplyMarkup}.
 *
 * <p>Fires when the reply has {@code editMessage = true}, the update originates from a
 * callback query, and the reply is not a callback-alert.</p>
 *
 * @author Islom Mirsaburov
 * @since 0.0.6
 */
public class EditMessageReplyAction implements BotReplyAction {

    private final Optional<BotMarkupRegistry> markupRegistry;

    /**
     * Creates a new {@code EditMessageReplyAction}.
     *
     * @param markupRegistry the markup registry used to resolve pre-registered keyboards by ID;
     *                       may be {@link java.util.Optional#empty()} when no registry is configured
     */
    public EditMessageReplyAction(Optional<BotMarkupRegistry> markupRegistry) {
        this.markupRegistry = markupRegistry;
    }

    @Override
    public boolean supports(ReplyOptions options, BotRequest request) {
        // editMessage only applies to callback updates, where a callback alert takes precedence.
        return options.editMessage()
                && request.getUpdate().hasCallbackQuery()
                && !options.callbackAlert();
    }

    @Override
    public void execute(BotRequest request, BotResponse response, String resolvedText, ReplyOptions options) {
        BotReplyMessageHelper.addReply(
                response, request, resolvedText,
                true,
                options.keyboard(), options.removeMarkup(),
                markupRegistry, options.markupId(), options.markupParams(),
                options.toSendReplyOptions());
    }

    @Override
    public int getOrder() {
        return 10;
    }
}
