package com.example.demo;

import org.springframework.http.ResponseEntity;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;


import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

@RestController
public class ChatController {

    private static final Pattern EMAIL_PATTERN =
            Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");

    private final SimpMessagingTemplate messagingTemplate;
    private final StrangerMatchService strangerMatchService;
    private final ChatMessageRepository chatMessageRepository;
    private final AppUserRepository appUserRepository;
    private final FriendRequestRepository friendRequestRepository;

    public ChatController(
            SimpMessagingTemplate messagingTemplate,
            StrangerMatchService strangerMatchService,
            ChatMessageRepository chatMessageRepository,
            AppUserRepository appUserRepository,
            FriendRequestRepository friendRequestRepository
    ) {
        this.messagingTemplate = messagingTemplate;
        this.strangerMatchService = strangerMatchService;
        this.chatMessageRepository = chatMessageRepository;
        this.appUserRepository = appUserRepository;
        this.friendRequestRepository = friendRequestRepository;
    }

    @PostMapping("/api/users/login")
    public ResponseEntity<Map<String, Object>> login(@RequestBody Map<String, Object> body) {
        String rawUsername = str(body.get("username"));
        String rawEmail = str(body.get("email"));
        boolean guest = Boolean.TRUE.equals(body.get("guest"));

        if (rawUsername.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Username is required."));
        }
        String key = rawUsername.toLowerCase();

        if (!guest) {
            String email = rawEmail.toLowerCase();
            String rawPassword = body.get("password") == null ? "" : body.get("password").toString();
            if (!EMAIL_PATTERN.matcher(email).matches()) {
                return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Please enter a valid email address."));
            }
            if (rawPassword.length() < 6) {
                return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Password must be at least 6 characters."));
            }

            org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder encoder =
                    new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder();

            AppUser user = appUserRepository.findByEmail(email).orElse(null);
            if (user == null) {
                if (appUserRepository.existsByUsername(key)) {
                    return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Username is already taken."));
                }
                user = new AppUser(key, rawUsername, email, false);
                user.setPasswordHash(encoder.encode(rawPassword));
                user = appUserRepository.save(user);
            } else {
                if (user.getPasswordHash() == null || !encoder.matches(rawPassword, user.getPasswordHash())) {
                    return ResponseEntity.status(401).body(Map.of("ok", false, "error", "Invalid email or password."));
                }
                if (!user.getUsername().equals(key) && appUserRepository.existsByUsername(key)) {
                    return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Username is already taken."));
                }
                user.setUsername(key);
                user.setDisplayName(rawUsername);
                user = appUserRepository.save(user);
            }
            return ResponseEntity.ok(Map.of(
                    "ok", true,
                    "username", user.getDisplayName(),
                    "email", user.getEmail(),
                    "guest", false
            ));
        }

        if (appUserRepository.existsByUsername(key)) {
            return ResponseEntity.badRequest().body(Map.of(
                    "ok", false,
                    "error", "Username \"" + rawUsername + "\" already exists."
            ));
        }
        AppUser guestUser = appUserRepository.save(new AppUser(key, rawUsername, null, true));
        return ResponseEntity.ok(Map.of(
                "ok", true,
                "username", guestUser.getDisplayName(),
                "guest", true
        ));
    }

    @GetMapping("/api/friends")
    public Map<String, Object> getFriendsAndRequests(@RequestParam String username) {
        String key = str(username).toLowerCase();

        List<String> friends = friendRequestRepository.findAcceptedForUser(key).stream()
                .map(f -> f.getSender().equals(key) ? f.getReceiver() : f.getSender())
                .toList();

        List<Map<String, Object>> incoming = friendRequestRepository
                .findByReceiverAndStatusOrderByUpdatedAtDesc(key, FriendRequest.Status.PENDING)
                .stream()
                .map(f -> Map.<String, Object>of("id", f.getId(), "username", f.getSender()))
                .toList();

        List<Map<String, Object>> outgoing = friendRequestRepository
                .findBySenderAndStatusOrderByUpdatedAtDesc(key, FriendRequest.Status.PENDING)
                .stream()
                .map(f -> Map.<String, Object>of("id", f.getId(), "username", f.getReceiver()))
                .toList();

        return Map.of("friends", friends, "incoming", incoming, "outgoing", outgoing);
    }

