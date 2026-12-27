package com.silverescort.ops.dto;

import java.time.LocalDateTime;

public class PatrolOrderCandidate {

    private Long orderId;
    private String orderNo;
    private String hospitalName;
    private LocalDateTime appointmentTime;
    private String orderStatus;
    private LocalDateTime lastActivityAt;
    private Long unreturnedCount;

    public Long getOrderId() {
        return orderId;
    }

    public void setOrderId(Long orderId) {
        this.orderId = orderId;
    }

    public String getOrderNo() {
        return orderNo;
    }

    public void setOrderNo(String orderNo) {
        this.orderNo = orderNo;
    }

    public String getHospitalName() {
        return hospitalName;
    }

    public void setHospitalName(String hospitalName) {
        this.hospitalName = hospitalName;
    }

    public LocalDateTime getAppointmentTime() {
        return appointmentTime;
    }

    public void setAppointmentTime(LocalDateTime appointmentTime) {
        this.appointmentTime = appointmentTime;
    }

    public String getOrderStatus() {
        return orderStatus;
    }

    public void setOrderStatus(String orderStatus) {
        this.orderStatus = orderStatus;
    }

    public LocalDateTime getLastActivityAt() {
        return lastActivityAt;
    }

    public void setLastActivityAt(LocalDateTime lastActivityAt) {
        this.lastActivityAt = lastActivityAt;
    }

    public Long getUnreturnedCount() {
        return unreturnedCount;
    }

    public void setUnreturnedCount(Long unreturnedCount) {
        this.unreturnedCount = unreturnedCount;
    }
}
