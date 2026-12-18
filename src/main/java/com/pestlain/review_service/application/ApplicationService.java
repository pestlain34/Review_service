package com.pestlain.review_service.application;

import com.pestlain.review_service.application.dto.ApplicationResponse;
import com.pestlain.review_service.application.dto.CreateApplicationRequest;
import com.pestlain.review_service.application.dto.DecisionRequest;
import com.pestlain.review_service.application.dto.UpdateApplicationRequest;
import com.pestlain.review_service.common.ConflictException;
import com.pestlain.review_service.common.NotFoundException;
import com.pestlain.review_service.auth.user.User;
import com.pestlain.review_service.auth.user.UserRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ApplicationService {
    private final ApplicationRepository applicationRepository;
    private final UserRepository userRepository;
    private final ApplicationMapper mapper;

    @PreAuthorize("hasAnyRole('USER', 'ADMIN')")
    public ApplicationResponse find(UUID application_id, UUID userId, Authentication authentication){
        boolean isEmployee = authentication.getAuthorities()
                .stream().anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));
        UUID currentUserId = UUID.fromString(authentication.getName());
        Application application;
        if(isEmployee){
            application =applicationRepository.findById(application_id).orElseThrow(() -> new NotFoundException("Заявка не найдена"));
        }
        else{
            application = helpFind(application_id, userId);
        }
        return mapper.toResponse(application);

    }

    public List<ApplicationResponse> findAll(UUID userId){
        return applicationRepository.findAllByUserId(userId).stream().map(mapper::toResponse).toList();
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

    @PreAuthorize("hasRole('ADMIN')")
    public List<ApplicationResponse> findPending(UUID userId){
        return applicationRepository
                .findALLByStatus(ApplicationStatus.SUBMITTED)
                .stream()
                .map(mapper::toResponse)
                .toList();
    }

    @Transactional
    @PreAuthorize("hasRole('ADMIN')")
    public ApplicationResponse makeDecision(
            UUID applicationId,
            UUID employeeId,
            DecisionRequest request
    ){
        ApplicationStatus status = request.status();
        if(status != ApplicationStatus.APPROVED && status != ApplicationStatus.REJECTED){
            throw new IllegalArgumentException("Недопустимый статус");
        }
        if(status == ApplicationStatus.REJECTED && (request.rejectReason() == null || request.rejectReason().isBlank())){
            throw new IllegalArgumentException("Укажите причину отказа");
        }
        User employee = userRepository.findById(employeeId).orElseThrow(()-> new NotFoundException("Сотруднки не найден"));
        int updated = applicationRepository.decide(applicationId, status, employee, status == ApplicationStatus.APPROVED ? null: request.rejectReason(), ApplicationStatus.SUBMITTED);
        if(updated == 0){
            if(!applicationRepository.existsById(applicationId)){
                throw new NotFoundException("Заявка не найдена");
            }
            throw new ConflictException("Решение уже принято");
        }
        Application afterUpdate = applicationRepository.findById(applicationId).orElseThrow(()-> new NotFoundException("Запись не найдена"));
        return mapper.toResponse(afterUpdate);
    }



    private Application helpFind(UUID applicationId, UUID userId){
        return applicationRepository.findByIdAndUserId(applicationId, userId).orElseThrow(() ->new NotFoundException("Заявка с id: %s не найдена".formatted(applicationId)));
    }
    private User helpFindUser(UUID userId){
        return userRepository.findById(userId).orElseThrow(() ->new NotFoundException("Пользователь с id: %s не найден".formatted(userId)));
    }

}
