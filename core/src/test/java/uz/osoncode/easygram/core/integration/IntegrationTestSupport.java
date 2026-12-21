package uz.osoncode.easygram.core.integration;

import org.springframework.context.ApplicationContext;
import org.telegram.telegrambots.meta.api.objects.CallbackQuery;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.User;
import org.telegram.telegrambots.meta.api.objects.chat.Chat;
import org.telegram.telegrambots.meta.api.objects.message.Message;
import uz.osoncode.easygram.core.dispatcher.BotDispatcher;
import uz.osoncode.easygram.core.exceptionhandler.BotExceptionHandlerRegistry;
import uz.osoncode.easygram.core.filter.BotFilter;
import uz.osoncode.easygram.core.filter.DefaultBotFilterChain;
import uz.osoncode.easygram.core.model.BotMetadata;
import uz.osoncode.easygram.core.model.BotRequest;
import uz.osoncode.easygram.core.model.BotResponse;

import java.util.List;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Shared helpers for integration tests that push a mocked {@link Update} through the real
 * filter chain built from the application context.
 */
final class IntegrationTestSupport {

    private IntegrationTestSupport() {
    }

    /** Dispatches {@code update} through all context filters (sorted, as {@code Bot} does). */
    static BotResponse dispatch(ApplicationContext ctx, Update update) {
        return dispatch(ctx, update, null);
    }

    /** Dispatches {@code update} with the given bot metadata (e.g. to know the bot's username). */
    static BotResponse dispatch(ApplicationContext ctx, Update update, BotMetadata botMetadata) {
        List<BotFilter> filters = ctx.getBeansOfType(BotFilter.class).values().stream().sorted().toList();
        DefaultBotFilterChain chain = new DefaultBotFilterChain(
                filters, ctx.getBean(BotDispatcher.class), ctx.getBean(BotExceptionHandlerRegistry.class));
        BotRequest request = new BotRequest();
        request.setUpdate(update);
        request.setBotMetadata(botMetadata);
        BotResponse response = new BotResponse();
        chain.doFilter(request, response);
        return response;
    }

    /** Builds an update carrying a new text message in a private chat. */
    static Update textUpdate(String text, long chatId) {
        Message message = message(text, chatId);
        Update update = mock(Update.class);
        when(update.hasMessage()).thenReturn(true);
        when(update.getMessage()).thenReturn(message);
        return update;
    }

    /** Builds an update carrying an edited text message in a private chat. */
    static Update editedMessageUpdate(String text, long chatId) {
        Message message = message(text, chatId);
        Update update = mock(Update.class);
        when(update.hasEditedMessage()).thenReturn(true);
        when(update.getEditedMessage()).thenReturn(message);
        return update;
    }

    /** Builds a callback-query update; {@code withMessage=false} mimics an inline-mode callback. */
    static Update callbackUpdate(String data, long chatId, boolean withMessage) {
        User user = user(chatId);
        CallbackQuery callbackQuery = mock(CallbackQuery.class);
        when(callbackQuery.getId()).thenReturn("cb-1");
        when(callbackQuery.getData()).thenReturn(data);
        when(callbackQuery.getFrom()).thenReturn(user);
        if (withMessage) {
            Message message = message("original", chatId);
            when(message.getChatId()).thenReturn(chatId);
            when(message.getMessageId()).thenReturn(7);
            when(callbackQuery.getMessage()).thenReturn(message);
        } else {
            when(callbackQuery.getInlineMessageId()).thenReturn("inline-42");
        }
        Update update = mock(Update.class);
        when(update.hasCallbackQuery()).thenReturn(true);
        when(update.getCallbackQuery()).thenReturn(callbackQuery);
        return update;
    }

    static Message message(String text, long chatId) {
        Chat chat = mock(Chat.class);
        when(chat.getId()).thenReturn(chatId);
        when(chat.getType()).thenReturn("private");
        User user = user(chatId);
        Message message = mock(Message.class);
        when(message.getText()).thenReturn(text);
        when(message.hasText()).thenReturn(text != null);
        when(message.getFrom()).thenReturn(user);
        when(message.getChat()).thenReturn(chat);
        return message;
    }

    private static User user(long id) {
        User user = mock(User.class);
        when(user.getId()).thenReturn(id);
        when(user.getLanguageCode()).thenReturn("en");
        return user;
    }
}
