package com.example.demo;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(
    name = "friend_requests",
    uniqueConstraints = @UniqueConstraint(columnNames = {"sender", "receiver"})
)
public class FriendRequest {

    public enum Status {
        PENDING, ACCEPTED, DECLINED
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String sender; // lowercase username

    @Column(nullable = false)
    private String receiver; // lowercase username

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status = Status.PENDING;

    @Column(nullable = false)
    private Instant updatedAt = Instant.now();

    public FriendRequest() {}

    public FriendRequest(String sender, String receiver) {
        this.sender = sender;
        this.receiver = receiver;
        this.status = Status.PENDING;
        this.updatedAt = Instant.now();
    }

    public Long getId() { return id; }
    public String getSender() { return sender; }
    public String getReceiver() { return receiver; }
    public Status getStatus() { return status; }
    public void setStatus(Status status) {
        this.status = status;
        this.updatedAt = Instant.now();
    }
    public Instant getUpdatedAt() { return updatedAt; }
}