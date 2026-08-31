package com.streaming.app.controller;

import com.streaming.app.model.User;
import com.streaming.app.model.Video;
import com.streaming.app.model.VideoStatus;
import com.streaming.app.security.CurrentUser;
import com.streaming.app.service.VideoService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/videos")
@RequiredArgsConstructor
public class VideoRetrievalController {

    private final VideoService videoService;

    // 1. Fetch video by ID (only the owner's videos are visible)
    @GetMapping("/{id}")
    public ResponseEntity<Video> getVideoById(@PathVariable Long id) {
        System.out.println("[VideoRetrievalController] GET /api/videos/" + id + " - Fetching video by ID");
        User user = CurrentUser.require();
        return ResponseEntity.ok(videoService.getOwnedVideo(id, user));
    }

    // 2. Current user's video library, newest first
    @GetMapping("/mine")
    public ResponseEntity<List<Video>> getMyVideos() {
        User user = CurrentUser.require();
        List<Video> videos = videoService.getVideosForOwner(user.getId());
        System.out.println("[VideoRetrievalController] GET /api/videos/mine - " + videos.size()
                + " videos for user " + user.getId());
        return ResponseEntity.ok(videos);
    }

    // 3. Current user's videos filtered by status
    @GetMapping("/status/{status}")
    public ResponseEntity<List<Video>> getVideosByStatus(@PathVariable String status) {
        User user = CurrentUser.require();
        VideoStatus videoStatus = VideoStatus.valueOf(status.toUpperCase());
        List<Video> videos = videoService.getVideosForOwner(user.getId()).stream()
                .filter(v -> v.getStatus() == videoStatus)
                .toList();
        System.out.println("[VideoRetrievalController] GET /api/videos/status/" + status + " - "
                + videos.size() + " videos for user " + user.getId());
        return ResponseEntity.ok(videos);
    }
}
