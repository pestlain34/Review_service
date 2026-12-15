package com.pestlain.review_service.application;

import com.pestlain.review_service.application.dto.ApplicationResponse;
import com.pestlain.review_service.application.dto.CreateApplicationRequest;
import com.pestlain.review_service.application.dto.UpdateApplicationRequest;
import com.pestlain.review_service.common.NotFoundException;
import com.pestlain.review_service.user.User;
import com.pestlain.review_service.user.UserRepository;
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

    public ApplicationResponse find(UUID application_id){
        return mapper.toResponse(helpFind(application_id));
    }

    public List<ApplicationResponse> findAll(){
        return applicationRepository.findAll().stream().map(mapper::toResponse).toList();
    }
    @Transactional
    public ApplicationResponse create(CreateApplicationRequest request){
        User user = helpFindUser(request.userId());
        Application application = new Application(user, request.text(), request.amount(), request.month());
        return mapper.toResponse(applicationRepository.save(application));
    }
    @Transactional
    public ApplicationResponse update(UpdateApplicationRequest request, UUID id){
        Application application = helpFind(id);
        mapper.applyUpdate(application, request);
        return mapper.toResponse(application);
    }
    @Transactional
    public void delete(UUID id){
        Application application = helpFind(id);
        applicationRepository.delete(application);
    }

    private Application helpFind(UUID applicationId){
        return applicationRepository.findById(applicationId).orElseThrow(() ->new NotFoundException("Заявка с id: %s не найдена".formatted(applicationId)));
    }
    private User helpFindUser(UUID userId){
        return userRepository.findById(userId).orElseThrow(() ->new NotFoundException("Пользователь с id: %s не найден".formatted(userId)));
    }

}
