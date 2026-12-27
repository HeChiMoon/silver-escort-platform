package com.silverescort.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.silverescort.domain.enums.CustodyItemStatus;
import com.silverescort.domain.enums.CustodyItemType;

import java.time.LocalDateTime;

@TableName("custody_items")
public class CustodyItemEntity {

    @TableId(type = IdType.AUTO)
    private Long id;
    private Long orderId;
    private CustodyItemType itemType;
    private String itemName;
    private String description;
    private CustodyItemStatus status;
    private String handoverCode;
    private LocalDateTime handoverCodeExpiresAt;
    private String handoverPhotoUrl;
    @TableField("handover_photo_sha256")
    private String handoverPhotoSha256;
    private LocalDateTime handoverConfirmedAt;
    private Long handoverConfirmedBy;
    private String returnCode;
    private LocalDateTime returnCodeExpiresAt;
    private String returnPhotoUrl;
    @TableField("return_photo_sha256")
    private String returnPhotoSha256;
    private LocalDateTime returnConfirmedAt;
    private Long returnConfirmedBy;
    @Version
    private Integer version;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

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

    public CustodyItemType getItemType() {
        return itemType;
    }

    public void setItemType(CustodyItemType itemType) {
        this.itemType = itemType;
    }

    public String getItemName() {
        return itemName;
    }

    public void setItemName(String itemName) {
        this.itemName = itemName;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public CustodyItemStatus getStatus() {
        return status;
    }

    public void setStatus(CustodyItemStatus status) {
        this.status = status;
    }

    public String getHandoverCode() {
        return handoverCode;
    }

    public void setHandoverCode(String handoverCode) {
        this.handoverCode = handoverCode;
    }

    public LocalDateTime getHandoverCodeExpiresAt() {
        return handoverCodeExpiresAt;
    }

    public void setHandoverCodeExpiresAt(LocalDateTime handoverCodeExpiresAt) {
        this.handoverCodeExpiresAt = handoverCodeExpiresAt;
    }

    public String getHandoverPhotoUrl() {
        return handoverPhotoUrl;
    }

    public void setHandoverPhotoUrl(String handoverPhotoUrl) {
        this.handoverPhotoUrl = handoverPhotoUrl;
    }

    public String getHandoverPhotoSha256() {
        return handoverPhotoSha256;
    }

    public void setHandoverPhotoSha256(String handoverPhotoSha256) {
        this.handoverPhotoSha256 = handoverPhotoSha256;
    }

    public LocalDateTime getHandoverConfirmedAt() {
        return handoverConfirmedAt;
    }

    public void setHandoverConfirmedAt(LocalDateTime handoverConfirmedAt) {
        this.handoverConfirmedAt = handoverConfirmedAt;
    }

    public Long getHandoverConfirmedBy() {
        return handoverConfirmedBy;
    }

    public void setHandoverConfirmedBy(Long handoverConfirmedBy) {
        this.handoverConfirmedBy = handoverConfirmedBy;
    }

    public String getReturnCode() {
        return returnCode;
    }

    public void setReturnCode(String returnCode) {
        this.returnCode = returnCode;
    }

    public LocalDateTime getReturnCodeExpiresAt() {
        return returnCodeExpiresAt;
    }

    public void setReturnCodeExpiresAt(LocalDateTime returnCodeExpiresAt) {
        this.returnCodeExpiresAt = returnCodeExpiresAt;
    }

    public String getReturnPhotoUrl() {
        return returnPhotoUrl;
    }

    public void setReturnPhotoUrl(String returnPhotoUrl) {
        this.returnPhotoUrl = returnPhotoUrl;
    }

    public String getReturnPhotoSha256() {
        return returnPhotoSha256;
    }

    public void setReturnPhotoSha256(String returnPhotoSha256) {
        this.returnPhotoSha256 = returnPhotoSha256;
    }

    public LocalDateTime getReturnConfirmedAt() {
        return returnConfirmedAt;
    }

    public void setReturnConfirmedAt(LocalDateTime returnConfirmedAt) {
        this.returnConfirmedAt = returnConfirmedAt;
    }

    public Long getReturnConfirmedBy() {
        return returnConfirmedBy;
    }

    public void setReturnConfirmedBy(Long returnConfirmedBy) {
        this.returnConfirmedBy = returnConfirmedBy;
    }

    public Integer getVersion() {
        return version;
    }

    public void setVersion(Integer version) {
        this.version = version;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public LocalDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(LocalDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
