package com.streaming.app.service;

import com.streaming.app.dto.AccountDtos.ApiKeyResponse;
import com.streaming.app.dto.AccountDtos.UsageResponse;
import com.streaming.app.model.ApiKey;
import com.streaming.app.model.Plan;
import com.streaming.app.model.User;
import com.streaming.app.model.VideoStatus;
import com.streaming.app.repository.ApiKeyRepository;
import com.streaming.app.repository.UserRepository;
import com.streaming.app.repository.VideoRepository;
import com.streaming.app.security.ApiKeyHasher;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.Base64;
import java.util.List;

@Service
@RequiredArgsConstructor
public class AccountService {

    private final VideoRepository videoRepository;
    private final ApiKeyRepository apiKeyRepository;
    private final UserRepository userRepository;

    private static final SecureRandom RANDOM = new SecureRandom();

    public UsageResponse getUsage(User user) {
        LocalDateTime monthStart = LocalDateTime.now()
                .with(TemporalAdjusters.firstDayOfMonth())
                .toLocalDate().atStartOfDay();

        Plan plan = user.getPlan();
        return new UsageResponse(
                plan.name(),
                plan.getDisplayName(),
                videoRepository.countByOwnerIdAndUploadedAtAfter(user.getId(), monthStart),
                plan.getMonthlyVideoLimit(),
                videoRepository.sumStorageBytesByOwnerId(user.getId()),
                plan.getStorageLimitBytes(),
                plan.getMaxFileSizeBytes(),
                videoRepository.countByOwnerId(user.getId()),
                videoRepository.countByOwnerIdAndStatus(user.getId(), VideoStatus.PROCESSED),
                videoRepository.countByOwnerIdAndStatus(user.getId(), VideoStatus.FAILED));
    }

    public List<ApiKeyResponse> listApiKeys(User user) {
        return apiKeyRepository.findByUserOrderByCreatedAtDesc(user).stream()
                .map(k -> toResponse(k, null))
                .toList();
    }

    public ApiKeyResponse createApiKey(User user, String name) {
        byte[] bytes = new byte[24];
        RANDOM.nextBytes(bytes);
        String secret = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        String plaintext = "fx_" + secret;

        ApiKey key = ApiKey.builder()
                .user(user)
                .name(name.trim())
                .prefix(plaintext.substring(0, 8))
                .secretHash(ApiKeyHasher.sha256Hex(plaintext))
                .revoked(false)
                .createdAt(LocalDateTime.now())
                .build();
        key = apiKeyRepository.save(key);
        return toResponse(key, plaintext);
    }

    public void revokeApiKey(User user, Long keyId) {
        ApiKey key = apiKeyRepository.findById(keyId)
                .filter(k -> k.getUser().getId().equals(user.getId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "API key not found"));
        key.setRevoked(true);
        apiKeyRepository.save(key);
    }

    public User changePlan(User user, String planName) {
        Plan plan;
        try {
            plan = Plan.valueOf(planName.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown plan: " + planName);
        }
        user.setPlan(plan);
        return userRepository.save(user);
    }

    private static ApiKeyResponse toResponse(ApiKey key, String plaintext) {
        return new ApiKeyResponse(
                key.getId(), key.getName(), key.getPrefix(), key.isRevoked(),
                key.getCreatedAt(), key.getLastUsedAt(), plaintext);
    }
}
