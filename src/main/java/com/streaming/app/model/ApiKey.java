package com.streaming.app.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/**
 * Developer API key. Only a SHA-256 hash of the secret is stored; the plaintext
 * key ("fx_" + prefix + secret) is shown once at creation time.
 */
@Entity
@Table(name = "api_keys")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ApiKey {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    @JsonIgnore
    private User user;

    @Column(nullable = false)
    private String name;

    /** First 8 chars of the key, shown in the console so users can identify keys. */
    @Column(nullable = false)
    private String prefix;

    @JsonIgnore
    @Column(nullable = false, unique = true)
    private String secretHash;

    @Builder.Default
    private boolean revoked = false;

    private LocalDateTime createdAt;

    private LocalDateTime lastUsedAt;
}
