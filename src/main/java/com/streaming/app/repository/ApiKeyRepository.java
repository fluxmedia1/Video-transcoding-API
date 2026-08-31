package com.streaming.app.repository;

import com.streaming.app.model.ApiKey;
import com.streaming.app.model.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ApiKeyRepository extends JpaRepository<ApiKey, Long> {

    List<ApiKey> findByUserOrderByCreatedAtDesc(User user);

    Optional<ApiKey> findBySecretHashAndRevokedFalse(String secretHash);
}
