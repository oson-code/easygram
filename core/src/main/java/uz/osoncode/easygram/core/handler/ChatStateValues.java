package uz.osoncode.easygram.core.handler;

import uz.osoncode.easygram.core.chatstate.BotChatState;

import java.util.Arrays;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Normalises the values of a {@link BotChatState} annotation.
 *
 * <p>Blank values (including {@link BotChatState#ANY}) are dropped, because "any state" is
 * expressed by the absence of a restriction, and duplicates are removed. An annotation whose
 * normalised set is empty therefore places no restriction on the chat state.</p>
 *
 * @author Islom Mirsaburov
 * @since 0.0.7
 */
public final class ChatStateValues {

    private ChatStateValues() {
    }

    /**
     * Returns the normalised, immutable set of states required by {@code chatState}.
     *
     * @param chatState the effective annotation; may be {@code null}
     * @return the required states; empty when {@code chatState} is {@code null}, has no values,
     *         or only blank values (no restriction)
     */
    public static Set<String> requiredStates(BotChatState chatState) {
        if (Objects.isNull(chatState)) {
            return Set.of();
        }
        return Arrays.stream(chatState.value())
                .filter(Objects::nonNull)
                .filter(s -> !s.isBlank())
                .collect(Collectors.toUnmodifiableSet());
    }

    /**
     * Returns a deterministic key for the required states of {@code chatState}, used for
     * duplicate-mapping detection.
     *
     * @param chatState the effective annotation; may be {@code null}
     * @return the sorted, comma-joined required states; empty when there is no restriction
     */
    public static String key(BotChatState chatState) {
        return requiredStates(chatState).stream().sorted().collect(Collectors.joining(","));
    }
}
