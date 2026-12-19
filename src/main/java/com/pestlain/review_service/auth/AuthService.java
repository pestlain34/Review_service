package com.pestlain.review_service.auth;

import com.pestlain.review_service.auth.dto.LoginRequest;
import com.pestlain.review_service.auth.dto.RegisterRequest;
import com.pestlain.review_service.auth.dto.TokenResponse;
import com.pestlain.review_service.auth.dto.UserResponse;
import com.pestlain.review_service.auth.user.User;
import com.pestlain.review_service.auth.user.UserRepository;
import com.pestlain.review_service.auth.user.UserStatus;
import com.pestlain.review_service.common.ConflictException;
import com.pestlain.review_service.common.NotFoundException;
import com.pestlain.review_service.utils.HashUtils;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
@Slf4j
public class AuthService {
    private final TokenService tokenService;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtProperties jwtProperties;
    private final RefreshTokenRepository refreshTokenRepository;
    private final RefreshTokenRevoker refreshTokenRevoker;
    private final HashUtils hashUtils;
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
    @Transactional
    public TokenResponse login(LoginRequest request){
        User user = userRepository.findByUsername(request.username()).orElse(null);
        String hash = user == null ? dummyHash: user.getPasswordHash();
        boolean passwordMatches = passwordEncoder.matches(request.password(), hash);
        if(user == null || !passwordMatches){
            log.warn("Неудачная попытка входа: username = {}", request.username());
            throw new BadCredentialsException("Неверный логин или пароль");
        }
        user = userRepository.findByIdForUpdate(user.getId()).orElseThrow();
        log.info("Вход выполнен: userId={}", user.getId());
        return new TokenResponse(tokenService.issue(user), "Bearer", jwtProperties.accessTtl().toSeconds(), tokenService.issueRefreshToken(user.getId()));
    }
    @PostConstruct
    void initDummyHash(){
        dummyHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }
    @Transactional
    public void logout(String rawToken) {
        String hash = hashUtils.sha256(rawToken);

        refreshTokenRepository.findUserIdByTokenHash(hash)
                .ifPresent(userId -> {
                    userRepository.findByIdForUpdate(userId).orElseThrow();

                    refreshTokenRepository.findByTokenHash(hash)
                            .filter(token -> token.getRevokedAt() == null)
                            .ifPresent(token -> token.setRevokedAt(Instant.now()));
                });
    }
    @Transactional(noRollbackFor = BadCredentialsException.class)
    public TokenResponse refresh(String rawToken){
        UUID userId = refreshTokenRepository.findUserIdByTokenHash(hashUtils.sha256(rawToken))
                .orElseThrow(()-> new BadCredentialsException("Токен не действителен"));
        User user = userRepository.findByIdForUpdate(userId)
                .orElseThrow(()-> new BadCredentialsException("Токен не действителен"));
        RefreshToken stored = refreshTokenRepository.findByTokenHash(hashUtils.sha256(rawToken))
                .orElseThrow(()-> new BadCredentialsException("Токен не действителен"));
        if(stored.getRevokedAt() != null){
            log.warn("Повторное использование refresh-токена, отозваны все: userId ={}", stored.getUserId());
            refreshTokenRevoker.revokeAllForUser(stored.getUserId());
            throw new BadCredentialsException("Токен не действителен");
        }
        if(stored.getExpiresAt().isBefore(Instant.now())){
            throw new BadCredentialsException("Токен не действителен");
        }
        stored.setRevokedAt(Instant.now());
        return new TokenResponse(tokenService.issue(user), "Bearer", jwtProperties.accessTtl().toSeconds(), tokenService.issueRefreshToken(user.getId()));


    }

}
