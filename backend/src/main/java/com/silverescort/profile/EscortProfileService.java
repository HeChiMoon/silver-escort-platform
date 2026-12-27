package com.silverescort.profile;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.silverescort.auth.AuthUser;
import com.silverescort.auth.OrderAccessHelper;
import com.silverescort.common.BizException;
import com.silverescort.common.ErrorCode;
import com.silverescort.common.MaskingUtils;
import com.silverescort.common.PageResponse;
import com.silverescort.domain.entity.EscortProfileEntity;
import com.silverescort.domain.entity.UserEntity;
import com.silverescort.domain.enums.EscortAuditStatus;
import com.silverescort.domain.enums.UserRole;
import com.silverescort.domain.mapper.EscortProfileMapper;
import com.silverescort.domain.mapper.UserMapper;
import com.silverescort.profile.dto.EscortAuditRequest;
import com.silverescort.profile.dto.EscortProfileResponse;
import com.silverescort.profile.dto.EscortProfileSubmitRequest;
import com.silverescort.spi.AuditLogWriter;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class EscortProfileService {

    private final EscortProfileMapper escortProfileMapper;
    private final UserMapper userMapper;
    private final OrderAccessHelper orderAccessHelper;
    private final AuditLogWriter auditLogWriter;

    public EscortProfileService(
            EscortProfileMapper escortProfileMapper,
            UserMapper userMapper,
            OrderAccessHelper orderAccessHelper,
            AuditLogWriter auditLogWriter
    ) {
        this.escortProfileMapper = escortProfileMapper;
        this.userMapper = userMapper;
        this.orderAccessHelper = orderAccessHelper;
        this.auditLogWriter = auditLogWriter;
    }

    @Transactional
    public EscortProfileResponse submitOwnProfile(AuthUser currentUser, EscortProfileSubmitRequest request) {
        requireEscortRole(currentUser);
        String idCardMasked = MaskingUtils.maskIdCard(request.idCardNo());
        if (idCardMasked == null || idCardMasked.isBlank()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "身份证号格式无效");
        }

        String realName = request.realName().trim();
        String certificateNo = request.certificateNo().trim();
        String certificatePhotoUrl = trimToNull(request.certificatePhotoUrl());
        String serviceArea = request.serviceArea().trim();
        LocalDateTime now = LocalDateTime.now();

        EscortProfileEntity existing = escortProfileMapper.selectOne(
                new LambdaQueryWrapper<EscortProfileEntity>()
                        .eq(EscortProfileEntity::getUserId, currentUser.userId())
        );

        if (existing == null) {
            EscortProfileEntity created = new EscortProfileEntity();
            created.setUserId(currentUser.userId());
            created.setRealName(realName);
            created.setIdCardMasked(idCardMasked);
            created.setCertificateNo(certificateNo);
            created.setCertificatePhotoUrl(certificatePhotoUrl);
            created.setServiceArea(serviceArea);
            created.setAuditStatus(EscortAuditStatus.PENDING);
            created.setCompletedOrders(0);
            created.setRatingAvg(new BigDecimal("5.00"));
            created.setRatingCount(0);
            created.setCreatedAt(now);
            created.setUpdatedAt(now);
            try {
                escortProfileMapper.insert(created);
            } catch (DuplicateKeyException ex) {
                throw new BizException(ErrorCode.CONFLICT, "陪诊员资质档案已存在，请重试");
            }
            auditLogWriter.record(
                    currentUser.userId(),
                    currentUser.role().name(),
                    "ESCORT_PROFILE_SUBMIT",
                    "ESCORT_PROFILE",
                    String.valueOf(created.getId()),
                    "status=PENDING,serviceArea=" + serviceArea
            );
            UserEntity user = userMapper.selectById(currentUser.userId());
            return toResponse(escortProfileMapper.selectById(created.getId()), user);
        }

        if (existing.getAuditStatus() == EscortAuditStatus.BLACKLISTED) {
            throw new BizException(ErrorCode.ESCORT_BLACKLISTED, "陪诊员已被列入黑名单，禁止自助修改或重新提交资质");
        }

        EscortAuditStatus previousStatus = existing.getAuditStatus();
        boolean resetForReAudit = previousStatus == EscortAuditStatus.REJECTED;
        EscortAuditStatus nextStatus = resetForReAudit ? EscortAuditStatus.PENDING : previousStatus;

        LambdaUpdateWrapper<EscortProfileEntity> updateWrapper = new LambdaUpdateWrapper<EscortProfileEntity>()
                .eq(EscortProfileEntity::getId, existing.getId())
                .set(EscortProfileEntity::getRealName, realName)
                .set(EscortProfileEntity::getIdCardMasked, idCardMasked)
                .set(EscortProfileEntity::getCertificateNo, certificateNo)
                .set(EscortProfileEntity::getCertificatePhotoUrl, certificatePhotoUrl)
                .set(EscortProfileEntity::getServiceArea, serviceArea)
                .set(EscortProfileEntity::getAuditStatus, nextStatus)
                .set(EscortProfileEntity::getUpdatedAt, now);

        if (resetForReAudit) {
            updateWrapper
                    .set(EscortProfileEntity::getAuditRemark, null)
                    .set(EscortProfileEntity::getAuditedBy, null)
                    .set(EscortProfileEntity::getAuditedAt, null);
        }

        escortProfileMapper.update(null, updateWrapper);

        auditLogWriter.record(
                currentUser.userId(),
                currentUser.role().name(),
                "ESCORT_PROFILE_UPDATE",
                "ESCORT_PROFILE",
                String.valueOf(existing.getId()),
                "from=" + previousStatus + ",to=" + nextStatus + ",serviceArea=" + serviceArea
        );

        UserEntity user = userMapper.selectById(currentUser.userId());
        return toResponse(escortProfileMapper.selectById(existing.getId()), user);
    }

    public EscortProfileResponse getMyProfile(AuthUser currentUser) {
        requireEscortRole(currentUser);
        EscortProfileEntity profile = escortProfileMapper.selectOne(
                new LambdaQueryWrapper<EscortProfileEntity>()
                        .eq(EscortProfileEntity::getUserId, currentUser.userId())
        );
        if (profile == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "尚未提交陪诊员资质资料");
        }
        UserEntity user = userMapper.selectById(currentUser.userId());
        return toResponse(profile, user);
    }

    public PageResponse<EscortProfileResponse> listForAdmin(
            AuthUser currentUser,
            EscortAuditStatus auditStatus,
            int page,
            int size
    ) {
        orderAccessHelper.requireAdmin(currentUser);
        int safePage = Math.max(1, page);
        int safeSize = Math.min(Math.max(1, size), 100);

        LambdaQueryWrapper<EscortProfileEntity> query = new LambdaQueryWrapper<EscortProfileEntity>()
                .eq(auditStatus != null, EscortProfileEntity::getAuditStatus, auditStatus)
                .orderByDesc(EscortProfileEntity::getId);

        Page<EscortProfileEntity> result = escortProfileMapper.selectPage(new Page<>(safePage, safeSize), query);
        List<EscortProfileEntity> entities = result.getRecords();
        if (entities.isEmpty()) {
            return PageResponse.of(Collections.emptyList(), result.getTotal(), result.getCurrent(), result.getSize());
        }

        Set<Long> userIds = entities.stream()
                .map(EscortProfileEntity::getUserId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, UserEntity> usersById = userIds.isEmpty()
                ? Collections.emptyMap()
                : userMapper.selectBatchIds(userIds).stream()
                        .collect(Collectors.toMap(UserEntity::getId, Function.identity()));

        List<EscortProfileResponse> items = entities.stream()
                .map(entity -> toResponse(entity, usersById.get(entity.getUserId())))
                .toList();
        return PageResponse.of(items, result.getTotal(), result.getCurrent(), result.getSize());
    }

    @Transactional
    public EscortProfileResponse auditProfile(AuthUser currentUser, Long profileId, EscortAuditRequest request) {
        orderAccessHelper.requireAdmin(currentUser);
        EscortAuditStatus targetStatus = request.auditStatus();
        if (targetStatus != EscortAuditStatus.APPROVED
                && targetStatus != EscortAuditStatus.REJECTED
                && targetStatus != EscortAuditStatus.BLACKLISTED) {
            throw new BizException(ErrorCode.BAD_REQUEST, "审核状态仅支持 APPROVED、REJECTED 或 BLACKLISTED");
        }

        EscortProfileEntity existing = escortProfileMapper.selectById(profileId);
        if (existing == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "陪诊员资质档案不存在");
        }

        LocalDateTime now = LocalDateTime.now();
        String remark = trimToNull(request.auditRemark());
        EscortAuditStatus previousStatus = existing.getAuditStatus();

        escortProfileMapper.update(
                null,
                new LambdaUpdateWrapper<EscortProfileEntity>()
                        .eq(EscortProfileEntity::getId, profileId)
                        .set(EscortProfileEntity::getAuditStatus, targetStatus)
                        .set(EscortProfileEntity::getAuditRemark, remark)
                        .set(EscortProfileEntity::getAuditedBy, currentUser.userId())
                        .set(EscortProfileEntity::getAuditedAt, now)
                        .set(EscortProfileEntity::getUpdatedAt, now)
        );

        auditLogWriter.record(
                currentUser.userId(),
                currentUser.role().name(),
                "ESCORT_PROFILE_AUDIT",
                "ESCORT_PROFILE",
                String.valueOf(profileId),
                "escortUserId=" + existing.getUserId()
                        + ",from=" + previousStatus
                        + ",to=" + targetStatus
                        + ",remark=" + (remark == null ? "" : remark)
        );

        EscortProfileEntity updated = escortProfileMapper.selectById(profileId);
        UserEntity user = userMapper.selectById(updated.getUserId());
        return toResponse(updated, user);
    }

    private void requireEscortRole(AuthUser user) {
        if (user == null || user.role() != UserRole.ESCORT) {
            throw new BizException(ErrorCode.FORBIDDEN, "仅陪诊员可执行此操作");
        }
    }

    private String trimToNull(String text) {
        if (text == null) {
            return null;
        }
        String trimmed = text.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private EscortProfileResponse toResponse(EscortProfileEntity entity, UserEntity user) {
        return new EscortProfileResponse(
                entity.getId(),
                entity.getUserId(),
                user == null ? null : user.getUsername(),
                user == null ? null : user.getDisplayName(),
                user == null ? null : user.getPhoneMasked(),
                entity.getRealName(),
                entity.getIdCardMasked(),
                entity.getCertificateNo(),
                entity.getCertificatePhotoUrl(),
                entity.getServiceArea(),
                entity.getAuditStatus(),
                entity.getAuditRemark(),
                entity.getAuditedBy(),
                entity.getAuditedAt(),
                entity.getCompletedOrders(),
                entity.getRatingAvg(),
                entity.getRatingCount(),
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }
}
