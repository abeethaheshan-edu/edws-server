package com.edws.gov.notification.sender;

import com.edws.gov.notification.NotificationChannel;
import com.edws.gov.notification.NotificationRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class PushSender implements NotificationSender {

    private final Gateway gateway;

    @Override
    public NotificationChannel supports() {
        return NotificationChannel.PUSH;
    }

    @Override
    public void send(NotificationRequest request, String body) {
        Map<String, String> data = request.getData() == null ? Map.of() : request.getData();
        gateway.send(request.getRecipient().getDeviceToken(), request.getSubject(), body, data);
        log.info("Push '{}' sent", request.getTemplate());
    }


    public interface Gateway {
        void send(String deviceToken, String title, String body, Map<String, String> data);
    }
}
