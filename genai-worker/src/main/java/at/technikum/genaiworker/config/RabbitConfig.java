package at.technikum.genaiworker.config;

import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitConfig {
    @Bean
    public org.springframework.amqp.core.Declarables topology() {
        var exchange = new org.springframework.amqp.core.FanoutExchange("ocr.events");
        var queue = new org.springframework.amqp.core.Queue("genai.ocr.events", true);

        return new org.springframework.amqp.core.Declarables(
                exchange,
                queue,
                org.springframework.amqp.core.BindingBuilder.bind(queue).to(exchange)
        );
    }

    @Bean
    public JacksonJsonMessageConverter messageConverter() {
        return new JacksonJsonMessageConverter();
    }
}
