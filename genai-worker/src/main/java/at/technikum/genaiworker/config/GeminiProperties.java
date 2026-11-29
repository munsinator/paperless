package at.technikum.genaiworker.config;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.boot.context.properties.bind.ConstructorBinding;

@ConfigurationProperties("app.genai")
public record GeminiProperties(@DefaultValue("60s") Duration timeout, @DefaultValue Retry retry) {
    public GeminiProperties(Duration timeout) {
        this(timeout, new Retry(3, Duration.ofSeconds(2), 2, Duration.ofSeconds(30)));
    }

    @ConstructorBinding
    public GeminiProperties {
        if (timeout == null || timeout.compareTo(Duration.ofMillis(1)) < 0
                || timeout.compareTo(Duration.ofMillis(Integer.MAX_VALUE)) > 0) {
            throw new IllegalArgumentException("app.genai.timeout must be between 1ms and 2147483647ms");
        }
    }

    public record Retry(@DefaultValue("3") int maxAttempts,
                        @DefaultValue("2s") Duration initialInterval,
                        @DefaultValue("2") double multiplier,
                        @DefaultValue("30s") Duration maxInterval) {
        public Retry {
            if (maxAttempts < 1 || initialInterval == null || initialInterval.toMillis() < 1
                    || !Double.isFinite(multiplier) || multiplier < 1 || maxInterval == null
                    || maxInterval.compareTo(initialInterval) < 0) {
                throw new IllegalArgumentException("Invalid app.genai.retry configuration");
            }
        }
    }
}
