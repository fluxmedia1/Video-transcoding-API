package com.streaming.app.controller;

import com.streaming.app.dto.TranscodeResultDTO;
import com.streaming.app.model.Video;
import com.streaming.app.model.VideoStatus;
import com.streaming.app.service.VideoService;
import com.streaming.app.util.ResponseMessages;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/videos")
@RequiredArgsConstructor
@Slf4j
public class VideoCallbackController {

    private final VideoService videoService;

    @PostMapping("/{id}/completed")
    public ResponseEntity<String> handleVideoCompleted(
            @PathVariable Long id,
            @Valid @RequestBody TranscodeResultDTO results) {

        log.debug("Completion callback for video {} with {} variants",
                id, results.getVariants().size());
        if (!id.equals(results.getVideoId())) {
            log.warn("Rejected completion callback: path id {} != body id {}", id, results.getVideoId());
            return ResponseEntity.badRequest().body(ResponseMessages.VIDEO_ID_MISMATCH);
        }

        videoService.saveTranscodedVariants(results);
        return ResponseEntity.ok(String.format(ResponseMessages.VIDEO_PROCESSED_FORMAT, id));
    }

    // Mark video as PROCESSING
    @PostMapping("/{videoId}/processing")
    public ResponseEntity<Void> markProcessing(@PathVariable Long videoId) {
        videoService.markAsProcessing(videoId);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/{id}/failed")
    public ResponseEntity<String> handleVideoFailed(@PathVariable Long id){
        log.warn("Transcoder reported failure for video {}", id);
        videoService.markAsFailed(id);
        return ResponseEntity.ok(String.format(ResponseMessages.VIDEO_FAILED_FORMAT, id));
    }
}
