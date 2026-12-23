package com.example.demo;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface FriendRequestRepository extends JpaRepository<FriendRequest, Long> {

    @Query("""
            SELECT f FROM FriendRequest f
            WHERE f.status = com.example.demo.FriendRequest$Status.ACCEPTED
              AND (f.sender = :user OR f.receiver = :user)
            ORDER BY f.updatedAt DESC
            """)
    List<FriendRequest> findAcceptedForUser(@Param("user") String user);

    List<FriendRequest> findByReceiverAndStatusOrderByUpdatedAtDesc(
            String receiver, FriendRequest.Status status);

    List<FriendRequest> findBySenderAndStatusOrderByUpdatedAtDesc(
            String sender, FriendRequest.Status status);

    @Query("""
            SELECT f FROM FriendRequest f
            WHERE (f.sender = :a AND f.receiver = :b)
               OR (f.sender = :b AND f.receiver = :a)
            """)
    Optional<FriendRequest> findBetween(@Param("a") String a, @Param("b") String b);
}