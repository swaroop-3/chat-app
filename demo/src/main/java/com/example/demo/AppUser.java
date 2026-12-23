package com.example.demo;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
@Table(name = "app_users")
public class AppUser {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String username; // stored lowercase for consistent matching

    @Column(nullable = false)
    private String displayName;

    @Column(unique = true)
    private String email; // null for guest accounts

    @Column(nullable = false)
    private boolean guest;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "password_hash")
    private String passwordHash;

    public String getPasswordHash() {
        return passwordHash;
    }

    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public AppUser() {}

    public AppUser(String username, String displayName, String email, boolean guest) {
        this.username = username;
        this.displayName = displayName;
        this.email = email;
        this.guest = guest;
        this.createdAt = Instant.now();
    }

    public Long getId() { return id; }
    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }
    public String getDisplayName() { return displayName; }
    public void setDisplayName(String displayName) { this.displayName = displayName; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public boolean isGuest() { return guest; }
    public void setGuest(boolean guest) { this.guest = guest; }
    public Instant getCreatedAt() { return createdAt; }
}