    @PostMapping("/api/friends/request")
    public ResponseEntity<Map<String, Object>> sendFriendRequest(@RequestBody Map<String, String> body) {
        String from = str(body.get("from")).toLowerCase();
        String to = str(body.get("to")).toLowerCase();

        if (from.isEmpty() || to.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Username is required."));
        }
        if (from.equals(to)) {
            return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "You cannot add yourself."));
        }
        if (!appUserRepository.existsByUsername(to)) {
            return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "User \"" + to + "\" does not exist."));
        }

        Optional<FriendRequest> existing = friendRequestRepository.findBetween(from, to);
        if (existing.isPresent()) {
            FriendRequest fr = existing.get();
            if (fr.getStatus() == FriendRequest.Status.ACCEPTED) {
                return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "You are already friends."));
            }
            if (fr.getStatus() == FriendRequest.Status.PENDING) {
                return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "A friend request is already pending."));
            }
            fr.setStatus(FriendRequest.Status.PENDING);
            friendRequestRepository.save(fr);
        } else {
            friendRequestRepository.save(new FriendRequest(from, to));
        }

        messagingTemplate.convertAndSend(
                "/queue/" + to,
                (Object) Map.of("type", "FRIEND_EVENT", "event", "REQUEST_RECEIVED", "from", from),
                Collections.emptyMap()
        );
        return ResponseEntity.ok(Map.of("ok", true, "message", "Friend request sent to " + to + "."));
    }

    @PostMapping("/api/friends/respond")
    public ResponseEntity<Map<String, Object>> respondToRequest(@RequestBody Map<String, Object> body) {
        Long requestId = Long.valueOf(body.get("requestId").toString());
        boolean accept = Boolean.TRUE.equals(body.get("accept"));

        FriendRequest fr = friendRequestRepository.findById(requestId).orElse(null);
        if (fr == null) {
            return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Request not found."));
        }

        fr.setStatus(accept ? FriendRequest.Status.ACCEPTED : FriendRequest.Status.DECLINED);
        friendRequestRepository.save(fr);

        String event = accept ? "REQUEST_ACCEPTED" : "REQUEST_DECLINED";
        messagingTemplate.convertAndSend(
                "/queue/" + fr.getSender(),
                (Object) Map.of("type", "FRIEND_EVENT", "event", event, "from", fr.getReceiver()),
                Collections.emptyMap()
        );
        return ResponseEntity.ok(Map.of("ok", true));
    }

    @MessageMapping("/chat.send")
    public void sendMessage(@Payload Map<String, Object> payload) {
        String sender = str(payload.get("sender"));
        String recipient = str(payload.get("recipient"));
        String content = str(payload.get("content"));
        String messageType = str(payload.get("messageType"));
        if (messageType.isEmpty()) messageType = "TEXT";
        String mediaUrl = str(payload.get("mediaUrl"));
        boolean isStranger = Boolean.TRUE.equals(payload.get("isStranger"));
        if (sender.isEmpty() || recipient.isEmpty()) return;
        if ("TEXT".equalsIgnoreCase(messageType) && content.isEmpty()) return;
        if ("GIF".equalsIgnoreCase(messageType) && mediaUrl.isEmpty()) return;

        String senderKey = sender.toLowerCase();
        String recipientKey = recipient.toLowerCase();

        ChatMessage saved = null;
        if (!isStranger) {
            Optional<FriendRequest> rel = friendRequestRepository.findBetween(senderKey, recipientKey);
            if (rel.isEmpty() || rel.get().getStatus() != FriendRequest.Status.ACCEPTED) {
                messagingTemplate.convertAndSend(
                        "/queue/" + senderKey,
                        (Object) Map.of("type", "ERROR_EVENT", "error", "You must be accepted friends to message " + recipient + "."),
                        Collections.emptyMap()
                );
                return;
            }
            try {
                ChatMessage entity = new ChatMessage(senderKey, recipientKey, content);
                entity.setMessageType(messageType);
                if (!mediaUrl.isEmpty()) entity.setMediaUrl(mediaUrl);
                saved = chatMessageRepository.save(entity);
            } catch (Exception ex) {
                System.err.println("[CHAT SAVE ERR] " + ex.getMessage());
            }
        }

        java.util.Map<String, Object> outbound = new java.util.LinkedHashMap<>();
        if (saved != null && saved.getId() != null) outbound.put("id", saved.getId());
        outbound.put("sender", sender);
        outbound.put("recipient", recipient);
        outbound.put("content", content);
        outbound.put("messageType", messageType);
        outbound.put("mediaUrl", mediaUrl.isEmpty() ? null : mediaUrl);
        outbound.put("isStranger", isStranger);

        messagingTemplate.convertAndSend(
                "/queue/" + recipientKey,
                (Object) outbound,
                Collections.emptyMap()
        );
    }

    @GetMapping("/api/messages")
    public List<ChatMessage> getHistory(@RequestParam String userA, @RequestParam String userB) {
        return chatMessageRepository.findConversation(
                str(userA).toLowerCase(),
                str(userB).toLowerCase()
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

    @org.springframework.web.bind.annotation.PutMapping("/api/users/username")
    public ResponseEntity<Map<String, Object>> updateUsername(@RequestBody Map<String, String> body) {
        String currentKey = str(body.get("currentUsername")).toLowerCase();
        String rawNewUsername = str(body.get("newUsername"));
        String newKey = rawNewUsername.toLowerCase();

        if (currentKey.isEmpty() || rawNewUsername.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Username is required."));
        }

        AppUser user = appUserRepository.findByUsername(currentKey).orElse(null);
        if (user == null) {
            return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "User not found."));
        }
        if (Boolean.TRUE.equals(user.isGuest())) {
            return ResponseEntity.status(403).body(Map.of("ok", false, "error", "Guest accounts cannot change username."));
        }
        if (!currentKey.equals(newKey) && appUserRepository.existsByUsername(newKey)) {
            return ResponseEntity.badRequest().body(Map.of("ok", false, "error", "Username already exists."));
        }

        user.setUsername(newKey);
        user.setDisplayName(rawNewUsername);
        appUserRepository.save(user);

        return ResponseEntity.ok(Map.of(
                "ok", true,
                "username", user.getDisplayName(),
                "email", user.getEmail(),
                "guest", false
        ));
    }

    @org.springframework.web.bind.annotation.DeleteMapping("/api/users/{username}")
    @org.springframework.transaction.annotation.Transactional
    public ResponseEntity<Map<String, Object>> deleteAccount(
            @org.springframework.web.bind.annotation.PathVariable String username,
            @RequestParam(defaultValue = "false") boolean guestOnly
    ) {
        String key = str(username).toLowerCase();
        AppUser user = appUserRepository.findByUsername(key).orElse(null);
        if (user == null) {
            return ResponseEntity.ok(Map.of("ok", true));
        }
        if (guestOnly && !Boolean.TRUE.equals(user.isGuest())) {
            return ResponseEntity.status(403).body(Map.of("ok", false, "error", "Not a guest account."));
        }

        strangerMatchService.leaveQueueOrChat(key);
        friendRequestRepository.deleteAll(friendRequestRepository.findAcceptedForUser(key));
        appUserRepository.delete(user);
        appUserRepository.flush();
        return ResponseEntity.ok(Map.of("ok", true));
    }

    @GetMapping("/api/users/search")
    public ResponseEntity<List<Map<String, Object>>> searchUsers(
            @RequestParam(required = false, defaultValue = "") String query,
            @RequestParam(required = false, defaultValue = "") String currentUsername
    ) {
        String q = str(query).toLowerCase();
        String me = str(currentUsername).toLowerCase();
        if (q.isEmpty()) {
            return ResponseEntity.ok(List.of());
        }

        List<Map<String, Object>> results = new java.util.ArrayList<>();
        for (AppUser u : appUserRepository.findAll()) {
            if (u == null || u.getUsername() == null) continue;
            String handle = u.getUsername().trim().toLowerCase();
            if (handle.isEmpty() || handle.equals(me)) continue;

            String display = u.getDisplayName() != null ? u.getDisplayName() : u.getUsername();
            if (!handle.contains(q) && !display.toLowerCase().contains(q)) continue;

            String relation = "NONE";
            if (!me.isEmpty()) {
                try {
                    Optional<FriendRequest> rel = friendRequestRepository.findBetween(me, handle);
                    if (rel.isPresent() && rel.get().getStatus() != null) {
                        FriendRequest.Status st = rel.get().getStatus();
                        if (st == FriendRequest.Status.ACCEPTED) relation = "FRIENDS";
                        else if (st == FriendRequest.Status.PENDING) relation = "PENDING";
                    }
                } catch (Exception ignored) {
                }
            }

            Map<String, Object> row = new java.util.LinkedHashMap<>();
            row.put("username", display);
            row.put("handle", handle);
            row.put("guest", Boolean.TRUE.equals(u.isGuest()));
            row.put("relation", relation);
            results.add(row);

            if (results.size() >= 15) break;
        }

        return ResponseEntity.ok(results);
    }

    private String str(Object o) {
        return o == null ? "" : o.toString().trim();
    }

    private String dmRoomKey(String a, String b) {
        String x = str(a).toLowerCase();
        String y = str(b).toLowerCase();
        return (x.compareTo(y) <= 0) ? (x + "__" + y) : (y + "__" + x);
    }

    @PatchMapping("/api/messages/{id}")
    @Transactional
    public ResponseEntity<?> editMessage(
            @PathVariable Long id,
            @RequestBody Map<String, String> body,
            @RequestParam String actor
    ) {
        ChatMessage msg = chatMessageRepository.findById(id).orElse(null);
        if (msg == null) return ResponseEntity.notFound().build();
        if (!str(msg.getSender()).equalsIgnoreCase(actor)) {
            return ResponseEntity.status(403).body(Map.of("error", "Can only edit your own messages."));
        }
        if (msg.isDeleted()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Cannot edit a deleted message."));
        }
        if (msg.getCreatedAt() != null && Duration.between(msg.getCreatedAt(), Instant.now()).toMinutes() >= 15) {
            return ResponseEntity.status(409).body(Map.of("error", "Edit window (15 minutes) has expired."));
        }
        String nextText = str(body.get("content")).trim();
        if (nextText.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Message cannot be empty."));
        }
        msg.setContent(nextText);
        msg.setEditedAt(Instant.now());
        chatMessageRepository.save(msg);
        String peer = str(msg.getRecipient());
        messagingTemplate.convertAndSend("/topic/dm." + dmRoomKey(msg.getSender(), peer),
             (Object) Map.of("event", "MESSAGE_EDITED", "id", id, "content", nextText, "editedAt", msg.getEditedAt().toString()),
             Collections.emptyMap());
        return ResponseEntity.ok(msg);
    }

    @DeleteMapping("/api/messages/{id}")
    @Transactional
    public ResponseEntity<?> deleteMessage(@PathVariable Long id, @RequestParam String actor) {
        ChatMessage msg = chatMessageRepository.findById(id).orElse(null);
        if (msg == null) return ResponseEntity.ok(Map.of("ok", true));
        if (!str(msg.getSender()).equalsIgnoreCase(actor)) {
            return ResponseEntity.status(403).body(Map.of("error", "Not allowed."));
        }
        msg.setDeleted(true);
        msg.setContent("");
        msg.setMediaUrl(null);
        chatMessageRepository.save(msg);
        String peer = str(msg.getRecipient());
        messagingTemplate.convertAndSend("/topic/dm." + dmRoomKey(msg.getSender(), peer),
             (Object) Map.of("event", "MESSAGE_DELETED", "ids", List.of(id)),
             Collections.emptyMap());
        return ResponseEntity.ok(Map.of("ok", true));
    }

    @PostMapping("/api/messages/bulk-delete")
    @Transactional
    public ResponseEntity<?> bulkDelete(@RequestBody Map<String, Object> body, @RequestParam String actor) {
        @SuppressWarnings("unchecked")
        List<Number> rawIds = (List<Number>) body.getOrDefault("ids", List.of());
        List<Long> ids = rawIds.stream().map(Number::longValue).toList();
        List<Long> deletedIds = new ArrayList<>();
        String peer = str(body.get("peer"));
        for (Long id : ids) {
            chatMessageRepository.findById(id).ifPresent(msg -> {
                if (str(msg.getSender()).equalsIgnoreCase(actor)) {
                    msg.setDeleted(true);
                    msg.setContent("");
                    msg.setMediaUrl(null);
                    chatMessageRepository.save(msg);
                    deletedIds.add(id);
                }
            });
        }
        if (!deletedIds.isEmpty() && !peer.isEmpty()) {
            messagingTemplate.convertAndSend("/topic/dm." + dmRoomKey(actor, peer),
                 (Object) Map.of("event", "MESSAGE_DELETED", "ids", deletedIds),
                 Collections.emptyMap());
        }
        return ResponseEntity.ok(Map.of("deletedIds", deletedIds));
    }

    @DeleteMapping("/api/dm/{peer}/messages")
    @Transactional
    public ResponseEntity<?> clearDm(@PathVariable String peer, @RequestParam String actor) {
        // TODO: add DmClearRepository if you want per-user clear cutoffs persisted in DB
        return ResponseEntity.ok(Map.of("ok", true));
    }
}