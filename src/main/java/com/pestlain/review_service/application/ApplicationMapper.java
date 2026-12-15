package com.pestlain.review_service.application;
import com.pestlain.review_service.application.dto.ApplicationResponse;
import com.pestlain.review_service.application.dto.CreateApplicationRequest;
import com.pestlain.review_service.application.dto.UpdateApplicationRequest;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

@Mapper(componentModel = "spring")
public interface ApplicationMapper {
    @Mapping(source = "user.id", target = "userId")
    @Mapping(source = "decidedBy.id", target = "decidedBy")
    ApplicationResponse toResponse(Application application);
    Application toEntity(CreateApplicationRequest request);
    void applyUpdate(@MappingTarget Application application, UpdateApplicationRequest request);
}
