package com.silverescort.custody;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.silverescort.common.BizException;
import com.silverescort.common.ErrorCode;
import com.silverescort.common.HashUtils;
import com.silverescort.custody.dto.CustodyChainLogResponse;
import com.silverescort.custody.dto.CustodyChainVerifyResponse;
import com.silverescort.custody.mapper.CustodyAtomicMapper;
import com.silverescort.domain.entity.CustodyChainLogEntity;
import com.silverescort.domain.entity.CustodyItemEntity;
import com.silverescort.domain.enums.CustodyChainAction;
import com.silverescort.domain.enums.CustodyItemStatus;
import com.silverescort.domain.mapper.CustodyChainLogMapper;
import com.silverescort.domain.mapper.CustodyItemMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
public class CustodyChainService {

    public static final String GENESIS_HASH = "0".repeat(64);
    private static final int MAX_SUMMARY_LENGTH = 1000;
    private static final Pattern SHA256_HEX_PATTERN = Pattern.compile("^[0-9a-fA-F]{64}$");

    private final CustodyAtomicMapper custodyAtomicMapper;
    private final CustodyChainLogMapper custodyChainLogMapper;
    private final CustodyItemMapper custodyItemMapper;

    public CustodyChainService(
            CustodyAtomicMapper custodyAtomicMapper,
            CustodyChainLogMapper custodyChainLogMapper,
            CustodyItemMapper custodyItemMapper
    ) {
        this.custodyAtomicMapper = custodyAtomicMapper;
        this.custodyChainLogMapper = custodyChainLogMapper;
        this.custodyItemMapper = custodyItemMapper;
    }

