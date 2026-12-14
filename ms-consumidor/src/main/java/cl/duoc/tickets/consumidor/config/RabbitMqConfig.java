package cl.duoc.tickets.consumidor.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.support.converter.DefaultJackson2JavaTypeMapper;
import org.springframework.amqp.support.converter.Jackson2JavaTypeMapper;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitMqConfig {

	@Value("${app.rabbitmq.exchange:tickets.exchange}")
	private String mainExchangeName;

	@Value("${app.rabbitmq.queue.main:tickets.generar.queue}")
	private String mainQueueName;

	@Value("${app.rabbitmq.routing-key.main:tickets.generar}")
	private String mainRoutingKey;

	@Value("${app.rabbitmq.dlx:tickets.dlx}")
	private String dlxExchangeName;

	@Value("${app.rabbitmq.queue.dlq:tickets.dlq.queue}")
	private String dlqQueueName;

	@Value("${app.rabbitmq.routing-key.dlq:tickets.dlq}")
	private String dlqRoutingKey;

	@Bean
	public DirectExchange ticketsExchange() {
		return new DirectExchange(mainExchangeName, true, false);
	}

	@Bean
	public DirectExchange ticketsDeadLetterExchange() {
		return new DirectExchange(dlxExchangeName, true, false);
	}

	/**
	 * Cola principal vinculada al Dead Letter Exchange (DLX) para enviar errores a la DLQ.
	 */
	@Bean
	public Queue ticketsMainQueue() {
		return QueueBuilder.durable(mainQueueName)
				.withArgument("x-dead-letter-exchange", dlxExchangeName)
				.withArgument("x-dead-letter-routing-key", dlqRoutingKey)
				.build();
	}

	/**
	 * Cola DLQ (Dead Letter Queue) donde caen los mensajes fallidos.
	 */
	@Bean
	public Queue ticketsDlqQueue() {
		return QueueBuilder.durable(dlqQueueName).build();
	}

	@Bean
	public Binding mainQueueBinding(Queue ticketsMainQueue, DirectExchange ticketsExchange) {
		return BindingBuilder.bind(ticketsMainQueue).to(ticketsExchange).with(mainRoutingKey);
	}

	@Bean
	public Binding dlqQueueBinding(Queue ticketsDlqQueue, DirectExchange ticketsDeadLetterExchange) {
		return BindingBuilder.bind(ticketsDlqQueue).to(ticketsDeadLetterExchange).with(dlqRoutingKey);
	}

	/**
	 * Usa TypePrecedence.INFERRED para desacoplar completamente los paquetes Java
	 * entre MS Productor y MS Consumidor (y permitir publicar JSON directo desde la UI de RabbitMQ).
	 */
	@Bean
	public MessageConverter jsonMessageConverter() {
		Jackson2JsonMessageConverter converter = new Jackson2JsonMessageConverter();
		DefaultJackson2JavaTypeMapper typeMapper = new DefaultJackson2JavaTypeMapper();
		typeMapper.setTypePrecedence(Jackson2JavaTypeMapper.TypePrecedence.INFERRED);
		typeMapper.addTrustedPackages("*");
		converter.setJavaTypeMapper(typeMapper);
		return converter;
	}
}
