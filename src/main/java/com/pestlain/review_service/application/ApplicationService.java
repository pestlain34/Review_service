package com.pestlain.review_service.application;

import com.pestlain.review_service.application.dto.ApplicationResponse;
import com.pestlain.review_service.application.dto.CreateApplicationRequest;
import com.pestlain.review_service.application.dto.UpdateApplicationRequest;
import com.pestlain.review_service.common.NotFoundException;
import com.pestlain.review_service.auth.user.User;
import com.pestlain.review_service.auth.user.UserRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ApplicationService {
    private final ApplicationRepository applicationRepository;
    private final UserRepository userRepository;
    private final ApplicationMapper mapper;

    public ApplicationResponse find(UUID application_id, UUID userId){
        return mapper.toResponse(helpFind(application_id, userId));
    }

    public List<ApplicationResponse> findAll(UUID userId){
        return applicationRepository.findAll().stream().map(mapper::toResponse).toList();
    }
    @Transactional
    public ApplicationResponse create(CreateApplicationRequest request, UUID userId){
        User user = helpFindUser(userId);
        Application application = new Application(user, request.text(), request.amount(), request.month());
        return mapper.toResponse(applicationRepository.save(application));
    }
    @Transactional
    public ApplicationResponse update(UpdateApplicationRequest request, UUID id, UUID userId){
        Application application = helpFind(id, userId);
        mapper.applyUpdate(application, request);
        return mapper.toResponse(application);
    }
    @Transactional
    public void delete(UUID id, UUID userId){
        Application application = helpFind(id, userId);
        applicationRepository.delete(application);
    }

    private Application helpFind(UUID applicationId, UUID userId){
        return applicationRepository.findByIdAndUserId(applicationId, userId).orElseThrow(() ->new NotFoundException("Заявка с id: %s не найдена".formatted(applicationId)));
    }
    private User helpFindUser(UUID userId){
        return userRepository.findById(userId).orElseThrow(() ->new NotFoundException("Пользователь с id: %s не найден".formatted(userId)));
    }

}
