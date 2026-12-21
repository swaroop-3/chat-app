package com.example.demo;

import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

@Service
public class StrangerMatchService {

    private final Queue<String> waitingQueue = new ConcurrentLinkedQueue<>();
    private final Map<String, String> activePairs = new ConcurrentHashMap<>();
    private final SimpMessagingTemplate messagingTemplate;

    public StrangerMatchService(SimpMessagingTemplate messagingTemplate) {
        this.messagingTemplate = messagingTemplate;
    }

    public synchronized void joinQueue(String rawUsername) {
        String username = normalize(rawUsername);
        if (username == null) return;

        // Leave any prior queue entry or active stranger chat first
        leaveQueueOrChat(username);

        String partner;
        while ((partner = waitingQueue.poll()) != null) {
            String cleanPartner = normalize(partner);
            if (cleanPartner != null && !cleanPartner.equals(username)) {
                activePairs.put(username, cleanPartner);
                activePairs.put(cleanPartner, username);

                notifyUser(username, "MATCHED", cleanPartner);
                notifyUser(cleanPartner, "MATCHED", username);
                return;
            }
        }

        waitingQueue.offer(username);
        notifyUser(username, "WAITING", null);
    }

    public synchronized void leaveQueueOrChat(String rawUsername) {
        String username = normalize(rawUsername);
        if (username == null) return;

        waitingQueue.remove(username);
        String partner = activePairs.remove(username);
        if (partner != null) {
            activePairs.remove(partner);
            notifyUser(partner, "PARTNER_LEFT", null);
        }
    }

    private void notifyUser(String username, String status, String partner) {
        Map<String, String> payload = Map.of(
            "type", "STRANGER_EVENT",
            "status", status,
            "partner", partner == null ? "" : partner
        );
        messagingTemplate.convertAndSend("/queue/" + username, payload);
    }

    private String normalize(String username) {
        if (username == null) return null;
        String trimmed = username.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}