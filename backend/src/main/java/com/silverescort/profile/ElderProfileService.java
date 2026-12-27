package com.silverescort.profile;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.silverescort.auth.AuthUser;
import com.silverescort.common.BizException;
import com.silverescort.common.ErrorCode;
import com.silverescort.common.MaskingUtils;
import com.silverescort.domain.entity.ElderProfileEntity;
import com.silverescort.domain.entity.EscortOrderEntity;
import com.silverescort.domain.enums.UserRole;
import com.silverescort.domain.mapper.ElderProfileMapper;
import com.silverescort.domain.mapper.EscortOrderMapper;
import com.silverescort.profile.dto.ElderProfileRequest;
import com.silverescort.profile.dto.ElderProfileResponse;
import com.silverescort.spi.AuditLogWriter;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

@Service
public class ElderProfileService {

    private final ElderProfileMapper elderProfileMapper;
    private final EscortOrderMapper escortOrderMapper;
    private final AuditLogWriter auditLogWriter;

    public ElderProfileService(
            ElderProfileMapper elderProfileMapper,
            EscortOrderMapper escortOrderMapper,
            AuditLogWriter auditLogWriter
    ) {
        this.elderProfileMapper = elderProfileMapper;
        this.escortOrderMapper = escortOrderMapper;
        this.auditLogWriter = auditLogWriter;
    }

    @Transactional
    public ElderProfileResponse create(AuthUser currentUser, ElderProfileRequest request) {
        requireFamilyRole(currentUser);
        String phone = request.phone().trim();
        String phoneMasked = MaskingUtils.maskPhone(phone);
        if (phoneMasked == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "联系电话无效");
        }

