package uz.osoncode.easygram.core.observability;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationRegistry;
import org.junit.jupiter.api.Test;
import org.telegram.telegrambots.meta.api.objects.Update;
import uz.osoncode.easygram.core.bot.BotConfigurer;
import uz.osoncode.easygram.core.bot.BotTransportType;
import uz.osoncode.easygram.core.model.BotRequest;
import uz.osoncode.easygram.core.model.BotResponse;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

/**
 * Tests for {@link BotObservabilityFilter}.
 */
class BotObservabilityFilterTest {

    private final ObservationRegistry registry = ObservationRegistry.create();
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final BotObservabilityFilter filter = new BotObservabilityFilter(
            registry, new BotConfigurer(null, BotTransportType.LONG_POLLING), meters);

    BotObservabilityFilterTest() {
        registry.observationConfig().observationHandler(context -> true);
    }

    @Test
    void observationIsCurrentWhileTheChainRuns() {
        AtomicReference<Observation> current = new AtomicReference<>();

        filter.doFilter(request(), new BotResponse(),
                (req, resp) -> current.set(registry.getCurrentObservation()));

        assertThat(current.get()).isNotNull();
        assertThat(current.get().getContext().getName()).isEqualTo("easygram.update");
        assertThat(registry.getCurrentObservation()).isNull();   // scope closed afterwards
    }

    @Test
    void unhandledException_isCountedOnce() {
        RuntimeException failure = new RuntimeException("boom");
        BotRequest request = request();

        assertThatThrownBy(() -> filter.doFilter(request, new BotResponse(), (req, resp) -> {
            req.setThrowable(failure);
            throw failure;
        })).isSameAs(failure);

        assertThat(meters.counter("easygram.handler.errors", "exception", "RuntimeException").count())
                .isEqualTo(1.0);
    }

    private static BotRequest request() {
        BotRequest request = new BotRequest();
        request.setUpdate(mock(Update.class));
        return request;
    }
}
