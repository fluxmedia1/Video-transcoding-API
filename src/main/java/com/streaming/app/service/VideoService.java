package com.streaming.app.service;

import com.streaming.app.dto.TranscodeResultDTO;
import com.streaming.app.model.Video;
import com.streaming.app.model.VideoStatus;
import com.streaming.app.model.VideoVariant;
import com.streaming.app.repository.VideoRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class VideoService {

    private final VideoRepository videoRepository;
    private final S3Service s3Service;

    // Save metadata when upload URL is generated
    public Video saveUploadedVideo(com.streaming.app.model.User owner, String fileName, String s3Key,
                                   String contentType, Long sizeBytes) {
        System.out.println("[VideoService] saveUploadedVideo - fileName: " + fileName + ", s3Key: " + s3Key
                + ", owner: " + owner.getId());

        assertWithinQuota(owner, sizeBytes);

        Video video = Video.builder()
                .fileName(fileName)
                .s3Key(s3Key)
                .contentType(contentType)
                .status(VideoStatus.UPLOADED)
                .owner(owner)
                .sizeBytes(sizeBytes)
                .uploadedAt(LocalDateTime.now())
                .build();

        Video saved = videoRepository.save(video);
        System.out.println("[VideoService] Video saved with ID: " + saved.getId());
        return saved;
    }

    /** Enforces the owner's plan limits before an upload URL is handed out. */
    private void assertWithinQuota(com.streaming.app.model.User owner, Long sizeBytes) {
        com.streaming.app.model.Plan plan = owner.getPlan();

        LocalDateTime monthStart = LocalDateTime.now()
                .with(java.time.temporal.TemporalAdjusters.firstDayOfMonth())
                .toLocalDate().atStartOfDay();
        long thisMonth = videoRepository.countByOwnerIdAndUploadedAtAfter(owner.getId(), monthStart);
        if (thisMonth >= plan.getMonthlyVideoLimit()) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.PAYMENT_REQUIRED,
                    "Monthly video limit reached for the " + plan.getDisplayName()
                            + " plan (" + plan.getMonthlyVideoLimit() + " videos). Upgrade to continue.");
        }

        if (sizeBytes != null && sizeBytes > plan.getMaxFileSizeBytes()) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.PAYMENT_REQUIRED,
                    "File exceeds the " + plan.getDisplayName() + " plan's max file size of "
                            + (plan.getMaxFileSizeBytes() / (1024 * 1024)) + " MB. Upgrade to continue.");
        }

        long storageUsed = videoRepository.sumStorageBytesByOwnerId(owner.getId());
        if (sizeBytes != null && storageUsed + sizeBytes > plan.getStorageLimitBytes()) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.PAYMENT_REQUIRED,
                    "Storage limit reached for the " + plan.getDisplayName()
                            + " plan. Delete videos or upgrade to continue.");
        }
    }

    public List<Video> getVideosForOwner(Long ownerId) {
        return videoRepository.findByOwnerIdOrderByUploadedAtDesc(ownerId);
    }

    /** Fetch a video only if it belongs to the given user; 404 otherwise (no existence leak). */
    public Video getOwnedVideo(Long id, com.streaming.app.model.User user) {
        return videoRepository.findById(id)
                .filter(v -> v.getOwner() != null && v.getOwner().getId().equals(user.getId()))
                .orElseThrow(() -> new org.springframework.web.server.ResponseStatusException(
                        org.springframework.http.HttpStatus.NOT_FOUND, "Video not found"));
    }

    /** Enable public sharing: mints an unguessable token once and keeps it stable after that. */
    public Video enableSharing(Long id, com.streaming.app.model.User user) {
        Video video = getOwnedVideo(id, user);
        if (video.getStatus() != VideoStatus.PROCESSED) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.CONFLICT,
                    "Only processed videos can be shared");
        }
        if (video.getShareToken() == null) {
            byte[] bytes = new byte[18];
            new java.security.SecureRandom().nextBytes(bytes);
            video.setShareToken(java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(bytes));
            video = videoRepository.save(video);
            System.out.println("[VideoService] Sharing enabled for video " + id);
        }
        return video;
    }

    /** Disable public sharing. The old token stops working immediately and is not reused. */
    public Video disableSharing(Long id, com.streaming.app.model.User user) {
        Video video = getOwnedVideo(id, user);
        if (video.getShareToken() != null) {
            video.setShareToken(null);
            video = videoRepository.save(video);
            System.out.println("[VideoService] Sharing disabled for video " + id);
        }
        return video;
    }

    /** Public lookup by share token; only PROCESSED videos resolve (404 otherwise, no leaks). */
    public Video getSharedVideo(String shareToken) {
        return videoRepository.findByShareToken(shareToken)
                .filter(v -> v.getStatus() == VideoStatus.PROCESSED)
                .orElseThrow(() -> new org.springframework.web.server.ResponseStatusException(
                        org.springframework.http.HttpStatus.NOT_FOUND, "Video not available"));
    }

    /** Delete a user's video everywhere: processed S3 objects, raw object if still present, DB row. */
    public void deleteOwnedVideo(Long id, com.streaming.app.model.User user) {
        Video video = getOwnedVideo(id, user);

        try {
            if (video.getStatus() == VideoStatus.PROCESSED) {
                s3Service.deleteProcessedPrefix("processed-videos/" + video.getId() + "/");
            } else if (video.getS3Key() != null && video.getS3Key().startsWith("raw-videos/")) {
                s3Service.deleteRawFile(video.getS3Key());
            }
        } catch (Exception ex) {
            System.err.println("[VideoService] S3 cleanup failed for video " + id + ": " + ex.getMessage());
        }

        videoRepository.delete(video);
        System.out.println("[VideoService] Video " + id + " deleted for user " + user.getId());
    }

    public Optional<Video> getVideoById(Long id) {
        System.out.println("[VideoService] getVideoById - id: " + id);
        Optional<Video> video = videoRepository.findById(id);
        System.out.println("[VideoService] Video found: " + video.isPresent());
        return video;
    }

    public List<Video> getVideosByStatus(VideoStatus status) {
        System.out.println("[VideoService] getVideosByStatus - status: " + status);
        List<Video> videos = videoRepository.findByStatus(status);
        System.out.println("[VideoService] Found " + videos.size() + " videos");
        return videos;
    }

    public void markQueued(Long videoId) {
        System.out.println("[VideoService] markQueued - videoId: " + videoId);
        videoRepository.findById(videoId).ifPresent(video -> {
            video.setStatus(VideoStatus.QUEUED);
            videoRepository.save(video);
            System.out.println("[VideoService] Video " + videoId + " status changed to QUEUED");
        });
    }

    public void markAsProcessing(Long videoId) {
        System.out.println("[VideoService] markAsProcessing - videoId: " + videoId);
        videoRepository.findById(videoId).ifPresent(video -> {
            video.setStatus(VideoStatus.PROCESSING);
            videoRepository.save(video);
            System.out.println("[VideoService] Video " + videoId + " status changed to PROCESSING");
        });
    }

    // Save transcoded variants after processing
    public void saveTranscodedVariants(TranscodeResultDTO dto) {
        System.out.println("[VideoService] saveTranscodedVariants - videoId: " + dto.getVideoId() +
                ", variants: " + dto.getVariants().size());

        videoRepository.findById(dto.getVideoId()).ifPresent(video -> {

            // Map DTO variants to entity variants (store only s3Key, not URL)
            List<VideoVariant> variants = dto.getVariants().stream()
                    .map(v -> new VideoVariant(
                            v.getQuality(),
                            v.getS3Key(),  // Store S3 key for future reference
                            v.getContentType() != null ? v.getContentType() : video.getContentType()
                    ))
                    .collect(Collectors.toList());

            video.setVariants(variants);
            video.setStatus(VideoStatus.PROCESSED);
            video.setProcessedAt(LocalDateTime.now());
            if (dto.getDurationSeconds() != null) {
                video.setDurationSeconds(dto.getDurationSeconds());
            }
            if (dto.getSourceResolution() != null) {
                video.setSourceResolution(dto.getSourceResolution());
            }

            // Update video's s3Key to processed bucket base path
            String previousRawKey = video.getS3Key();
            String processedBaseKey = "processed-videos/" + video.getId() + "/";
            video.setS3Key(processedBaseKey);

            // Delete raw video from S3 to save storage
            if (previousRawKey != null && !previousRawKey.startsWith("processed-videos/")) {
                try {
                    System.out.println("[VideoService] Deleting raw S3 object: " + previousRawKey);
                    s3Service.deleteRawFile(previousRawKey);
                } catch (Exception ex) {
                    // Log and continue; deletion failure should not block DB update
                    System.err.println("[VideoService] Failed to delete raw S3 object '" +
                            previousRawKey + "': " + ex.getMessage());
                }
            }

            videoRepository.save(video);
            System.out.println("[VideoService] Video " + video.getId() + " saved with " +
                    variants.size() + " variants, status: PROCESSED");
        });
    }

    public void markAsFailed(Long videoId) {
        System.out.println("[VideoService] markAsFailed - videoId: " + videoId);
        videoRepository.findById(videoId).ifPresent(video -> {
            video.setStatus(VideoStatus.FAILED);
            videoRepository.save(video);
            System.out.println("[VideoService] Video " + videoId + " status changed to FAILED");
        });
    }

    public Long resolveVideoIdFromS3Key(String s3Key) {
        System.out.println("[VideoService] resolveVideoIdFromS3Key - s3Key: " + s3Key);

        // Validate s3Key format
        if (s3Key == null || !s3Key.contains("/")) {
            System.out.println("[VideoService] ERROR: Invalid S3 key format: " + s3Key);
            throw new IllegalArgumentException("Invalid S3 key format: " + s3Key);
        }

        // Extract filename part: "raw-videos/UUID-test.mp4" → "UUID-test.mp4"
        String fileNamePart = s3Key.substring(s3Key.lastIndexOf("/") + 1);

        // Extract original filename: "UUID-test.mp4" → "test.mp4"
        int dashIndex = fileNamePart.indexOf("-");
        if (dashIndex == -1) {
            throw new IllegalArgumentException("S3 key does not contain expected UUID prefix: " + s3Key);
        }

        String originalFileName = fileNamePart.substring(dashIndex + 1);

        // Try lookup by exact s3Key first
        Optional<Video> byS3Key = videoRepository.findByS3Key(s3Key);
        if (byS3Key.isPresent()) {
            System.out.println("[VideoService] Video found by s3Key: " + byS3Key.get().getId());
            return byS3Key.get().getId();
        }

        // Fallback: lookup by original file name
        Optional<Video> byFileName = videoRepository.findByFileName(originalFileName);
        if (byFileName.isPresent()) {
            System.out.println("[VideoService] Video found by fileName: " + byFileName.get().getId());
            return byFileName.get().getId();
        }

        System.out.println("[VideoService] ERROR: No video found for S3 key: " + s3Key);
        throw new IllegalStateException("No video found for S3 key: " + s3Key);
    }
}