package com.silverescort.auth;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.silverescort.auth.dto.AuthTokenResponse;
import com.silverescort.auth.dto.LoginRequest;
import com.silverescort.auth.dto.RegisterRequest;
import com.silverescort.auth.dto.UserProfileResponse;
import com.silverescort.auth.dto.WeChatLoginRequest;
import com.silverescort.common.BizException;
import com.silverescort.common.ErrorCode;
import com.silverescort.common.HashUtils;
import com.silverescort.common.MaskingUtils;
import com.silverescort.domain.entity.EscortProfileEntity;
import com.silverescort.domain.entity.UserEntity;
import com.silverescort.domain.enums.EscortAuditStatus;
import com.silverescort.domain.enums.UserRole;
import com.silverescort.domain.mapper.EscortProfileMapper;
import com.silverescort.domain.mapper.UserMapper;
import com.silverescort.spi.AuditLogWriter;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.UUID;

@Service
public class AuthService {

    private final UserMapper userMapper;
    private final EscortProfileMapper escortProfileMapper;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider jwtTokenProvider;
    private final WeChatCode2SessionClient weChatCode2SessionClient;
    private final AuditLogWriter auditLogWriter;

    private final com.silverescort.security.RateLimitService limits;

    public AuthService(
            com.silverescort.security.RateLimitService limits,
            UserMapper userMapper,
            EscortProfileMapper escortProfileMapper,
            PasswordEncoder passwordEncoder,
            JwtTokenProvider jwtTokenProvider,
            WeChatCode2SessionClient weChatCode2SessionClient,
            AuditLogWriter auditLogWriter
    ) {
        this.limits = limits;
        this.userMapper = userMapper;
        this.escortProfileMapper = escortProfileMapper;
        this.passwordEncoder = passwordEncoder;
        this.jwtTokenProvider = jwtTokenProvider;
        this.weChatCode2SessionClient = weChatCode2SessionClient;
        this.auditLogWriter = auditLogWriter;
    }

    @Transactional
    public AuthTokenResponse register(RegisterRequest request) {
        UserRole requestedRole = request.role() == null ? UserRole.FAMILY : request.role();
        if (requestedRole == UserRole.ADMIN) {
            throw new BizException(ErrorCode.ADMIN_REGISTER_FORBIDDEN);
        }
        String username = request.username().trim();
        Long existingCount = userMapper.selectCount(
                new LambdaQueryWrapper<UserEntity>().eq(UserEntity::getUsername, username)
        );
        if (existingCount != null && existingCount > 0) {
            throw new BizException(ErrorCode.USERNAME_EXISTS);
        }

        LocalDateTime now = LocalDateTime.now();
        UserEntity user = new UserEntity();
        user.setUsername(username);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setDisplayName(request.displayName().trim());
        user.setPhoneMasked(MaskingUtils.maskPhone(request.phone()));
        user.setRole(requestedRole);
        user.setEnabled(true);
        user.setCreatedAt(now);
        user.setUpdatedAt(now);

        try {
            userMapper.insert(user);
        } catch (DuplicateKeyException ex) {
            throw new BizException(ErrorCode.USERNAME_EXISTS);
        }

        auditLogWriter.record(
                user.getId(),
                user.getRole().name(),
                "AUTH_REGISTER",
                "USER",
                String.valueOf(user.getId()),
                "username=" + user.getUsername() + ",role=" + user.getRole().name()
        );
        return issueTokenResponse(user);
    }

    public AuthTokenResponse login(LoginRequest request, String clientIp) {
        String username = request.username().trim();
        String identity = clientIp + ":" + username.toLowerCase(java.util.Locale.ROOT);
        limits.check("login", identity);
        UserEntity user = userMapper.selectOne(
                new LambdaQueryWrapper<UserEntity>().eq(UserEntity::getUsername, username)
        );
        if (user == null || !passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            limits.failed("login", identity);
            throw new BizException(ErrorCode.INVALID_CREDENTIALS);
        }
        if (!Boolean.TRUE.equals(user.getEnabled())) {
            throw new BizException(ErrorCode.ACCOUNT_DISABLED);
        }

        limits.success("login", identity);
        auditLogWriter.record(
                user.getId(),
                user.getRole().name(),
                "AUTH_LOGIN",
                "USER",
                String.valueOf(user.getId()),
                "username=" + user.getUsername()
        );
        return issueTokenResponse(user);
    }

