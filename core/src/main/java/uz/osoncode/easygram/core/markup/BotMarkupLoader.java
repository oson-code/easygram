package uz.osoncode.easygram.core.markup;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.BeanCreationException;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.ApplicationContext;
import org.springframework.core.annotation.AnnotationUtils;
import org.springframework.util.StringUtils;
import uz.osoncode.easygram.core.annotation.BotConfiguration;
import uz.osoncode.easygram.core.annotation.BotMarkup;
import uz.osoncode.easygram.core.chatstate.BotChatState;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Startup component that scans all {@link BotConfiguration} beans for methods
 * annotated with {@link BotMarkup} and registers them in the {@link BotMarkupRegistry}.
 *
 * <p>Markup factory creation — including parameter resolution and reflective invocation —
 * is fully delegated to {@link BotMarkupFactory}. The default implementation,
 * {@link DefaultBotMarkupFactory}, resolves method parameters via the framework's
 * {@code BotArgumentResolverFactory}, enabling arbitrary parameter types in
 * {@code @BotMarkup} methods.</p>
 *
 * <h2>State-bound keyboards</h2>
 * <p>If a {@code @BotMarkup} method is also annotated with
 * {@link BotChatState @BotChatState("STATE")}, the same factory is additionally
 * registered via {@link BotMarkupRegistry#registerForState} for each declared state.
 * This allows handlers that forward to those states to receive the keyboard
 * automatically, without an explicit {@code @BotReplyMarkup} annotation.</p>
 *
 * <p>Override {@link BotMarkupFactory} to customise how markup methods are invoked,
 * or override this bean to customise how they are scanned and registered.</p>
 *
 * <h2>When registration happens</h2>
 * <p>Registration runs in {@link #afterSingletonsInstantiated()} — after every singleton has been
 * created but <em>before</em> any {@link org.springframework.context.SmartLifecycle} component
 * starts. Update sources are lifecycle components (the long-polling session, Kafka and RabbitMQ
 * listener containers, the embedded web server receiving webhooks), so the first update they
 * deliver — including a backlog queued while the bot was down — always finds the registry filled.
 * {@link #run(ApplicationArguments)} is kept for callers that trigger the scan explicitly; it is a
 * no-op once the scan has run.</p>
 *
 * @author Islom Mirsaburov
 * @since 0.0.1
 * @see BotMarkupFactory
 * @see DefaultBotMarkupFactory
 */
@Slf4j
@RequiredArgsConstructor
public class BotMarkupLoader implements SmartInitializingSingleton, ApplicationRunner {

    private final ApplicationContext applicationContext;
    private final BotMarkupRegistry markupRegistry;
    private final BotMarkupFactory botMarkupFactory;

    /** Guards against scanning twice (lifecycle callback plus an explicit {@link #run} call). */
    private final AtomicBoolean loaded = new AtomicBoolean();

    /**
     * Scans and registers once all singletons exist, before update sources start.
     */
    @Override
    public void afterSingletonsInstantiated() {
        load();
    }

    /**
     * Same as {@link #load()}; a no-op when the scan already ran during context refresh.
     *
     * @param args application arguments (not used)
     */
    @Override
    public void run(ApplicationArguments args) {
        load();
    }

    /**
     * Scans {@link BotConfiguration} beans and registers their {@link BotMarkup} methods; runs once.
     */
    public void load() {
        if (!loaded.compareAndSet(false, true)) {
            return;
        }
        Map<String, Object> configBeans =
                applicationContext.getBeansWithAnnotation(BotConfiguration.class);

        int totalMarkups = 0;
        for (Object bean : configBeans.values()) {
            Class<?> targetClass = AopUtils.getTargetClass(bean);
            for (Method method : targetClass.getDeclaredMethods()) {
                BotMarkup annotation = AnnotationUtils.findAnnotation(method, BotMarkup.class);
                if (Objects.isNull(annotation)) {
                    continue;
                }
                if (!StringUtils.hasText(annotation.value())) {
                    throw new BeanCreationException(
                            "BotMarkupLoader",
                            "@BotMarkup on method '" + targetClass.getName() + "#" + method.getName()
                            + "' has a blank value. Provide a non-blank markup name.");
                }
                var factory = botMarkupFactory.create(bean, method);
                markupRegistry.register(annotation.value(), factory);
                log.debug("Registered markup: name='{}' method={}.{}",
                        annotation.value(), targetClass.getSimpleName(), method.getName());
                totalMarkups++;

                BotChatState chatState = AnnotationUtils.findAnnotation(method, BotChatState.class);
                if (Objects.nonNull(chatState)) {
                    if (chatState.value().length == 0) {
                        log.warn("@BotChatState on @BotMarkup method '{}' has an empty value array — " +
                                "no state-bound keyboard will be registered. " +
                                "Specify at least one state name to enable auto-attachment.",
                                method.getName());
                    } else {
                        for (String state : chatState.value()) {
                            markupRegistry.registerForState(state, factory);
                            log.debug("Registered state-bound markup: name='{}' state='{}'",
                                    annotation.value(), state);
                        }
                    }
                }
            }
        }
        log.info("Markup registry loaded: {} markup(s) registered", totalMarkups);
    }
}

