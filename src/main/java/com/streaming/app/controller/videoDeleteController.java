package com.streaming.app.controller;

import com.streaming.app.security.CurrentUser;
import com.streaming.app.service.VideoService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("api/video")
public class videoDeleteController {

    @Autowired
    private VideoService videoService;

    // Deletes the caller's video: S3 objects (processed HLS tree or raw upload) + DB row
    @DeleteMapping("/{id}")
    public ResponseEntity<Map<String, String>> deleteVideo(@PathVariable Long id)
    {
        System.out.println("[videoDeleteController] DELETE /api/video/" + id);
        videoService.deleteOwnedVideo(id, CurrentUser.require());
        return ResponseEntity.ok(Map.of("message", "Video deleted"));
    }
}
