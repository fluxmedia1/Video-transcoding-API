package com.streaming.app.repository;

import com.streaming.app.model.Video;
import com.streaming.app.model.VideoStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface VideoRepository extends JpaRepository<Video, Long> {

    List<Video> findByStatus(VideoStatus status);
    List<Video> findByStatusOrderByUploadedAtAsc(VideoStatus status);

    Optional<Video> findByS3Key(String s3Key);

    Optional<Video> findByFileName(String originalFileName);

    List<Video> findByOwnerIdOrderByUploadedAtDesc(Long ownerId);

    Optional<Video> findByShareToken(String shareToken);

    long countByOwnerIdAndUploadedAtAfter(Long ownerId, java.time.LocalDateTime after);

    @org.springframework.data.jpa.repository.Query(
            "select coalesce(sum(v.sizeBytes), 0) from Video v where v.owner.id = :ownerId and v.status <> com.streaming.app.model.VideoStatus.FAILED")
    long sumStorageBytesByOwnerId(@org.springframework.data.repository.query.Param("ownerId") Long ownerId);

    long countByOwnerIdAndStatus(Long ownerId, VideoStatus status);

    long countByOwnerId(Long ownerId);
}