    public static String normalizeAndValidatePhotoSha256(String photoSha256) {
        if (photoSha256 == null) {
            return null;
        }
        String trimmed = photoSha256.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (!SHA256_HEX_PATTERN.matcher(trimmed).matches()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "照片 SHA-256 摘要格式不合法，必须为 64 位十六进制字符串");
        }
        return trimmed.toLowerCase(Locale.ROOT);
    }

    @Transactional
    public CustodyChainLogEntity appendBlock(
            Long orderId,
            Long itemId,
            CustodyChainAction action,
            Long actorUserId,
            String photoSha256,
            String payloadSummary
    ) {
        if (orderId == null || itemId == null || action == null || actorUserId == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "存证区块核心字段不能为空");
        }
        String safePhotoSha256 = normalizeAndValidatePhotoSha256(photoSha256);

        Long lockedOrderId = custodyAtomicMapper.lockOrderForCustodyChain(orderId);
        if (lockedOrderId == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "订单不存在");
        }

        CustodyChainLogEntity prev = custodyAtomicMapper.findLatestChainLog(orderId);
        int seqNo = prev == null ? 1 : prev.getSeqNo() + 1;
        String prevHash = prev == null ? GENESIS_HASH : prev.getCurrentHash();
        if (prevHash == null || prevHash.isBlank()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "存证链前序哈希不能为空");
        }
        long recordedAtMs = System.currentTimeMillis();
        String safeSummary = truncateByCodePoints(payloadSummary == null ? "" : payloadSummary, MAX_SUMMARY_LENGTH);
        String currentHash = computeBlockHash(
                orderId,
                itemId,
                seqNo,
                action,
                actorUserId,
                safePhotoSha256,
                safeSummary,
                prevHash,
                recordedAtMs
        );

        CustodyChainLogEntity block = new CustodyChainLogEntity();
        block.setOrderId(orderId);
        block.setItemId(itemId);
        block.setSeqNo(seqNo);
        block.setAction(action);
        block.setActorUserId(actorUserId);
        block.setPhotoSha256(safePhotoSha256);
        block.setPayloadSummary(safeSummary);
        block.setPrevHash(prevHash);
        block.setCurrentHash(currentHash);
        block.setRecordedAtMs(recordedAtMs);
        block.setCreatedAt(LocalDateTime.now());
        custodyChainLogMapper.insert(block);
        return block;
    }

    public List<CustodyChainLogResponse> listChain(Long orderId) {
        return loadOrderedBlocks(orderId).stream()
                .map(CustodyChainLogResponse::from)
                .toList();
    }

    public CustodyChainVerifyResponse verifyChain(Long orderId) {
        List<CustodyChainLogEntity> blocks = loadOrderedBlocks(orderId);
        List<CustodyChainLogResponse> blockResponses = blocks.stream()
                .map(CustodyChainLogResponse::from)
                .toList();
        List<CustodyItemEntity> items = loadOrderedItems(orderId);

        if (blocks.isEmpty() && !items.isEmpty()) {
            return new CustodyChainVerifyResponse(
                    orderId,
                    false,
                    0,
                    1,
                    "存证链缺失：存在托管物件但无存证区块",
                    blockResponses
            );
        }

        for (int i = 0; i < blocks.size(); i++) {
            CustodyChainLogEntity block = blocks.get(i);
            int expectedSeqNo = i + 1;
            if (!Objects.equals(block.getSeqNo(), expectedSeqNo)) {
                return new CustodyChainVerifyResponse(
                        orderId,
                        false,
                        blocks.size(),
                        expectedSeqNo,
                        "存证链序号异常：期望 seqNo=" + expectedSeqNo + "，实际 seqNo=" + block.getSeqNo(),
                        blockResponses
                );
            }

            String expectedPrevHash = i == 0 ? GENESIS_HASH : blocks.get(i - 1).getCurrentHash();
            if (!Objects.equals(block.getPrevHash(), expectedPrevHash)) {
                return new CustodyChainVerifyResponse(
                        orderId,
                        false,
                        blocks.size(),
                        expectedSeqNo,
                        "存证链前序哈希不匹配：seqNo=" + expectedSeqNo,
                        blockResponses
                );
            }

            if (block.getAction() == null
                    || block.getOrderId() == null
                    || block.getItemId() == null
                    || block.getActorUserId() == null
                    || block.getRecordedAtMs() == null) {
                return new CustodyChainVerifyResponse(
                        orderId,
                        false,
                        blocks.size(),
                        expectedSeqNo,
                        "存证链区块核心字段缺失：seqNo=" + expectedSeqNo,
                        blockResponses
                );
            }

            String rawPhotoSha256 = block.getPhotoSha256();
            if (rawPhotoSha256 != null
                    && (!SHA256_HEX_PATTERN.matcher(rawPhotoSha256).matches()
                            || !rawPhotoSha256.equals(rawPhotoSha256.toLowerCase(Locale.ROOT)))) {
                return new CustodyChainVerifyResponse(
                        orderId,
                        false,
                        blocks.size(),
                        expectedSeqNo,
                        "存证链区块照片摘要格式异常：seqNo=" + expectedSeqNo,
                        blockResponses
                );
            }

            String expectedHash = computeBlockHash(
                    block.getOrderId(),
                    block.getItemId(),
                    block.getSeqNo(),
                    block.getAction(),
                    block.getActorUserId(),
                    rawPhotoSha256,
                    block.getPayloadSummary(),
                    block.getPrevHash(),
                    block.getRecordedAtMs()
            );
            if (!Objects.equals(expectedHash, block.getCurrentHash())) {
                return new CustodyChainVerifyResponse(
                        orderId,
                        false,
                        blocks.size(),
                        expectedSeqNo,
                        "存证链区块哈希校验失败，内容可能已被篡改：seqNo=" + expectedSeqNo,
                        blockResponses
                );
            }
        }

        Set<Long> existingItemIds = items.stream()
                .map(CustodyItemEntity::getId)
                .collect(Collectors.toSet());

        Map<Long, Set<CustodyChainAction>> actionsByItemId = new HashMap<>();
        for (CustodyChainLogEntity block : blocks) {
            if (!existingItemIds.contains(block.getItemId())) {
                return new CustodyChainVerifyResponse(
                        orderId,
                        false,
                        blocks.size(),
                        block.getSeqNo(),
                        "存证链存在缺失或孤立托管物件记录: itemId=" + block.getItemId(),
                        blockResponses
                );
            }
            actionsByItemId
                    .computeIfAbsent(block.getItemId(), key -> EnumSet.noneOf(CustodyChainAction.class))
                    .add(block.getAction());
        }

        for (CustodyItemEntity item : items) {
            Set<CustodyChainAction> itemActions = actionsByItemId.getOrDefault(
                    item.getId(),
                    EnumSet.noneOf(CustodyChainAction.class)
            );
            if (!itemActions.contains(CustodyChainAction.CREATED)) {
                return new CustodyChainVerifyResponse(
                        orderId,
                        false,
                        blocks.size(),
                        blocks.size() + 1,
                        "存证链缺失物件登记区块: itemId=" + item.getId(),
                        blockResponses
                );
            }
            CustodyItemStatus status = item.getStatus();
            if ((status == CustodyItemStatus.IN_CUSTODY || status == CustodyItemStatus.RETURNED)
                    && !itemActions.contains(CustodyChainAction.HANDOVER_CONFIRMED)) {
                return new CustodyChainVerifyResponse(
                        orderId,
                        false,
                        blocks.size(),
                        blocks.size() + 1,
                        "存证链缺失交接确认区块: itemId=" + item.getId(),
                        blockResponses
                );
            }
            if ((status == CustodyItemStatus.RETURNED
                    || (item.getReturnCode() != null && !item.getReturnCode().isBlank()))
                    && !itemActions.contains(CustodyChainAction.RETURN_CODE_ISSUED)) {
                return new CustodyChainVerifyResponse(
                        orderId,
                        false,
                        blocks.size(),
                        blocks.size() + 1,
                        "存证链缺失归还核销码签发区块: itemId=" + item.getId(),
                        blockResponses
                );
            }
            if (status == CustodyItemStatus.RETURNED
                    && !itemActions.contains(CustodyChainAction.RETURN_CONFIRMED)) {
                return new CustodyChainVerifyResponse(
                        orderId,
                        false,
                        blocks.size(),
                        blocks.size() + 1,
                        "存证链缺失归还确认区块: itemId=" + item.getId(),
                        blockResponses
                );
            }
        }

        return new CustodyChainVerifyResponse(
                orderId,
                true,
                blocks.size(),
                null,
                "OK",
                blockResponses
        );
    }

    public String computeBlockHash(
            Long orderId,
            Long itemId,
            Integer seqNo,
            CustodyChainAction action,
            Long actorUserId,
            String photoSha256,
            String payloadSummary,
            String prevHash,
            Long recordedAtMs
    ) {
        if (orderId == null
                || itemId == null
                || seqNo == null
                || action == null
                || actorUserId == null
                || prevHash == null
                || recordedAtMs == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "存证区块哈希计算参数不能为空");
        }
        String safePhotoSha256 = normalizeAndValidatePhotoSha256(photoSha256);
        String canonical = encodeField(String.valueOf(orderId))
                + encodeField(String.valueOf(itemId))
                + encodeField(String.valueOf(seqNo))
                + encodeField(action.name())
                + encodeField(String.valueOf(actorUserId))
                + encodeField(nullToEmpty(safePhotoSha256))
                + encodeField(nullToEmpty(payloadSummary))
                + encodeField(nullToEmpty(prevHash))
                + encodeField(String.valueOf(recordedAtMs));
        return HashUtils.sha256Hex(canonical);
    }

    private List<CustodyChainLogEntity> loadOrderedBlocks(Long orderId) {
        return custodyChainLogMapper.selectList(
                new LambdaQueryWrapper<CustodyChainLogEntity>()
                        .eq(CustodyChainLogEntity::getOrderId, orderId)
                        .orderByAsc(CustodyChainLogEntity::getSeqNo)
                        .orderByAsc(CustodyChainLogEntity::getId)
        );
    }

    private List<CustodyItemEntity> loadOrderedItems(Long orderId) {
        return custodyItemMapper.selectList(
                new LambdaQueryWrapper<CustodyItemEntity>()
                        .eq(CustodyItemEntity::getOrderId, orderId)
                        .orderByAsc(CustodyItemEntity::getId)
        );
    }

    private String encodeField(String value) {
        String safe = value == null ? "" : value;
        return safe.length() + ":" + safe + "|";
    }

    private String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private String truncateByCodePoints(String value, int maxLen) {
        if (value == null || value.isEmpty()) {
            return "";
        }
        int len = value.length();
        if (len <= maxLen) {
            return value;
        }
        int cut = maxLen;
        if (Character.isHighSurrogate(value.charAt(cut - 1))) {
            cut--;
        }
        return value.substring(0, cut);
    }
}
