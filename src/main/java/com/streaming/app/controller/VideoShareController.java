package com.streaming.app.controller;

import com.streaming.app.model.Video;
import com.streaming.app.security.CurrentUser;
import com.streaming.app.service.VideoService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

/** Owner-side controls for public sharing (the public playback lives in PublicWatchController). */
@RestController
@RequestMapping("/api/video")
@RequiredArgsConstructor
public class VideoShareController {

    private final VideoService videoService;

    @PostMapping("/{id}/share")
    public ResponseEntity<Map<String, String>> enableShare(@PathVariable Long id) {
        System.out.println("[VideoShareController] POST /api/video/" + id + "/share");
        Video video = videoService.enableSharing(id, CurrentUser.require());
        Map<String, String> body = new HashMap<>();
        body.put("shareToken", video.getShareToken());
        return ResponseEntity.ok(body);
    }

    @DeleteMapping("/{id}/share")
    public ResponseEntity<Void> disableShare(@PathVariable Long id) {
        System.out.println("[VideoShareController] DELETE /api/video/" + id + "/share");
        videoService.disableSharing(id, CurrentUser.require());
        return ResponseEntity.noContent().build();
    }
}
