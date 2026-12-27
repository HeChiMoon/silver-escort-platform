package com.silverescort.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.silverescort.domain.enums.CustodyChainAction;

import java.time.LocalDateTime;

@TableName("custody_chain_logs")
public class CustodyChainLogEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long orderId;
    private Long itemId;
    private Integer seqNo;
    private CustodyChainAction action;
    private Long actorUserId;
    @TableField("photo_sha256")
    private String photoSha256;
    private String payloadSummary;
    private String prevHash;
    private String currentHash;
    private Long recordedAtMs;
    private LocalDateTime createdAt;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Long getOrderId() {
        return orderId;
    }

    public void setOrderId(Long orderId) {
        this.orderId = orderId;
    }

    public Long getItemId() {
        return itemId;
    }

    public void setItemId(Long itemId) {
        this.itemId = itemId;
    }

    public Integer getSeqNo() {
        return seqNo;
    }

    public void setSeqNo(Integer seqNo) {
        this.seqNo = seqNo;
    }

    public CustodyChainAction getAction() {
        return action;
    }

    public void setAction(CustodyChainAction action) {
        this.action = action;
    }

    public Long getActorUserId() {
        return actorUserId;
    }

    public void setActorUserId(Long actorUserId) {
        this.actorUserId = actorUserId;
    }

    public String getPhotoSha256() {
        return photoSha256;
    }

    public void setPhotoSha256(String photoSha256) {
        this.photoSha256 = photoSha256;
    }

    public String getPayloadSummary() {
        return payloadSummary;
    }

    public void setPayloadSummary(String payloadSummary) {
        this.payloadSummary = payloadSummary;
    }

    public String getPrevHash() {
        return prevHash;
    }

    public void setPrevHash(String prevHash) {
        this.prevHash = prevHash;
    }

    public String getCurrentHash() {
        return currentHash;
    }

    public void setCurrentHash(String currentHash) {
        this.currentHash = currentHash;
    }

    public Long getRecordedAtMs() {
        return recordedAtMs;
    }

    public void setRecordedAtMs(Long recordedAtMs) {
        this.recordedAtMs = recordedAtMs;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
