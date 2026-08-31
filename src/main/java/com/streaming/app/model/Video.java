package com.streaming.app.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name="videos")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Video {

    @Id
    @GeneratedValue(strategy=GenerationType.IDENTITY)
    private Long id;

    private String title;

    private String description;

    private String contentType;

    private String s3Key;

    private String fileName;

    @Enumerated(EnumType.STRING)
    private VideoStatus status;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "video_variants", joinColumns = @JoinColumn(name = "video_id"))
    private List<VideoVariant> variants = new ArrayList<>();

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "owner_id")
    @com.fasterxml.jackson.annotation.JsonIgnore
    private User owner;

    /**
     * Public share capability token. Non-null means anyone with the token can
     * watch via /api/public/watch/{token}; null means private (the default).
     */
    @Column(unique = true)
    private String shareToken;

    /** Size of the original upload in bytes (reported by the client at upload-URL time). */
    private Long sizeBytes;

    /** Duration in seconds, reported by the transcoder on completion. */
    private Double durationSeconds;

    /** Source resolution ("1920x1080"), reported by the transcoder on completion. */
    private String sourceResolution;

    private LocalDateTime uploadedAt;

    private LocalDateTime processedAt;

    /** Owner id exposed to JSON without serializing the whole (lazy) owner. */
    @com.fasterxml.jackson.annotation.JsonProperty("ownerId")
    public Long getOwnerId() {
        return owner != null ? owner.getId() : null;
    }
}

