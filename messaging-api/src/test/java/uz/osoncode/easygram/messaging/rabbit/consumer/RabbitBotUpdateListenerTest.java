package uz.osoncode.easygram.messaging.rabbit.consumer;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.telegram.telegrambots.meta.api.objects.Update;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * Tests the failure policy of {@link RabbitBotUpdateListener}: failed messages are rejected
 * without requeue (so a configured Dead-Letter Exchange receives them) instead of being ACKed.
 */
class RabbitBotUpdateListenerTest {

    private final RabbitConsumerBot bot = mock(RabbitConsumerBot.class);
    private final RabbitBotUpdateListener listener = new RabbitBotUpdateListener(bot, ObjectMapper::new);

    @Test
    void validMessage_isProcessed() {
        assertThatNoException().isThrownBy(() -> listener.onMessage(message("{\"update_id\": 1}")));
        verify(bot).handleUpdate(any(Update.class));
    }

    @Test
    void malformedJson_isRejectedWithoutRequeue() {
        assertThatThrownBy(() -> listener.onMessage(message("{ not json")))
                .isInstanceOf(AmqpRejectAndDontRequeueException.class);
    }

    @Test
    void processingFailure_isRejectedWithoutRequeue() {
        RuntimeException failure = new RuntimeException("boom");
        doThrow(failure).when(bot).handleUpdate(any(Update.class));

        assertThatThrownBy(() -> listener.onMessage(message("{\"update_id\": 1}")))
                .isInstanceOf(AmqpRejectAndDontRequeueException.class)
                .hasCause(failure);
    }

    private static Message message(String body) {
        return new Message(body.getBytes(StandardCharsets.UTF_8), new MessageProperties());
    }
}
