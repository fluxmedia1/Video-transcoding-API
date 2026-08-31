package com.streaming.app.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "users", uniqueConstraints = @UniqueConstraint(columnNames = "email"))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String email;

    @JsonIgnore
    @Column(nullable = false)
    private String passwordHash;

    @Column(nullable = false)
    private String fullName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private Plan plan = Plan.FREE;

    @Builder.Default
    private boolean enabled = true;

    // --- Email verification & password reset ---

    @Builder.Default
    private boolean emailVerified = false;

    /** SHA-256 of the emailed verification token; null when none outstanding. */
    @JsonIgnore
    private String verificationTokenHash;

    @JsonIgnore
    private LocalDateTime verificationTokenExpiresAt;

    /** SHA-256 of the emailed password-reset token; null when none outstanding. */
    @JsonIgnore
    private String resetTokenHash;

    @JsonIgnore
    private LocalDateTime resetTokenExpiresAt;

    // --- Billing (Razorpay) ---

    /** The active Razorpay subscription backing a paid plan; null on FREE. */
    private String razorpaySubscriptionId;

    /** Razorpay-reported status of the active subscription (active, cancelled, halted…). */
    private String subscriptionStatus;

    /** Subscription created at checkout but not yet paid/verified. */
    @JsonIgnore
    private String pendingSubscriptionId;

    /** Plan the pending subscription will activate. */
    @Enumerated(EnumType.STRING)
    @JsonIgnore
    private Plan pendingPlan;

    private LocalDateTime createdAt;
}
