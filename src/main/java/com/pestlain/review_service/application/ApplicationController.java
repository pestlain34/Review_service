package com.pestlain.review_service.application;

import com.pestlain.review_service.application.dto.ApplicationResponse;
import com.pestlain.review_service.application.dto.CreateApplicationRequest;
import com.pestlain.review_service.application.dto.UpdateApplicationRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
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

    @GetMapping("/{id}")
    public ApplicationResponse findById(@PathVariable UUID id){return applicationService.find(id);}

    @GetMapping
    public List<ApplicationResponse> findAll(){
        return applicationService.findAll();
    }
    @PostMapping
    public ResponseEntity<ApplicationResponse> create(@Valid @RequestBody CreateApplicationRequest request){
        ApplicationResponse created = applicationService.create(request);
        URI location = ServletUriComponentsBuilder.fromCurrentRequest().path("/{id}").buildAndExpand(created.id()).toUri();
        return ResponseEntity.created(location).body(created);
    }
    @PutMapping("/{id}")
    public ApplicationResponse update(@Valid @RequestBody UpdateApplicationRequest request, UUID id){
        return applicationService.update(request,id);
    }
    @DeleteMapping("/{id}")
    public void delete(@PathVariable UUID id){
        applicationService.delete(id);
    }



}
