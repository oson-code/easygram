package uz.osoncode.easygram.messaging.producer;

/**
 * Identifies the message-broker backend used when this bot publishes updates.
 *
 * <p>Set via {@code easygram.messaging.producer.type}; setting it turns on publishing of every
 * received update to the chosen broker.</p>
 *
 * @author Islom Mirsaburov
 * @since 0.0.5
 */
public enum ProducerType {

    /** Publish Telegram updates to Apache Kafka. */
    KAFKA,

    /** Publish Telegram updates to RabbitMQ. */
    RABBIT
}
