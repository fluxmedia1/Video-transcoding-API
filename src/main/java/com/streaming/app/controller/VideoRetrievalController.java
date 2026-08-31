package com.streaming.app.controller;

import com.streaming.app.model.User;
import com.streaming.app.model.Video;
import com.streaming.app.model.VideoStatus;
import com.streaming.app.security.CurrentUser;
import com.streaming.app.service.VideoService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/videos")
@RequiredArgsConstructor
@Slf4j
public class VideoRetrievalController {

    private final VideoService videoService;

    // 1. Fetch video by ID (only the owner's videos are visible)
    @GetMapping("/{id}")
    public ResponseEntity<Video> getVideoById(@PathVariable Long id) {
        User user = CurrentUser.require();
        return ResponseEntity.ok(videoService.getOwnedVideo(id, user));
    }

    // 2. Current user's video library, newest first
    @GetMapping("/mine")
    public ResponseEntity<List<Video>> getMyVideos() {
        User user = CurrentUser.require();
        List<Video> videos = videoService.getVideosForOwner(user.getId());
        log.debug("Returned {} videos for user {}", videos.size(), user.getId());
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
        log.debug("Returned {} {} videos for user {}", videos.size(), videoStatus, user.getId());
        return ResponseEntity.ok(videos);
    }
}
