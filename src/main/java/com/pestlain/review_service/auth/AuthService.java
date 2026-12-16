package com.pestlain.review_service.auth;

import com.pestlain.review_service.auth.dto.LoginRequest;
import com.pestlain.review_service.auth.dto.RegisterRequest;
import com.pestlain.review_service.auth.dto.TokenResponse;
import com.pestlain.review_service.auth.dto.UserResponse;
import com.pestlain.review_service.auth.user.User;
import com.pestlain.review_service.auth.user.UserRepository;
import com.pestlain.review_service.auth.user.UserStatus;
import com.pestlain.review_service.common.ConflictException;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AuthService {
    private final TokenService tokenService;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtProperties jwtProperties;
    private String dummyHash;

    @Transactional
    public UserResponse register(RegisterRequest request){
        if(userRepository.existsByUsername(request.username())) throw new ConflictException("Данное имя пользователя уже занято");
        User user = new User();
        user.setRole(UserStatus.USER);
        user.setUsername(request.username());
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        User saved = userRepository.save(user);
        return new UserResponse(saved.getId(), saved.getUsername(), saved.getRole());
    }
    public TokenResponse login(LoginRequest request){
        User user = userRepository.findByUsername(request.username()).orElse(null);
        String hash = user == null ? dummyHash: user.getPasswordHash();
        boolean passwordMatches = passwordEncoder.matches(request.password(), hash);
        if(user == null || !passwordMatches){
            throw new BadCredentialsException("Неверный логин или пароль");
        }
        return new TokenResponse(tokenService.issue(user), "Bearer", jwtProperties.accessTtl().toSeconds());
    }
    @PostConstruct
    void initDummyHash(){
        dummyHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

}
