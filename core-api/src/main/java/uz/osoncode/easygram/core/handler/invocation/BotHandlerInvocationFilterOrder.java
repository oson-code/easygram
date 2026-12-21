package uz.osoncode.easygram.core.handler.invocation;

/**
 * Order constants for the built-in {@link BotHandlerInvocationFilter} implementations.
 *
 * <p>These values define the execution sequence of the framework's built-in invocation
 * filters. Filters are sorted by {@link BotHandlerInvocationFilter#getOrder()} ascending.
 * Custom filters insert themselves at the appropriate point in the pipeline:</p>
 * <ul>
 *   <li>a <em>negative</em> order runs <em>before</em> the handler method is invoked — use it
 *       for permission guards or anything that may short-circuit the invocation;</li>
 *   <li>a value between two built-ins runs between them (e.g. {@code 150} sees the
 *       markup-applied return value before it is dispatched);</li>
 *   <li>the default ({@link Integer#MAX_VALUE}) runs after all built-ins.</li>
 * </ul>
 * <p>Since 0.0.7 the built-in values are spaced 100 apart starting at {@code 0}; earlier
 * versions used {@code Integer.MIN_VALUE + n}, which left no room for a filter to run before
 * the method invocation.</p>
 *
 * <table>
 *   <caption>Built-in filter execution order</caption>
 *   <tr><th>Constant</th><th>Value</th><th>Filter</th><th>Purpose</th></tr>
 *   <tr><td>{@link #METHOD_INVOCATION}</td><td>{@code 0}</td>
 *       <td>{@code MethodInvocationFilter}</td>
 *       <td>Resolves method arguments and invokes the controller method reflectively;
 *           sets {@code ctx.returnValue}</td></tr>
 *   <tr><td>{@link #MARKUP_APPLICATION}</td><td>{@code 100}</td>
 *       <td>{@code MarkupApplicationFilter}</td>
 *       <td>Reads {@code @BotReplyMarkup} / {@code @BotClearMarkup} and transforms the
 *           return value (MarkupAware types) or wraps String returns in a markup-aware reply</td></tr>
 *   <tr><td>{@link #RETURN_TYPE_DISPATCH}</td><td>{@code 200}</td>
 *       <td>{@code ReturnTypeDispatchFilter}</td>
 *       <td>Selects the appropriate {@link uz.osoncode.easygram.core.returntypehandler.BotReturnTypeHandler}
 *           and dispatches the (possibly transformed) return value to the response</td></tr>
 *   <tr><td>{@link #CHAT_STATE_UPDATE}</td><td>{@code 300}</td>
 *       <td>{@code ChatStateUpdateFilter}</td>
 *       <td>Applies {@code @BotForwardChatState} / {@code @BotClearChatState} <em>after</em>
 *           the return value has been dispatched (state transitions only on success)</td></tr>
 * </table>
 *
 * @author Islom Mirsaburov
 * @since 0.0.1
 * @see BotHandlerInvocationFilter
 */
public final class BotHandlerInvocationFilterOrder {

    private BotHandlerInvocationFilterOrder() {
    }

    /**
     * Order for the {@code MethodInvocationFilter} — first built-in; resolves arguments and
     * invokes the handler method reflectively, then sets {@code ctx.returnValue}. Custom
     * filters with a negative order run before it.
     */
    public static final int METHOD_INVOCATION = 0;

    /**
     * Order for the {@code MarkupApplicationFilter} — runs at {@code 100}, just
     * after the method has been invoked and {@code ctx.returnValue} has been set.
     * Applies {@code @BotReplyMarkup} / {@code @BotClearMarkup} to the return value,
     * transforming {@link uz.osoncode.easygram.core.markup.MarkupAware} types in-place.
     */
    public static final int MARKUP_APPLICATION = 100;

    /**
     * Order for the {@code ReturnTypeDispatchFilter} — runs at {@code 200}, after
     * markup has been applied. Selects and delegates to the correct
     * {@link uz.osoncode.easygram.core.returntypehandler.BotReturnTypeHandler}.
     */
    public static final int RETURN_TYPE_DISPATCH = 200;

    /**
     * Order for the {@code ChatStateUpdateFilter} — runs at {@code 300}, last among
     * built-ins. Applies {@code @BotForwardChatState} and {@code @BotClearChatState} only after
     * the return value has been successfully dispatched.
     */
    public static final int CHAT_STATE_UPDATE = 300;
}
