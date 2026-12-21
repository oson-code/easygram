package uz.osoncode.easygram.messaging.rabbit.consumer;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageListener;
import org.telegram.telegrambots.meta.api.objects.Update;
import uz.osoncode.easygram.core.provider.EasygramObjectMapperProvider;

/**
 * Spring AMQP message listener that consumes Telegram {@link Update} JSON payloads from
 * a configured RabbitMQ queue and forwards them into the bot processing pipeline.
 *
 * <p>Registered programmatically with a
 * {@link org.springframework.amqp.rabbit.listener.SimpleMessageListenerContainer} in
 * {@link uz.osoncode.easygram.messaging.rabbit.consumer.autoconfigure.RabbitConsumerAutoConfiguration}.
 * Queue and connection factory are resolved at startup from
 * {@link uz.osoncode.easygram.messaging.rabbit.EasygramRabbitProperties} and
 * {@link uz.osoncode.easygram.messaging.rabbit.provider.EasygramRabbitConnectionFactoryProvider}.</p>
 *
 * <p><strong>Error handling policy:</strong> any exception during deserialization or processing
 * is logged (including the full stack trace) and the message is <em>rejected without requeue</em>
 * (via {@link AmqpRejectAndDontRequeueException}). A plain rethrow would make the container
 * requeue the message, which for permanent failures (e.g. a malformed payload) creates an
 * infinite redelivery loop. Without a Dead-Letter Exchange (DLX) the rejected message is
 * discarded; configure a DLX on the queue to keep failed messages for inspection or replay.
 * Telegram 4xx rejections never reach this point — they are suppressed by
 * {@code BotApiMethodsSenderFilter} — so the update counts as processed.</p>
 *
 * @author Islom Mirsaburov
 * @since 0.0.1
 */
@Slf4j
@RequiredArgsConstructor
public class RabbitBotUpdateListener implements MessageListener {

    private final RabbitConsumerBot rabbitConsumerBot;
    private final EasygramObjectMapperProvider objectMapperProvider;

    /**
     * Receives a raw AMQP message from the configured RabbitMQ queue, deserializes the body
     * as a Telegram {@link Update} JSON payload, and delegates processing to
     * {@link RabbitConsumerBot#handleUpdate(Update)}.
     *
     * <p><strong>Error handling:</strong> any exception during deserialization or processing is
     * logged with the full stack trace and the message is rejected <strong>without
     * requeue</strong>, so it is dead-lettered when the queue has a Dead-Letter Exchange (DLX)
     * and discarded otherwise. It is never requeued, which would loop forever on permanent
     * failures such as a malformed JSON payload.</p>
     *
     * @param message the raw AMQP message from RabbitMQ
     * @throws AmqpRejectAndDontRequeueException when the message could not be processed
     */
    @Override
    public void onMessage(Message message) {
        log.debug("Received RabbitMQ message: messageId={}", message.getMessageProperties().getMessageId());
        try {
            Update update = objectMapperProvider.provide().readValue(message.getBody(), Update.class);
            rabbitConsumerBot.handleUpdate(update);
        } catch (Exception e) {
            log.error("[messageId={}] Failed to process RabbitMQ message — rejecting without requeue "
                      + "(dead-lettered if the queue has a DLX)",
                    message.getMessageProperties().getMessageId(), e);
            // Reject WITHOUT requeue: a plain rethrow would requeue the same broken message
            // indefinitely, while swallowing (ACK) would bypass any configured Dead-Letter Exchange.
            throw new AmqpRejectAndDontRequeueException("Failed to process RabbitMQ message", e);
        }
    }
}
