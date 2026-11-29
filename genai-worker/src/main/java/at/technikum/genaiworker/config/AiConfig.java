package at.technikum.genaiworker.config;

import com.google.genai.Client;
import com.google.genai.types.HttpOptions;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(GeminiProperties.class)
public class AiConfig {
    @Bean
    public HttpOptions geminiHttpOptions(GeminiProperties properties) {
        return HttpOptions.builder().timeout(Math.toIntExact(properties.timeout().toMillis())).build();
    }

    @Bean
    public Client googleGenAiClient(@Value("${spring.ai.google.genai.api-key}") String apiKey,
                                   HttpOptions geminiHttpOptions) {
        return Client.builder().vertexAI(false).apiKey(apiKey).httpOptions(geminiHttpOptions).build();
    }

    // Creates the abstraction for the genai provider (in our case gemini)
    @Bean
    public ChatClient chatClient(ChatClient.Builder builder) {
        return builder.build();
    }
}
