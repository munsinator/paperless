package at.technikum.api;

import at.technikum.api.exceptions.MessagePublishException;
import at.technikum.api.messaging.EventPublisher;
import at.technikum.api.messaging.RabbitPublication;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class EventPublisherTest {
    private final RabbitTemplate rabbit = mock(RabbitTemplate.class);

    @RabbitPublication(exchange = "test.events")
    private static class Publisher extends EventPublisher<String> {
        Publisher(RabbitTemplate rabbit) { super(rabbit); }
    }

    @Test
    void publishesToConfiguredExchangeOnce() {
        new Publisher(rabbit).publish("event");
        verify(rabbit).convertAndSend("test.events", "", "event");
        verifyNoMoreInteractions(rabbit);
    }

    @Test
    void retriesTransientFailureThenStopsAfterSuccess() {
        doThrow(new AmqpException("unavailable")).doNothing()
                .when(rabbit).convertAndSend("test.events", "", "event");
        new Publisher(rabbit).publish("event");
        verify(rabbit, times(2)).convertAndSend("test.events", "", "event");
    }

    @Test
    void wrapsFinalFailureAfterThreeAttempts() {
        var cause = new AmqpException("unavailable");
        doThrow(cause).when(rabbit).convertAndSend("test.events", "", "event");
        var failure = assertThrows(MessagePublishException.class, () -> new Publisher(rabbit).publish("event"));
        assertSame(cause, failure.getCause());
        verify(rabbit, times(3)).convertAndSend("test.events", "", "event");
    }

    @Test
    void interruptedBackoffStopsAndPreservesInterruptFlag() {
        doThrow(new AmqpException("unavailable")).when(rabbit).convertAndSend("test.events", "", "event");
        Thread.currentThread().interrupt();
        try {
            var failure = assertThrows(MessagePublishException.class, () -> new Publisher(rabbit).publish("event"));
            assertInstanceOf(InterruptedException.class, failure.getCause());
            assertTrue(Thread.currentThread().isInterrupted());
            verify(rabbit).convertAndSend("test.events", "", "event");
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    void rejectsMissingPublicationAnnotation() {
        assertThrows(IllegalStateException.class, () -> new EventPublisher<String>(rabbit) {});
        verifyNoInteractions(rabbit);
    }
}
