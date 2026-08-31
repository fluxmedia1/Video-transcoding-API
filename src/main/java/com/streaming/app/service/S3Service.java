package com.streaming.app.service;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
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

        System.out.println("[S3Service] generatePresignedUrl - s3Key: " + s3Key + ", contentType: " + contentType);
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

        String url = presignedRequest.url().toString();
        System.out.println("[S3Service] Presigned URL generated: " + url);
        return url;
    }


    // Generate RAW bucket key
    public String generateRawVideoKey(String fileName) {
        String key = "raw-videos/" + UUID.randomUUID() + "-" + fileName;
        System.out.println("[S3Service] generateRawVideoKey - fileName: " + fileName + ", key: " + key);
        return key;
    }

    // Generate PROCESSED bucket key (for backend usage if needed)
    public String generateProcessedKey(Long videoId, String quality) {
        return "processed-videos/" + videoId + "/" + quality + ".mp4";
    }

    public String generatePresignedDownloadUrl(String s3Key, int expirationSeconds) {
        System.out.println("[S3Service] generatePresignedDownloadUrl - s3Key: " + s3Key +
                ", expiration: " + expirationSeconds + "s");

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

        String url = presignedRequest.url().toString();
        System.out.println("[S3Service] Presigned download URL generated: " + url);
        return url;
    }


    // Delete from processed bucket
    public void deleteFile(String s3Key) {
        System.out.println("[S3Service] deleteFile - s3Key: " + s3Key + ", bucket: " + processedBucketName);
        DeleteObjectRequest deleteRequest = DeleteObjectRequest.builder()
                .bucket(processedBucketName)
                .key(s3Key)
                .build();
        s3Client.deleteObject(deleteRequest);
        System.out.println("[S3Service] File deleted successfully: " + s3Key);
    }

    // Delete every object under a prefix in the processed bucket (HLS segments, playlists, thumbnail)
    public void deleteProcessedPrefix(String prefix) {
        System.out.println("[S3Service] deleteProcessedPrefix - prefix: " + prefix + ", bucket: " + processedBucketName);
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
        System.out.println("[S3Service] Deleted " + deleted + " objects under prefix: " + prefix);
    }

    // Delete from raw bucket (used to clean up after processing)
    public void deleteRawFile(String s3Key) {
        System.out.println("[S3Service] deleteRawFile - s3Key: " + s3Key + ", bucket: " + rawBucketName);
        DeleteObjectRequest deleteRequest = DeleteObjectRequest.builder()
                .bucket(rawBucketName)
                .key(s3Key)
                .build();
        s3Client.deleteObject(deleteRequest);
        System.out.println("[S3Service] Raw file deleted successfully: " + s3Key);
    }

    @PreDestroy
    public void cleanup() {
        if (s3Client != null) s3Client.close();
        if (s3Presigner != null) s3Presigner.close();
    }
}