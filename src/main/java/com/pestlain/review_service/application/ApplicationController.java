package com.pestlain.review_service.application;

import com.pestlain.review_service.application.dto.ApplicationResponse;
import com.pestlain.review_service.application.dto.CreateApplicationRequest;
import com.pestlain.review_service.application.dto.DecisionRequest;
import com.pestlain.review_service.application.dto.UpdateApplicationRequest;
import com.pestlain.review_service.idempotency.IdempotencyExecutor;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import java.net.URI;
import java.util.List;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/applications")
public class ApplicationController {
    private final ApplicationService applicationService;
    private final IdempotencyExecutor idempotencyExecutor;

    @GetMapping("/{id}")
    public ApplicationResponse findById(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt, Authentication authentication){return applicationService.find(id, userId(jwt), authentication);}

    @GetMapping
    public List<ApplicationResponse> findAll(@AuthenticationPrincipal Jwt jwt){
        return applicationService.findAll(userId(jwt));
    }
    @PostMapping
    public ResponseEntity<ApplicationResponse> create(
            @Valid @RequestBody CreateApplicationRequest request,
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader(value = "Idempotency-key", required = false)
            @Size(min = 1, max = 255)
            @Pattern(regexp = "\\S+")
            String idempotencyKey
    ){
        ApplicationResponse created = (idempotencyKey == null) ? applicationService.create(request, userId(jwt)) : idempotencyExecutor.execute(userId(jwt), idempotencyKey, ApplicationResponse.class, ()->applicationService.create(request, userId(jwt)), request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}").buildAndExpand(created.id()).toUri();
        return ResponseEntity.created(location).body(created);
    }
    @PutMapping("/{id}")
    public ApplicationResponse update(@Valid @RequestBody UpdateApplicationRequest request, @PathVariable UUID id,  @AuthenticationPrincipal Jwt jwt){
        return applicationService.update(request,id, userId(jwt));
    }
    @DeleteMapping("/{id}")
    public void delete(@PathVariable UUID id,  @AuthenticationPrincipal Jwt jwt){
        applicationService.delete(id, userId(jwt));
    }


    @GetMapping("/pending")
    public List<ApplicationResponse> findPending(@AuthenticationPrincipal Jwt jwt){
        return applicationService.findPending(userId(jwt));
    }
    @PatchMapping("/{id}/decision")
    public ApplicationResponse makeDecision(@PathVariable UUID id, @Valid @RequestBody DecisionRequest request, @AuthenticationPrincipal Jwt jwt){
        return applicationService.makeDecision(id, userId(jwt), request);
    }



    private UUID userId(Jwt jwt){
        return UUID.fromString(jwt.getSubject());
    }

}
