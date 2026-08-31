package com.streaming.app.controller;

import com.streaming.app.dto.PublicWatchResponse;
import com.streaming.app.model.Video;
import com.streaming.app.model.VideoVariant;
import com.streaming.app.service.S3Service;
import com.streaming.app.service.VideoService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/**
 * Unauthenticated playback endpoint for shared videos. The share token is the
 * capability — it's unguessable and revocable by the owner. Permitted in
 * SecurityConfig under /api/public/**.
 */
@RestController
@RequestMapping("/api/public")
@RequiredArgsConstructor
public class PublicWatchController {

    /** Signed URL lifetime for public playback (6 hours). */
    private static final int PUBLIC_URL_EXPIRY_SECONDS = 6 * 3600;

    private final VideoService videoService;
    private final S3Service s3Service;

    @GetMapping("/watch/{token}")
    public ResponseEntity<PublicWatchResponse> watch(@PathVariable String token) {
        System.out.println("[PublicWatchController] GET /api/public/watch/<token>");
        Video video = videoService.getSharedVideo(token);

        VideoVariant master = findVariant(video, true);
        if (master == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Video not available");
        }
        VideoVariant thumbnail = findVariant(video, false);

        String masterUrl = s3Service.generatePresignedDownloadUrl(master.getS3Key(), PUBLIC_URL_EXPIRY_SECONDS);
        String thumbnailUrl = thumbnail != null
                ? s3Service.generatePresignedDownloadUrl(thumbnail.getS3Key(), PUBLIC_URL_EXPIRY_SECONDS)
                : null;

        return ResponseEntity.ok(new PublicWatchResponse(
                video.getFileName(),
                video.getDurationSeconds(),
                video.getSourceResolution(),
                masterUrl,
                thumbnailUrl,
                PUBLIC_URL_EXPIRY_SECONDS));
    }

    /** wantMaster=true → the HLS master playlist variant; false → the thumbnail image. */
    private static VideoVariant findVariant(Video video, boolean wantMaster) {
        if (video.getVariants() == null) return null;
        for (VideoVariant v : video.getVariants()) {
            String quality = v.getQuality() != null ? v.getQuality().toLowerCase() : "";
            String contentType = v.getContentType() != null ? v.getContentType() : "";
            boolean isMaster = quality.contains("hls") || quality.contains("master")
                    || contentType.contains("mpegurl")
                    || (v.getS3Key() != null && v.getS3Key().endsWith("master.m3u8"));
            boolean isThumbnail = quality.contains("thumb") || contentType.startsWith("image");
            if (wantMaster && isMaster) return v;
            if (!wantMaster && isThumbnail) return v;
        }
        return null;
    }
}
