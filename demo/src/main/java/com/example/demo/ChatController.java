package com.example.demo;

import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.web.bind.annotation.RestController;

import java.util.Collections;
import java.util.Map;

@RestController
public class ChatController {

    private final SimpMessagingTemplate messagingTemplate;
    private final StrangerMatchService strangerMatchService;

    public ChatController(
            SimpMessagingTemplate messagingTemplate,
            StrangerMatchService strangerMatchService
    ) {
        this.messagingTemplate = messagingTemplate;
        this.strangerMatchService = strangerMatchService;
    }

    @MessageMapping("/chat.send")
    public void sendMessage(@Payload Map<String, Object> payload) {
        Object recipientObj = payload.get("recipient");
        if (recipientObj == null) return;

        String recipient = recipientObj.toString().trim();
        if (recipient.isEmpty()) return;

        messagingTemplate.convertAndSend(
                "/queue/" + recipient,
                (Object) payload,
                Collections.emptyMap()
        );
    }

    @MessageMapping("/stranger.join")
    public void joinStrangerQueue(@Payload Map<String, String> payload) {
        if (payload == null) return;
        strangerMatchService.joinQueue(payload.get("username"));
    }

    @MessageMapping("/stranger.leave")
    public void leaveStrangerQueue(@Payload Map<String, String> payload) {
        if (payload == null) return;
        strangerMatchService.leaveQueueOrChat(payload.get("username"));
    }
}