package uz.osoncode.easygram.core.filter;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.exceptions.TelegramApiRequestException;
import org.telegram.telegrambots.meta.generics.TelegramClient;
import uz.osoncode.easygram.core.model.BotRequest;
import uz.osoncode.easygram.core.model.BotResponse;

import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Tests for the 4xx-suppression rules of {@link BotApiMethodsSenderFilter}.
 */
class BotApiMethodsSenderFilterTest {

    private final BotApiMethodsSenderFilter filter = new BotApiMethodsSenderFilter();
    private TelegramClient client;
    private BotRequest request;
    private BotResponse response;

    @BeforeEach
    void setUp() {
        client = mock(TelegramClient.class);
        request = new BotRequest();
        request.setUpdate(mock(Update.class));
        request.setTelegramClient(client);
        response = new BotResponse();
        response.addBotApiMethod(SendMessage.builder().chatId(1L).text("x").build());
    }

    @Test
    void badRequest_isSuppressed() throws Exception {
        TelegramApiRequestException error = apiError(400);
        when(client.execute(any(SendMessage.class))).thenThrow(error);
        assertThatNoException().isThrownBy(() -> filter.doFilter(request, response, (rq, rs) -> { }));
    }

    @Test
    void tooManyRequests_isRethrown() throws Exception {
        TelegramApiRequestException error = apiError(429);
        when(client.execute(any(SendMessage.class))).thenThrow(error);
        assertThatThrownBy(() -> filter.doFilter(request, response, (rq, rs) -> { }))
                .hasCause(error);
    }

    @Test
    void missingErrorCode_isRethrownWithoutNpe() throws Exception {
        TelegramApiRequestException error = new TelegramApiRequestException("no code");
        when(client.execute(any(SendMessage.class))).thenThrow(error);
        assertThatThrownBy(() -> filter.doFilter(request, response, (rq, rs) -> { }))
                .hasCause(error);
    }

    private static TelegramApiRequestException apiError(int code) {
        TelegramApiRequestException e = mock(TelegramApiRequestException.class);
        when(e.getErrorCode()).thenReturn(code);
        return e;
    }
}
