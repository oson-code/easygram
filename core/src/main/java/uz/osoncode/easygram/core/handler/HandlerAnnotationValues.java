package uz.osoncode.easygram.core.handler;

import java.lang.annotation.Annotation;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;

/**
 * Package-private helper that reads the {@code String[] value()} element of a routing annotation.
 *
 * <p>Shared by {@link BotHandlerLoader} (duplicate-mapping detection) and
 * {@link DefaultBotMethodHandlerFactory} (catch-all detection) so both agree on what an
 * "empty" routing annotation is.</p>
 *
 * @author Islom Mirsaburov
 * @since 0.1.0
 */
final class HandlerAnnotationValues {

    private HandlerAnnotationValues() {
    }

    /**
     * Extracts the {@code String[] value()} from a routing annotation via reflection.
     *
     * <p>Annotations without such an element (e.g. {@code @BotContact}) yield an empty list.</p>
     *
     * @param annotation the annotation instance to inspect; may be {@code null}
     * @return the annotation values, or an empty list if none are available
     */
    static List<String> extract(Annotation annotation) {
        if (annotation == null) {
            return List.of();
        }
        try {
            Method valueMethod = annotation.annotationType().getMethod("value");
            Object result = valueMethod.invoke(annotation);
            if (result instanceof String[] arr) {
                return Arrays.asList(arr);
            }
        } catch (NoSuchMethodException | InvocationTargetException | IllegalAccessException ignored) {
            // annotation has no String[] value() — treat as wildcard
        }
        return List.of();
    }

    /**
     * Returns {@code true} if the annotation declares a {@code String[] value()} element and it
     * is empty — i.e. the annotation is used as a catch-all for its update kind.
     *
     * @param annotation the annotation instance to inspect; may be {@code null}
     * @return {@code true} for an explicitly empty {@code String[] value()}
     */
    static boolean hasEmptyValueArray(Annotation annotation) {
        if (annotation == null) {
            return false;
        }
        try {
            Object result = annotation.annotationType().getMethod("value").invoke(annotation);
            return result instanceof String[] arr && arr.length == 0;
        } catch (NoSuchMethodException | InvocationTargetException | IllegalAccessException ignored) {
            return false;
        }
    }
}
