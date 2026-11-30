package com.edws.gov.config;

import org.springframework.amqp.support.converter.DefaultJackson2JavaTypeMapper;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Turns queued objects into JSON on the wire.
 *
 * <p>Spring AMQP serialises with Java serialisation by default, which refuses anything that
 * is not {@code Serializable} and ties the message to one JVM version. JSON instead carries
 * a {@code NotificationRequest} - with whatever typed content record it holds - as readable
 * text that the same application deserialises on the other side. The type is read from a
 * header, so the trusted-packages list keeps that to this project's own classes.</p>
 */
@Configuration
public class RabbitConfig {

    @Bean
    public MessageConverter jsonMessageConverter() {
        Jackson2JsonMessageConverter converter = new Jackson2JsonMessageConverter();

        DefaultJackson2JavaTypeMapper typeMapper = new DefaultJackson2JavaTypeMapper();
        typeMapper.setTrustedPackages("com.edws.gov.*", "java.util", "java.lang");
        converter.setJavaTypeMapper(typeMapper);

        return converter;
    }
}
