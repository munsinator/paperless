package at.technikum.genaiworker.config;

import com.google.genai.Client;
import com.google.genai.types.HttpOptions;
import com.google.genai.types.HttpRetryOptions;
import com.google.genai.types.ClientOptions;
import okhttp3.OkHttpClient;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(GeminiProperties.class)
public class AiConfig {
    @Bean
    public GeminiRetry geminiRetry(GeminiProperties properties) {
        return new GeminiRetry(properties.retry());
    }

    @Bean
    public HttpOptions geminiHttpOptions(GeminiProperties properties) {
        return HttpOptions.builder().timeout(Math.toIntExact(properties.timeout().toMillis()))
                .retryOptions(HttpRetryOptions.builder().attempts(1).build()).build();
    }

    @Bean
    public Client googleGenAiClient(@Value("${spring.ai.google.genai.api-key}") String apiKey,
                                   HttpOptions geminiHttpOptions, GeminiRetry retry) {
        // A custom SDK transport must receive its own timeout settings.
        var timeout = java.time.Duration.ofMillis(geminiHttpOptions.timeout().orElseThrow());
        var httpClient = new OkHttpClient.Builder().retryOnConnectionFailure(false)
                .callTimeout(timeout).connectTimeout(timeout).readTimeout(timeout).writeTimeout(timeout)
                .addInterceptor(retry).build();
        return Client.builder().vertexAI(false).apiKey(apiKey).httpOptions(geminiHttpOptions)
                .clientOptions(ClientOptions.builder().customHttpClient(httpClient).build()).build();
    }

    @Bean
    public RetryTemplate retryTemplate() {
        // The service's status-aware policy owns retries, not the model's default policy.
        return new RetryTemplate(RetryPolicy.withMaxRetries(0));
    }

    // Creates the abstraction for the genai provider (in our case gemini)
    @Bean
    public ChatClient chatClient(ChatClient.Builder builder) {
        return builder.build();
    }
}
