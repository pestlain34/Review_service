package com.pestlain.review_service.idempotency;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class IdempotencyKeyCleanUpScheduler {
    private final IdempotencyService idempotencyService;

    @Scheduled(cron = "0 0 4 * * *", zone = "Europe/London")
    public void deleteExpiredKeys(){
        try{
            idempotencyService.deleteExpiredKey();
        }
        catch(Exception e){
            log.error("Чистка ключей идемпотентности не выполнена, повтор по расписанию", e);
        }
    }
}