    @Transactional
    public AuthTokenResponse wechatLogin(WeChatLoginRequest request) {
        if (request.role() == UserRole.ADMIN) {
            throw new BizException(ErrorCode.ADMIN_REGISTER_FORBIDDEN, "禁止通过微信登录自助注册或绑定管理员账号");
        }
        WeChatCode2SessionClient.WeChatSession session = weChatCode2SessionClient.code2Session(request.code());
        UserEntity user = userMapper.selectOne(
                new LambdaQueryWrapper<UserEntity>().eq(UserEntity::getWechatOpenid, session.openid())
        );

        if (user != null) {
            if (user.getRole() == UserRole.ADMIN) {
                throw new BizException(ErrorCode.ADMIN_REGISTER_FORBIDDEN, "管理员账号禁止通过微信快捷登录");
            }
            if (!Boolean.TRUE.equals(user.getEnabled())) {
                throw new BizException(ErrorCode.ACCOUNT_DISABLED);
            }
        } else {
            UserRole targetRole = request.role() == null ? UserRole.FAMILY : request.role();
            LocalDateTime now = LocalDateTime.now();
            UserEntity created = new UserEntity();
            created.setUsername("wx_" + HashUtils.sha256Hex(session.openid()).substring(0, 16));
            created.setPasswordHash(passwordEncoder.encode(UUID.randomUUID().toString()));
            created.setWechatOpenid(session.openid());
            created.setDisplayName(resolveWeChatDisplayName(request.displayName(), session.openid()));
            created.setRole(targetRole);
            created.setEnabled(true);
            created.setCreatedAt(now);
            created.setUpdatedAt(now);
            try {
                userMapper.insert(created);
                user = created;
            } catch (DuplicateKeyException ex) {
                user = userMapper.selectOne(
                        new LambdaQueryWrapper<UserEntity>().eq(UserEntity::getWechatOpenid, session.openid())
                );
                if (user == null) {
                    throw new BizException(ErrorCode.CONFLICT, "微信账号创建冲突，请重试");
                }
                if (user.getRole() == UserRole.ADMIN) {
                    throw new BizException(ErrorCode.ADMIN_REGISTER_FORBIDDEN);
                }
                if (!Boolean.TRUE.equals(user.getEnabled())) {
                    throw new BizException(ErrorCode.ACCOUNT_DISABLED);
                }
            }
        }

        auditLogWriter.record(
                user.getId(),
                user.getRole().name(),
                "AUTH_WECHAT_LOGIN",
                "USER",
                String.valueOf(user.getId()),
                "mocked=" + session.mocked() + ",role=" + user.getRole().name()
        );
        return issueTokenResponse(user);
    }

    public UserProfileResponse currentProfile(AuthUser authUser) {
        UserEntity user = userMapper.selectById(authUser.userId());
        if (user == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        if (!Boolean.TRUE.equals(user.getEnabled())) {
            throw new BizException(ErrorCode.ACCOUNT_DISABLED);
        }
        return toProfileResponse(user);
    }

    private AuthTokenResponse issueTokenResponse(UserEntity user) {
        String token = jwtTokenProvider.generateToken(user);
        return new AuthTokenResponse(
                token,
                "Bearer",
                jwtTokenProvider.getExpirationSeconds(),
                toProfileResponse(user)
        );
    }

    private UserProfileResponse toProfileResponse(UserEntity user) {
        EscortAuditStatus escortAuditStatus = null;
        if (user.getRole() == UserRole.ESCORT) {
            EscortProfileEntity profile = escortProfileMapper.selectOne(
                    new LambdaQueryWrapper<EscortProfileEntity>().eq(EscortProfileEntity::getUserId, user.getId())
            );
            if (profile != null) {
                escortAuditStatus = profile.getAuditStatus();
            }
        }
        return new UserProfileResponse(
                user.getId(),
                user.getUsername(),
                user.getDisplayName(),
                user.getPhoneMasked(),
                user.getRole(),
                Boolean.TRUE.equals(user.getEnabled()),
                escortAuditStatus
        );
    }

    private String resolveWeChatDisplayName(String displayName, String openid) {
        if (displayName != null && !displayName.isBlank()) {
            return displayName.trim();
        }
        String suffix = openid.length() > 6 ? openid.substring(openid.length() - 6) : openid;
        return "微信用户_" + suffix;
    }
}
