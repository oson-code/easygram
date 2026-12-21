package uz.osoncode.easygram.core.integration;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.telegram.telegrambots.meta.api.methods.AnswerCallbackQuery;
import org.telegram.telegrambots.meta.api.methods.botapimethods.BotApiMethod;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.methods.updatingmessages.EditMessageText;
import org.telegram.telegrambots.meta.api.objects.LinkPreviewOptions;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.ReplyKeyboardRemove;
import uz.osoncode.easygram.core.autoconfigure.CoreAutoConfiguration;
import uz.osoncode.easygram.core.bind.annotation.BotCallbackQuery;
import uz.osoncode.easygram.core.bind.annotation.BotReplyMarkup;
import uz.osoncode.easygram.core.bind.annotation.BotText;
import uz.osoncode.easygram.core.handler.BotHandlerLoader;
import uz.osoncode.easygram.core.model.BotResponse;
import uz.osoncode.easygram.core.reply.PlainReply;
import uz.osoncode.easygram.core.stereotype.BotController;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Regression tests for reply construction: inline-mode callbacks, callback alerts on
 * non-callback updates, explicit markup removal and wildcard collection return types.
 */
class BotReplyFixesIntegrationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withPropertyValues("easygram.token=test-token")
            .withConfiguration(AutoConfigurations.of(CoreAutoConfiguration.class))
            .withUserConfiguration(ReplyController.class);

    @Test
    void editMessage_fromInlineModeCallback_targetsInlineMessageId() {
        runner.run(ctx -> {
            ctx.getBean(BotHandlerLoader.class).run(null);
            BotResponse response = IntegrationTestSupport.dispatch(ctx,
                    IntegrationTestSupport.callbackUpdate("edit", 1L, false));

            assertThat(response.getBotApiMethods())
                    .filteredOn(EditMessageText.class::isInstance)
                    .singleElement()
                    .isInstanceOfSatisfying(EditMessageText.class, edit -> {
                        assertThat(edit.getInlineMessageId()).isEqualTo("inline-42");
                        assertThat(edit.getChatId()).isNull();
                        assertThat(edit.getText()).isEqualTo("edited");
                        assertThat(edit.getLinkPreviewOptions()).isNotNull();
                    });
        });
    }

    @Test
    void editMessage_fromRegularCallback_targetsChatAndMessageId() {
        runner.run(ctx -> {
            ctx.getBean(BotHandlerLoader.class).run(null);
            BotResponse response = IntegrationTestSupport.dispatch(ctx,
                    IntegrationTestSupport.callbackUpdate("edit", 5L, true));

            assertThat(response.getBotApiMethods())
                    .filteredOn(EditMessageText.class::isInstance)
                    .singleElement()
                    .isInstanceOfSatisfying(EditMessageText.class, edit -> {
                        assertThat(edit.getChatId()).isEqualTo("5");
                        assertThat(edit.getMessageId()).isEqualTo(7);
                        assertThat(edit.getInlineMessageId()).isNull();
                    });
        });
    }

    @Test
    void replyWithoutChat_stillAnswersCallback() {
        runner.run(ctx -> {
            ctx.getBean(BotHandlerLoader.class).run(null);
            BotResponse response = IntegrationTestSupport.dispatch(ctx,
                    IntegrationTestSupport.callbackUpdate("ask", 1L, false));

            assertThat(response.getBotApiMethods())
                    .singleElement()
                    .isInstanceOf(AnswerCallbackQuery.class);
        });
    }

    @Test
    void callbackAlert_onMessageUpdate_stillSendsMessage() {
        runner.run(ctx -> {
            ctx.getBean(BotHandlerLoader.class).run(null);
            BotResponse response = IntegrationTestSupport.dispatch(ctx,
                    BotCommandRoutingIntegrationTest.buildMessageUpdate("alert", 1L));

            assertThat(response.getBotApiMethods())
                    .singleElement()
                    .isInstanceOfSatisfying(SendMessage.class, m -> assertThat(m.getText()).isEqualTo("careful"));
        });
    }

    @Test
    void callbackAlert_onCallbackUpdate_onlyAnswersCallback() {
        runner.run(ctx -> {
            ctx.getBean(BotHandlerLoader.class).run(null);
            BotResponse response = IntegrationTestSupport.dispatch(ctx,
                    IntegrationTestSupport.callbackUpdate("alert-cb", 1L, true));

            assertThat(response.getBotApiMethods())
                    .singleElement()
                    .isInstanceOfSatisfying(AnswerCallbackQuery.class, a -> assertThat(a.getShowAlert()).isTrue());
        });
    }

    @Test
    void explicitRemoveMarkup_winsOverBotReplyMarkup() {
        runner.run(ctx -> {
            ctx.getBean(BotHandlerLoader.class).run(null);
            BotResponse response = IntegrationTestSupport.dispatch(ctx,
                    BotCommandRoutingIntegrationTest.buildMessageUpdate("remove", 1L));

            assertThat(response.getBotApiMethods())
                    .singleElement()
                    .isInstanceOfSatisfying(SendMessage.class,
                            m -> assertThat(m.getReplyMarkup()).isInstanceOf(ReplyKeyboardRemove.class));
        });
    }

    @Test
    void wildcardCollectionReturnType_isSent() {
        runner.run(ctx -> {
            ctx.getBean(BotHandlerLoader.class).run(null);
            BotResponse response = IntegrationTestSupport.dispatch(ctx,
                    BotCommandRoutingIntegrationTest.buildMessageUpdate("many", 1L));

            assertThat(response.getBotApiMethods()).hasSize(2);
        });
    }

    @BotController
    public static class ReplyController {

        @BotCallbackQuery("edit")
        public PlainReply edit() {
            return PlainReply.of("edited").withEditMessage()
                    .withLinkPreviewOptions(LinkPreviewOptions.builder().isDisabled(true).build());
        }

        @BotCallbackQuery("ask")
        public PlainReply ask() {
            return PlainReply.of("answered").asAnswerCallbackQuery();
        }

        @BotText("alert")
        public PlainReply alert() {
            return PlainReply.of("careful").withCallbackAlert();
        }

        @BotCallbackQuery("alert-cb")
        public PlainReply alertCallback() {
            return PlainReply.of("careful").withCallbackAlert();
        }

        @BotText("remove")
        @BotReplyMarkup("main_menu")
        public PlainReply remove() {
            return PlainReply.of("bye").removeMarkup();
        }

        @BotText("many")
        public List<? extends BotApiMethod<?>> many() {
            return List.of(
                    SendMessage.builder().chatId(1L).text("one").build(),
                    SendMessage.builder().chatId(1L).text("two").build());
        }
    }
}
