package com.pestlain.review_service.idempotency;

import com.pestlain.review_service.application.dto.CreateApplicationRequest;
import com.pestlain.review_service.common.ConflictException;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.hibernate.exception.ConstraintViolationException;

import java.util.UUID;
import java.util.function.Supplier;

@Service
@RequiredArgsConstructor
public class IdempotencyExecutor {
    private final IdempotencyService idempotencyService;

    public <T> T execute(UUID userId, String key, Class<T> type, Supplier<T> operation, CreateApplicationRequest request){
        try{
            return idempotencyService.run(userId, key, type, operation, idempotencyService.hashRequest(request));
        }
        catch(DataIntegrityViolationException e){
            if(!isIdempotencyConflict(e)){
                throw e;
            }
            return idempotencyService.findSavedResponse(userId, key, type, idempotencyService.hashRequest(request))
                    .orElseThrow(()-> new ConflictException("Запрос с этим ключом еще обрабатывается"));
        }
    }
    private boolean isIdempotencyConflict(DataIntegrityViolationException e){
        for(Throwable cause = e; cause != null; cause = cause.getCause()){
            if(cause instanceof ConstraintViolationException violation
            && "23505".equals(violation.getSQLState())
            && "uq_idempotency_user_key".equals(violation.getConstraintName())){
                return true;
            }
        }
        return false;
    }
}
