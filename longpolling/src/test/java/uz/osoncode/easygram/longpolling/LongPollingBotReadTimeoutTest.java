package uz.osoncode.easygram.longpolling;

import okhttp3.OkHttpClient;
import okhttp3.Interceptor;
import org.junit.jupiter.api.Test;

import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests that the long-polling client never times out before Telegram answers an idle
 * {@code getUpdates} request.
 */
class LongPollingBotReadTimeoutTest {

    @Test
    void defaultClient_readTimeoutIsRaisedAbovePollTimeout() {
        OkHttpClient client = new OkHttpClient();   // 10 s read timeout
        OkHttpClient adjusted = LongPollingBot.ensureReadTimeout(client, 50);

        assertThat(adjusted.readTimeoutMillis()).isEqualTo(65_000);
    }

    @Test
    void adjustedClient_keepsInterceptors() {
        Interceptor interceptor = chain -> chain.proceed(chain.request());
        OkHttpClient client = new OkHttpClient.Builder().addInterceptor(interceptor).build();

        OkHttpClient adjusted = LongPollingBot.ensureReadTimeout(client, 50);

        assertThat(adjusted.interceptors()).containsExactly(interceptor);
    }

    @Test
    void sufficientTimeout_clientIsReturnedUnchanged() {
        OkHttpClient client = new OkHttpClient.Builder().readTimeout(100, TimeUnit.SECONDS).build();
        assertThat(LongPollingBot.ensureReadTimeout(client, 50)).isSameAs(client);
    }

    @Test
    void noTimeout_clientIsReturnedUnchanged() {
        OkHttpClient client = new OkHttpClient.Builder().readTimeout(0, TimeUnit.SECONDS).build();
        assertThat(LongPollingBot.ensureReadTimeout(client, 50)).isSameAs(client);
    }

    @Test
    void shortCallTimeout_isRaisedToo() {
        OkHttpClient client = new OkHttpClient.Builder()
                .readTimeout(0, TimeUnit.SECONDS)
                .callTimeout(30, TimeUnit.SECONDS)
                .build();

        OkHttpClient adjusted = LongPollingBot.ensureReadTimeout(client, 50);

        assertThat(adjusted.callTimeoutMillis()).isEqualTo(65_000);
        assertThat(adjusted.readTimeoutMillis()).isZero();
    }
}
