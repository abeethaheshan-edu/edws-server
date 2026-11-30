package com.edws.gov.notification;

import com.edws.gov.notification.dispatcher.NotificationDispatcher;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;

import java.util.Locale;
import java.util.Map;

/**
 * Renders a notification and hands it to the dispatcher.
 *
 * <p>Split out from {@link NotificationService} so the queue implementations have something
 * to call that does not depend on the queue itself. That keeps the dependency a straight
 * line - service to queue to deliverer to dispatcher - with no cycle.</p>
 */
@Slf4j
@Service
public class NotificationDeliverer {

    private static final String CONTENT_VARIABLE = "content";

    private final NotificationDispatcher dispatcher;
    private final TemplateEngine htmlTemplateEngine;
    private final TemplateEngine textTemplateEngine;

    public NotificationDeliverer(NotificationDispatcher dispatcher,
                                 @Qualifier("htmlTemplateEngine") TemplateEngine htmlTemplateEngine,
                                 @Qualifier("textTemplateEngine") TemplateEngine textTemplateEngine) {
        this.dispatcher = dispatcher;
        this.htmlTemplateEngine = htmlTemplateEngine;
        this.textTemplateEngine = textTemplateEngine;
    }

    /**
     * Fire and forget: a failure here is logged, not thrown. The queue has already accepted
     * the message and, on RabbitMQ, a thrown exception is what triggers the retry.
     */
    public void deliver(NotificationRequest request) {
        validate(request);

        String address = request.getRecipient().addressFor(request.getChannel());
        if (address == null || address.isBlank()) {
            log.debug("Recipient has no {} address - skipping '{}'",
                    request.getChannel(), request.getTemplate());
            return;
        }

        dispatcher.dispatch(request, render(request));
    }

    /** Synchronous and throwing: for the rare caller that must know the outcome now. */
    public void deliverNow(NotificationRequest request) {
        validate(request);
        String address = request.getRecipient().addressFor(request.getChannel());
        if (address == null || address.isBlank()) {
            throw new IllegalArgumentException("Recipient has no " + request.getChannel() + " address");
        }
        dispatcher.dispatch(request, render(request));
    }

    private String render(NotificationRequest request) {
        NotificationChannel channel = request.getChannel();
        Context context = new Context(Locale.getDefault());

        if (request.getContent() instanceof Map<?, ?> map) {
            map.forEach((key, value) -> context.setVariable(String.valueOf(key), value));
        } else if (request.getContent() != null) {
            context.setVariable(CONTENT_VARIABLE, request.getContent());
        }

        return engineFor(channel).process(channel.templatePath(request.getTemplate()), context);
    }

    private TemplateEngine engineFor(NotificationChannel channel) {
        return channel == NotificationChannel.EMAIL ? htmlTemplateEngine : textTemplateEngine;
    }

    private void validate(NotificationRequest request) {
        if (request.getTemplate() == null || request.getTemplate().isBlank()) {
            throw new IllegalArgumentException("template is required");
        }
        if (request.getChannel() == null) {
            throw new IllegalArgumentException("channel is required");
        }
        if (request.getRecipient() == null) {
            throw new IllegalArgumentException("recipient is required");
        }
    }
}
