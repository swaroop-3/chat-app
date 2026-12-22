package com.example.demo;

import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Collections;
import java.util.List;
import java.util.Map;

@RestController
public class ChatController {

    private final SimpMessagingTemplate messagingTemplate;
    private final StrangerMatchService strangerMatchService;
    private final ChatMessageRepository chatMessageRepository;

    public ChatController(
            SimpMessagingTemplate messagingTemplate,
            StrangerMatchService strangerMatchService,
            ChatMessageRepository chatMessageRepository
    ) {
        this.messagingTemplate = messagingTemplate;
        this.strangerMatchService = strangerMatchService;
        this.chatMessageRepository = chatMessageRepository;
    }

    @MessageMapping("/chat.send")
    public void sendMessage(@Payload Map<String, Object> payload) {
        Object senderObj = payload.get("sender");
        Object recipientObj = payload.get("recipient");
        Object contentObj = payload.get("content");
        if (senderObj == null || recipientObj == null || contentObj == null) return;

        String sender = senderObj.toString().trim();
        String recipient = recipientObj.toString().trim();
        String content = contentObj.toString().trim();
        if (sender.isEmpty() || recipient.isEmpty() || content.isEmpty()) return;

        chatMessageRepository.save(new ChatMessage(sender, recipient, content));

        Map<String, Object> outbound = Map.of(
                "sender", sender,
                "recipient", recipient,
                "content", content
        );

        String queueUser = recipient.trim().toLowerCase();
        messagingTemplate.convertAndSend(
                "/queue/" + queueUser,
                (Object) outbound,
                Collections.emptyMap()
        );
    }

    @GetMapping("/api/messages")
    public List<ChatMessage> getHistory(
            @RequestParam String userA,
            @RequestParam String userB
    ) {
        return chatMessageRepository.findConversation(userA.trim(), userB.trim());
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