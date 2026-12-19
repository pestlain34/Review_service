package com.pestlain.review_service.idempotency;

import com.pestlain.review_service.auth.user.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

@Slf4j
@Service
@RequiredArgsConstructor
public class IdempotencyService {
    private final IdempotencyKeyRepository idempotencyKeyRepository;
    private final UserRepository userRepository;
    private final ObjectMapper objectMapper;

    private static final Duration TTL = Duration.ofDays(7);

    @Transactional(readOnly = true)
    public <T> Optional<T> findSavedResponse(UUID userId, String key, Class<T> type){
        return idempotencyKeyRepository.findByUserIdAndKeyValue(userId, key)
                .map(IdempotencyKey::getResponseBody)
                .map(body-> deserialize(body, type));
    }
    private String serialize(Object value){
        try{
            return objectMapper.writeValueAsString(value);
        }
        catch(JacksonException e){
            throw new IllegalStateException("Не удалось сохранить овтет для ключа идемпотентности", e);
        }
    }
    private <T> T deserialize(String json, Class<T> type){
        try{
            return objectMapper.readValue(json, type);
        }
        catch(JacksonException e){
            throw new IllegalStateException("Не удалось прочитать сохранённый ответ: " + json, e);
        }
    }
    @Transactional
    public long deleteExpiredKey(){
        Instant threshold = Instant.now().minus(TTL);
        long cnt = idempotencyKeyRepository.deleteOlderThan(threshold);
        if(cnt > 0){
            log.info("Удалено ключей идемпотентности: {} (старше {})", cnt, threshold);
        }
        return cnt;
    }

    @Transactional
    public <T> T run(UUID userId, String key, Class<T> type, Supplier<T> operation){
        Optional<IdempotencyKey> existing = idempotencyKeyRepository.findByUserIdAndKeyValue(userId, key);
        if(existing.isPresent() && existing.get().getResponseBody() != null){
            return deserialize(existing.get().getResponseBody(), type);
        }
        IdempotencyKey record = new IdempotencyKey();
        record.setCreatedAt(Instant.now());
        record.setKeyValue(key);
        record.setUser(userRepository.getReferenceById(userId));
        record = idempotencyKeyRepository.saveAndFlush(record);
        T result = operation.get();
        record.setResponseBody(serialize(result));
        record.setStatusCode(HttpStatus.CREATED.value());
        return result;
    }

}