        LocalDateTime now = LocalDateTime.now();
        ElderProfileEntity entity = new ElderProfileEntity();
        entity.setFamilyUserId(currentUser.userId());
        entity.setName(request.name().trim());
        entity.setAge(request.age());
        entity.setPhone(phone);
        entity.setPhoneMasked(phoneMasked);
        entity.setEmergencyContactName(request.emergencyContactName().trim());
        entity.setEmergencyContactPhone(request.emergencyContactPhone().trim());
        entity.setCareTags(trimToNull(request.careTags()));
        entity.setMobilityNote(trimToNull(request.mobilityNote()));
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);

        elderProfileMapper.insert(entity);

        auditLogWriter.record(
                currentUser.userId(),
                currentUser.role().name(),
                "ELDER_PROFILE_CREATE",
                "ELDER_PROFILE",
                String.valueOf(entity.getId()),
                "name=" + entity.getName() + ",age=" + entity.getAge()
        );
        return toResponse(elderProfileMapper.selectById(entity.getId()));
    }

    public List<ElderProfileResponse> list(AuthUser currentUser) {
        if (currentUser == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        if (currentUser.role() == UserRole.FAMILY) {
            return elderProfileMapper.selectList(
                            new LambdaQueryWrapper<ElderProfileEntity>()
                                    .eq(ElderProfileEntity::getFamilyUserId, currentUser.userId())
                                    .orderByDesc(ElderProfileEntity::getId)
                    ).stream()
                    .map(this::toResponse)
                    .toList();
        }
        if (currentUser.role() == UserRole.ADMIN) {
            return elderProfileMapper.selectList(
                            new LambdaQueryWrapper<ElderProfileEntity>()
                                    .orderByDesc(ElderProfileEntity::getId)
                    ).stream()
                    .map(this::toResponse)
                    .toList();
        }
        throw new BizException(ErrorCode.FORBIDDEN, "仅家属或管理员可查看老人照护档案");
    }

    public ElderProfileResponse getById(AuthUser currentUser, Long elderId) {
        if (currentUser == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        if (currentUser.role() != UserRole.FAMILY && currentUser.role() != UserRole.ADMIN) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权访问老人照护档案");
        }
        ElderProfileEntity elder = requireExists(elderId);
        if (currentUser.role() == UserRole.FAMILY && !Objects.equals(elder.getFamilyUserId(), currentUser.userId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权访问他人老人档案");
        }
        return toResponse(elder);
    }

    @Transactional
    public ElderProfileResponse update(AuthUser currentUser, Long elderId, ElderProfileRequest request) {
        ElderProfileEntity existing = requireFamilyOwner(currentUser, elderId);
        String phone = request.phone().trim();
        String phoneMasked = MaskingUtils.maskPhone(phone);
        if (phoneMasked == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "联系电话无效");
        }

        LocalDateTime now = LocalDateTime.now();
        elderProfileMapper.update(
                null,
                new LambdaUpdateWrapper<ElderProfileEntity>()
                        .eq(ElderProfileEntity::getId, existing.getId())
                        .set(ElderProfileEntity::getName, request.name().trim())
                        .set(ElderProfileEntity::getAge, request.age())
                        .set(ElderProfileEntity::getPhone, phone)
                        .set(ElderProfileEntity::getPhoneMasked, phoneMasked)
                        .set(ElderProfileEntity::getEmergencyContactName, request.emergencyContactName().trim())
                        .set(ElderProfileEntity::getEmergencyContactPhone, request.emergencyContactPhone().trim())
                        .set(ElderProfileEntity::getCareTags, trimToNull(request.careTags()))
                        .set(ElderProfileEntity::getMobilityNote, trimToNull(request.mobilityNote()))
                        .set(ElderProfileEntity::getUpdatedAt, now)
        );

        auditLogWriter.record(
                currentUser.userId(),
                currentUser.role().name(),
                "ELDER_PROFILE_UPDATE",
                "ELDER_PROFILE",
                String.valueOf(elderId),
                "name=" + request.name().trim() + ",age=" + request.age()
        );
        return toResponse(elderProfileMapper.selectById(elderId));
    }

    @Transactional
    public void delete(AuthUser currentUser, Long elderId) {
        ElderProfileEntity existing = requireFamilyOwner(currentUser, elderId);
        Long referencedOrders = escortOrderMapper.selectCount(
                new LambdaQueryWrapper<EscortOrderEntity>()
                        .eq(EscortOrderEntity::getElderId, existing.getId())
        );
        if (referencedOrders != null && referencedOrders > 0) {
            throw new BizException(ErrorCode.CONFLICT, "该老人档案已关联陪诊订单，无法删除");
        }

        try {
            elderProfileMapper.deleteById(existing.getId());
        } catch (DataIntegrityViolationException ex) {
            throw new BizException(ErrorCode.CONFLICT, "该老人档案已关联陪诊订单，无法删除");
        }

        auditLogWriter.record(
                currentUser.userId(),
                currentUser.role().name(),
                "ELDER_PROFILE_DELETE",
                "ELDER_PROFILE",
                String.valueOf(elderId),
                "name=" + existing.getName()
        );
    }

    private void requireFamilyRole(AuthUser user) {
        if (user == null || user.role() != UserRole.FAMILY) {
            throw new BizException(ErrorCode.FORBIDDEN, "仅家属账号可执行此操作");
        }
    }

    private ElderProfileEntity requireExists(Long elderId) {
        if (elderId == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "老人档案 ID 不能为空");
        }
        ElderProfileEntity entity = elderProfileMapper.selectById(elderId);
        if (entity == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "老人照护档案不存在");
        }
        return entity;
    }

    private ElderProfileEntity requireFamilyOwner(AuthUser currentUser, Long elderId) {
        requireFamilyRole(currentUser);
        ElderProfileEntity entity = requireExists(elderId);
        if (!Objects.equals(entity.getFamilyUserId(), currentUser.userId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权操作他人老人档案");
        }
        return entity;
    }

    private String trimToNull(String text) {
        if (text == null) {
            return null;
        }
        String trimmed = text.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private ElderProfileResponse toResponse(ElderProfileEntity entity) {
        return new ElderProfileResponse(
                entity.getId(),
                entity.getFamilyUserId(),
                entity.getName(),
                entity.getAge(),
                entity.getPhone(),
                entity.getPhoneMasked(),
                entity.getEmergencyContactName(),
                entity.getEmergencyContactPhone(),
                entity.getCareTags(),
                entity.getMobilityNote(),
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }
}
