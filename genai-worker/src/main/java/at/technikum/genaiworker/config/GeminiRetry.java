package at.technikum.genaiworker.config;

import com.google.genai.errors.ApiException;
import okhttp3.Interceptor;
import okhttp3.Response;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.util.backoff.BackOffExecution;
import org.springframework.util.backoff.ExponentialBackOff;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

/** Spring owns the retries; the interceptor only preserves the SDK's missing Retry-After header. */
public class GeminiRetry implements Interceptor {
    private final GeminiProperties.Retry settings;

    public GeminiRetry(GeminiProperties.Retry settings) {
        this.settings = settings;
    }

    public <T> T execute(Supplier<T> request) {
        // Per-call state keeps concurrent documents independent.
        var retryAfter = new AtomicLong();
        var backOff = new ExponentialBackOff(settings.initialInterval().toMillis(), settings.multiplier());
        backOff.setMaxInterval(settings.maxInterval().toMillis());
        backOff.setMaxAttempts(settings.maxAttempts() - 1L);
        var policy = RetryPolicy.builder().predicate(failure -> {
            retryAfter.set(0);
            for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
                if (cause instanceof ApiException api) {
                    if (api instanceof RateLimit rateLimit) retryAfter.set(rateLimit.delay);
                    return api.code() == 429 || api.code() >= 500 && api.code() <= 599;
                }
            }
            return false;
        }).backOff(() -> {
            var execution = backOff.start();
            return () -> {
                long delay = execution.nextBackOff();
                return delay == BackOffExecution.STOP ? delay : Math.max(delay, retryAfter.getAndSet(0));
            };
        }).build();
        return new RetryTemplate(policy).invoke(request);
    }

    @Override
    public Response intercept(Chain chain) throws IOException {
        Response response = chain.proceed(chain.request());
        if (response.code() != 429) return response;
        long delay = parseRetryAfter(response.header("Retry-After"), Clock.systemUTC());
        try (response) {
            try {
                ApiException.throwFromResponse(response);
            } catch (ApiException exception) {
                throw new RateLimit(exception, delay);
            }
            throw new RateLimit(new ApiException(429, "RESOURCE_EXHAUSTED", "Rate limited"), delay);
        }
    }

    public static long parseRetryAfter(String value, Clock clock) {
        if (value == null || value.isBlank()) return 0;
        try {
            return Math.max(0, Math.multiplyExact(Long.parseLong(value.trim()), 1000));
        } catch (NumberFormatException | ArithmeticException ignored) {
            try {
                return Math.max(0, Duration.between(clock.instant(),
                        ZonedDateTime.parse(value.trim(), DateTimeFormatter.RFC_1123_DATE_TIME).toInstant()).toMillis());
            } catch (RuntimeException invalidHeader) {
                return 0;
            }
        }
    }

    private static class RateLimit extends ApiException {
        private final long delay;

        RateLimit(ApiException cause, long delay) {
            super(429, "RESOURCE_EXHAUSTED", "Rate limited");
            initCause(cause);
            this.delay = delay;
        }
    }
}
