package com.streaming.app.controller;

import com.streaming.app.dto.VideoDownloadResponse;
import com.streaming.app.dto.VideoVariantDTO;
import com.streaming.app.model.Video;
import com.streaming.app.model.VideoStatus;
import com.streaming.app.service.S3Service;
import com.streaming.app.service.VideoService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/video")
@Slf4j
public class VideoDownloadController {


    private VideoService videoService;
    private S3Service s3Service;

    public VideoDownloadController(VideoService videoService, S3Service s3Service) {
        this.videoService = videoService;
        this.s3Service = s3Service;
    }

    @GetMapping("/{id}/download")
    public ResponseEntity<VideoDownloadResponse> getVideoDownloadLinks(@PathVariable("id") Long id) {

        // getOwnedVideo throws 404 for missing or non-owned videos
        Video video = videoService.getOwnedVideo(id, com.streaming.app.security.CurrentUser.require());

        // Check if video is still processing
        if (video.getStatus() != VideoStatus.PROCESSED) {
            log.debug("Video {} not ready for download (status {})", id, video.getStatus());
            return ResponseEntity.status(HttpStatus.ACCEPTED)
                    .body(new VideoDownloadResponse(
                            video.getId(),
                            video.getStatus().toString(),
                            "Video is still being processed",
                            null
                    ));
        }

        // Check if variants exist
        if (video.getVariants() == null || video.getVariants().isEmpty()) {
            log.warn("Video {} is PROCESSED but has no variants", id);
            return ResponseEntity.status(HttpStatus.NO_CONTENT).build();
        }

        // Generate presigned URLs for each variant (expires in 1 hour)
        List<VideoVariantDTO> variantDTOs = video.getVariants().stream()
                .map(variant -> {
                    // Generate temporary presigned download URL
                    String presignedUrl = s3Service.generatePresignedDownloadUrl(
                            variant.getS3Key(),
                            3600  // 1 hour = 3600 seconds
                    );

                    return new VideoVariantDTO(
                            variant.getQuality(),
                            presignedUrl,
                            variant.getContentType()
                    );
                })
                .collect(Collectors.toList());

        log.debug("Returning {} signed variant URLs for video {}", variantDTOs.size(), id);

        return ResponseEntity.ok(new VideoDownloadResponse(
                video.getId(),
                video.getStatus().toString(),
                "Video ready for download. URLs expire in 1 hour.",
                variantDTOs
        ));
    }
}