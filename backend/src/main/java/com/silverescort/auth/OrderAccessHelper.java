package com.silverescort.auth;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.silverescort.common.BizException;
import com.silverescort.common.ErrorCode;
import com.silverescort.domain.entity.EscortOrderEntity;
import com.silverescort.domain.entity.EscortProfileEntity;
import com.silverescort.domain.enums.EscortAuditStatus;
import com.silverescort.domain.enums.UserRole;
import com.silverescort.domain.mapper.EscortOrderMapper;
import com.silverescort.domain.mapper.EscortProfileMapper;
import org.springframework.stereotype.Component;

import java.util.Objects;

@Component
public class OrderAccessHelper {

    private final EscortOrderMapper escortOrderMapper;
    private final EscortProfileMapper escortProfileMapper;

    public OrderAccessHelper(
            EscortOrderMapper escortOrderMapper,
            EscortProfileMapper escortProfileMapper
    ) {
        this.escortOrderMapper = escortOrderMapper;
        this.escortProfileMapper = escortProfileMapper;
    }

    public void requireAdmin(AuthUser user) {
        if (user == null || user.role() != UserRole.ADMIN) {
            throw new BizException(ErrorCode.FORBIDDEN, "仅管理员可执行此操作");
        }
    }

    public EscortProfileEntity requireApprovedEscort(AuthUser user) {
        if (user == null || user.role() != UserRole.ESCORT) {
            throw new BizException(ErrorCode.FORBIDDEN, "仅陪诊员可执行此操作");
        }
        EscortProfileEntity profile = escortProfileMapper.selectOne(
                new LambdaQueryWrapper<EscortProfileEntity>()
                        .eq(EscortProfileEntity::getUserId, user.userId())
        );
        if (profile == null) {
            throw new BizException(ErrorCode.ESCORT_NOT_APPROVED, "请先完善并提交陪诊员资质认证");
        }
        if (profile.getAuditStatus() == EscortAuditStatus.BLACKLISTED) {
            throw new BizException(ErrorCode.ESCORT_BLACKLISTED, "陪诊员已被列入黑名单，禁止操作");
        }
        if (profile.getAuditStatus() != EscortAuditStatus.APPROVED) {
            throw new BizException(ErrorCode.ESCORT_NOT_APPROVED, "陪诊员资质尚未通过审核");
        }
        return profile;
    }

    public EscortOrderEntity requireOrderExists(Long orderId) {
        if (orderId == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "订单 ID 不能为空");
        }
        EscortOrderEntity order = escortOrderMapper.selectById(orderId);
        if (order == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "订单不存在");
        }
        return order;
    }

    public EscortOrderEntity requireOrderFamilyOwner(Long orderId, AuthUser user) {
        if (user == null || user.role() != UserRole.FAMILY) {
            throw new BizException(ErrorCode.FORBIDDEN, "仅下单家属可执行此操作");
        }
        EscortOrderEntity order = requireOrderExists(orderId);
        if (!Objects.equals(order.getFamilyUserId(), user.userId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权访问他人订单");
        }
        return order;
    }

    public EscortOrderEntity requireOrderAssignedEscort(Long orderId, AuthUser user) {
        requireApprovedEscort(user);
        EscortOrderEntity order = requireOrderExists(orderId);
        if (!Objects.equals(order.getEscortUserId(), user.userId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "您不是该订单的承接陪诊员");
        }
        return order;
    }

    public EscortOrderEntity requireOrderAccessible(Long orderId, AuthUser user) {
        if (user == null) {
            throw new BizException(ErrorCode.UNAUTHORIZED);
        }
        EscortOrderEntity order = requireOrderExists(orderId);
        if (user.role() == UserRole.ADMIN) {
            return order;
        }
        if (user.role() == UserRole.FAMILY) {
            if (!Objects.equals(order.getFamilyUserId(), user.userId())) {
                throw new BizException(ErrorCode.FORBIDDEN, "无权访问他人订单");
            }
            return order;
        }
        if (user.role() == UserRole.ESCORT) {
            requireApprovedEscort(user);
            if (!Objects.equals(order.getEscortUserId(), user.userId())) {
                throw new BizException(ErrorCode.FORBIDDEN, "无权访问非本人承接的订单");
            }
            return order;
        }
        throw new BizException(ErrorCode.FORBIDDEN);
    }
}
