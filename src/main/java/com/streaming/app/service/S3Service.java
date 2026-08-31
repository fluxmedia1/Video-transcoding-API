package com.streaming.app.service;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedGetObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedPutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

import java.time.Duration;
import java.util.UUID;

@Service
@Slf4j
public class S3Service {

    private S3Client s3Client;
    private S3Presigner s3Presigner;

    @Value("${aws.s3.rawBucket}")
    private String rawBucketName;          // renamed ✔️

    @Value("${aws.s3.processedBucket}")
    private String processedBucketName;    // new ✔️

    @Value("${aws.region}")
    private String region;

    @PostConstruct
    public void init() {
        this.s3Client = S3Client.builder()
                .region(Region.of(region))
                .credentialsProvider(DefaultCredentialsProvider.builder().build())
                .build();

        this.s3Presigner = S3Presigner.builder()
                .region(Region.of(region))
                .credentialsProvider(DefaultCredentialsProvider.builder().build())
                .build();
    }

    // Generate presigned URL for RAW uploads
    public String generatePresignedUrl(String s3Key, String contentType) {

        log.debug("Generating presigned upload URL for {} ({})", s3Key, contentType);
        PutObjectRequest putObjectRequest = PutObjectRequest.builder()
                .bucket(rawBucketName)        // uses RAW bucket ✔️
                .key(s3Key)
                .contentType(contentType)
                .build();

        PutObjectPresignRequest presignRequest = PutObjectPresignRequest.builder()
                .signatureDuration(Duration.ofMinutes(30))
                .putObjectRequest(putObjectRequest)
                .build();

        PresignedPutObjectRequest presignedRequest =
                s3Presigner.presignPutObject(presignRequest);

        // The presigned URL embeds a signature that grants write access - never log it
        return presignedRequest.url().toString();
    }


    // Generate RAW bucket key
    public String generateRawVideoKey(String fileName) {
        String key = "raw-videos/" + UUID.randomUUID() + "-" + fileName;
        log.debug("Generated raw video key {}", key);
        return key;
    }

    // Generate PROCESSED bucket key (for backend usage if needed)
    public String generateProcessedKey(Long videoId, String quality) {
        return "processed-videos/" + videoId + "/" + quality + ".mp4";
    }

    public String generatePresignedDownloadUrl(String s3Key, int expirationSeconds) {
        log.debug("Generating presigned download URL for {} (expires in {}s)", s3Key, expirationSeconds);

        GetObjectRequest getObjectRequest =
                GetObjectRequest.builder()
                        .bucket(processedBucketName)  // Use processed bucket
                        .key(s3Key)
                        .build();

        GetObjectPresignRequest presignRequest =
                GetObjectPresignRequest.builder()
                        .signatureDuration(Duration.ofSeconds(expirationSeconds))
                        .getObjectRequest(getObjectRequest)
                        .build();

        PresignedGetObjectRequest presignedRequest =
                s3Presigner.presignGetObject(presignRequest);

        // The presigned URL embeds a signature that grants read access - never log it
        return presignedRequest.url().toString();
    }


    // Delete from processed bucket
    public void deleteFile(String s3Key) {
        DeleteObjectRequest deleteRequest = DeleteObjectRequest.builder()
                .bucket(processedBucketName)
                .key(s3Key)
                .build();
        s3Client.deleteObject(deleteRequest);
        log.info("Deleted {} from processed bucket", s3Key);
    }

    // Delete every object under a prefix in the processed bucket (HLS segments, playlists, thumbnail)
    public void deleteProcessedPrefix(String prefix) {
        log.debug("Deleting all objects under prefix {}", prefix);
        String continuationToken = null;
        int deleted = 0;
        do {
            software.amazon.awssdk.services.s3.model.ListObjectsV2Request.Builder listBuilder =
                    software.amazon.awssdk.services.s3.model.ListObjectsV2Request.builder()
                            .bucket(processedBucketName)
                            .prefix(prefix);
            if (continuationToken != null) {
                listBuilder.continuationToken(continuationToken);
            }
            software.amazon.awssdk.services.s3.model.ListObjectsV2Response listResponse =
                    s3Client.listObjectsV2(listBuilder.build());

            if (!listResponse.contents().isEmpty()) {
                java.util.List<software.amazon.awssdk.services.s3.model.ObjectIdentifier> ids =
                        listResponse.contents().stream()
                                .map(o -> software.amazon.awssdk.services.s3.model.ObjectIdentifier.builder()
                                        .key(o.key()).build())
                                .toList();
                s3Client.deleteObjects(software.amazon.awssdk.services.s3.model.DeleteObjectsRequest.builder()
                        .bucket(processedBucketName)
                        .delete(software.amazon.awssdk.services.s3.model.Delete.builder().objects(ids).build())
                        .build());
                deleted += ids.size();
            }
            continuationToken = Boolean.TRUE.equals(listResponse.isTruncated())
                    ? listResponse.nextContinuationToken() : null;
        } while (continuationToken != null);
        log.info("Deleted {} objects under prefix {}", deleted, prefix);
    }

    // Delete from raw bucket (used to clean up after processing)
    public void deleteRawFile(String s3Key) {
        DeleteObjectRequest deleteRequest = DeleteObjectRequest.builder()
                .bucket(rawBucketName)
                .key(s3Key)
                .build();
        s3Client.deleteObject(deleteRequest);
        log.info("Deleted {} from raw bucket", s3Key);
    }

    @PreDestroy
    public void cleanup() {
        if (s3Client != null) s3Client.close();
        if (s3Presigner != null) s3Presigner.close();
    }
}