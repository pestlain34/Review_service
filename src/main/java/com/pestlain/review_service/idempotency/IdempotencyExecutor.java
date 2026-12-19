package com.pestlain.review_service.idempotency;

import com.pestlain.review_service.common.ConflictException;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

import java.util.UUID;
import java.util.function.Supplier;

@Service
@RequiredArgsConstructor
public class IdempotencyExecutor {
    private final IdempotencyService idempotencyService;

    public <T> T execute(UUID userId, String key, Class<T> type, Supplier<T> operation){
        try{
            return idempotencyService.run(userId, key, type, operation);
        }
        catch(DataIntegrityViolationException e){
            return idempotencyService.findSavedResponse(userId, key, type)
                    .orElseThrow(()-> new ConflictException("Запрос с этим ключом еще обрабатывается"));
        }
    }
}
