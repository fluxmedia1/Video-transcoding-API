package com.streaming.app.repository;

import com.streaming.app.model.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {

    Optional<User> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    Optional<User> findByVerificationTokenHash(String tokenHash);

    Optional<User> findByResetTokenHash(String tokenHash);

    Optional<User> findByRazorpaySubscriptionId(String subscriptionId);

    Optional<User> findByPendingSubscriptionId(String subscriptionId);
}
