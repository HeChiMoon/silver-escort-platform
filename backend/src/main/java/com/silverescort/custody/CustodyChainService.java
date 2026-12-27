package com.silverescort.custody;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.silverescort.common.BizException;
import com.silverescort.common.ErrorCode;
import com.silverescort.common.HashUtils;
import com.silverescort.custody.dto.CustodyChainLogResponse;
import com.silverescort.custody.dto.CustodyChainVerifyResponse;
import com.silverescort.custody.mapper.CustodyAtomicMapper;
import com.silverescort.domain.entity.CustodyChainLogEntity;
import com.silverescort.domain.enums.CustodyChainAction;
import com.silverescort.domain.mapper.CustodyChainLogMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

@Service
public class CustodyChainService {

    public static final String GENESIS_HASH = "0".repeat(64);
    private static final int MAX_SUMMARY_LENGTH = 1000;

    private final CustodyAtomicMapper custodyAtomicMapper;
    private final CustodyChainLogMapper custodyChainLogMapper;

    public CustodyChainService(
            CustodyAtomicMapper custodyAtomicMapper,
            CustodyChainLogMapper custodyChainLogMapper
    ) {
        this.custodyAtomicMapper = custodyAtomicMapper;
        this.custodyChainLogMapper = custodyChainLogMapper;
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
        Long lockedOrderId = custodyAtomicMapper.lockOrderForCustodyChain(orderId);
        if (lockedOrderId == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "订单不存在");
        }

        CustodyChainLogEntity prev = custodyAtomicMapper.findLatestChainLog(orderId);
        int seqNo = prev == null ? 1 : prev.getSeqNo() + 1;
        String prevHash = prev == null ? GENESIS_HASH : prev.getCurrentHash();
        long recordedAtMs = System.currentTimeMillis();
        String safePhotoSha256 = trimToNull(photoSha256);
        String safeSummary = truncate(payloadSummary == null ? "" : payloadSummary, MAX_SUMMARY_LENGTH);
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

            if (block.getAction() == null) {
                return new CustodyChainVerifyResponse(
                        orderId,
                        false,
                        blocks.size(),
                        expectedSeqNo,
                        "存证链区块动作缺失：seqNo=" + expectedSeqNo,
                        blockResponses
                );
            }

            String expectedHash = computeBlockHash(
                    block.getOrderId(),
                    block.getItemId(),
                    block.getSeqNo(),
                    block.getAction(),
                    block.getActorUserId(),
                    block.getPhotoSha256(),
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
        String canonical = orderId
                + "|" + itemId
                + "|" + seqNo
                + "|" + action.name()
                + "|" + actorUserId
                + "|" + nullToEmpty(photoSha256)
                + "|" + nullToEmpty(payloadSummary)
                + "|" + prevHash
                + "|" + recordedAtMs;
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

    private String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private String truncate(String value, int maxLen) {
        if (value.length() <= maxLen) {
            return value;
        }
        return value.substring(0, maxLen);
    }
}
