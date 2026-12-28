package com.silverescort.order;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.silverescort.auth.*;
import com.silverescort.common.*;
import com.silverescort.custody.CustodyChainService;
import com.silverescort.domain.entity.*;
import com.silverescort.domain.enums.*;
import com.silverescort.domain.mapper.*;
import com.silverescort.ops.FileStorageService;
import com.silverescort.order.dto.*;
import com.silverescort.spi.*;
import java.time.LocalDateTime;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderMessageService {
    private final OrderAccessHelper access;
    private final OrderMessageMapper messages;
    private final OrderDisputeEvidenceMapper evidence;
    private final FileStorageService files;
    private final AuditLogWriter audit;
    private final OrderProgressEventPublisher events;
    public OrderMessageService(OrderAccessHelper access, OrderMessageMapper messages, OrderDisputeEvidenceMapper evidence,
                               FileStorageService files, AuditLogWriter audit, OrderProgressEventPublisher events) {
        this.access = access;
        this.messages = messages;
        this.evidence = evidence;
        this.files = files;
        this.audit = audit;
        this.events = events;
    }
    public record MessagePage(Long orderId, long latestMessageId, List<OrderMessageEntity> messages) {}
    public MessagePage messages(Long orderId, long afterId, AuthUser user) {
        access.requireOrderAccessible(orderId, user);
        if (afterId < 0) throw new BizException(ErrorCode.BAD_REQUEST);
        var rows = messages.selectList(new LambdaQueryWrapper<OrderMessageEntity>().eq(OrderMessageEntity::getOrderId, orderId)
                .gt(OrderMessageEntity::getId, afterId).orderByAsc(OrderMessageEntity::getId));
        return new MessagePage(orderId, rows.isEmpty() ? afterId : rows.getLast().getId(), rows);
    }
    private OrderStatus writableStatus(Long orderId, AuthUser user) {
        var order = access.requireOrderAccessible(orderId, user);
        if (user.role() == UserRole.ADMIN) throw new BizException(ErrorCode.FORBIDDEN);
        return order.getStatus();
    }
    @Transactional
    public OrderMessageEntity post(Long orderId, OrderMessageRequest request, AuthUser user) {
        if (!EnumSet.of(OrderStatus.ACCEPTED, OrderStatus.ARRIVED, OrderStatus.IN_SERVICE, OrderStatus.DISPUTED)
                .contains(writableStatus(orderId, user))) throw new BizException(ErrorCode.INVALID_STATE_TRANSITION);
        var row = new OrderMessageEntity();
        row.setOrderId(orderId);
        row.setSenderUserId(user.userId());
        row.setSenderRole(user.role());
        row.setMessageType(request.messageType());
        row.setContent(request.content().strip());
        row.setCreatedAt(LocalDateTime.now());
        messages.insert(row);
        audit.record(user.userId(), user.role().name(), "ORDER_MESSAGE", "ESCORT_ORDER", orderId.toString(), "messageId=" + row.getId());
        events.publish(orderId, "ORDER_MESSAGE", row);
        return row;
    }
    public List<OrderDisputeEvidenceEntity> evidence(Long orderId, AuthUser user) {
        access.requireOrderAccessible(orderId, user);
        return evidence.selectList(new LambdaQueryWrapper<OrderDisputeEvidenceEntity>().eq(OrderDisputeEvidenceEntity::getOrderId, orderId)
                .orderByAsc(OrderDisputeEvidenceEntity::getId));
    }
    @Transactional
    public OrderDisputeEvidenceEntity addEvidence(Long orderId, DisputeEvidenceUpload request, AuthUser user) {
        if (writableStatus(orderId, user) != OrderStatus.DISPUTED) throw new BizException(ErrorCode.INVALID_STATE_TRANSITION);
        String prefix = "/api/v1/files/";
        String rawUrl = request == null || request.photoUrl() == null ? null : request.photoUrl().trim();
        if (rawUrl == null || !rawUrl.startsWith(prefix)) throw new BizException(ErrorCode.BAD_REQUEST, "举证照片地址必须为平台文件接口路径");
        String fileName = rawUrl.substring(prefix.length());
        if (fileName.isBlank() || fileName.contains("/") || fileName.contains("\\") || fileName.contains("..")) {
            throw new BizException(ErrorCode.BAD_REQUEST, "举证照片文件名不合法");
        }
        files.assertFileAccessible(fileName, user);
        var row = new OrderDisputeEvidenceEntity();
        row.setOrderId(orderId);
        row.setUploaderRole(user.role());
        row.setUploaderUserId(user.userId());
        row.setPhotoUrl(prefix + fileName);
        row.setPhotoSha256(CustodyChainService.normalizeAndValidatePhotoSha256(request.photoSha256()));
        row.setCaption(request.caption());
        row.setCreatedAt(LocalDateTime.now());
        evidence.insert(row);
        audit.record(user.userId(), user.role().name(), "DISPUTE_EVIDENCE_ADDED", "ESCORT_ORDER", orderId.toString(), "evidenceId=" + row.getId());
        return row;
    }
}
