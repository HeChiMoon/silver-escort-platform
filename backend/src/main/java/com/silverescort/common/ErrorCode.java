package com.silverescort.common;

import org.springframework.http.HttpStatus;

public enum ErrorCode {

    SUCCESS(0, HttpStatus.OK, "OK"),
    BAD_REQUEST(40000, HttpStatus.BAD_REQUEST, "请求参数错误"),
    UNAUTHORIZED(40100, HttpStatus.UNAUTHORIZED, "未登录或令牌已失效"),
    ACCOUNT_DISABLED(40101, HttpStatus.UNAUTHORIZED, "账号已被停用"),
    INVALID_CREDENTIALS(40102, HttpStatus.UNAUTHORIZED, "用户名或密码错误"),
    RESOURCE_TICKET_INVALID(40103, HttpStatus.UNAUTHORIZED, "资源访问凭证无效、已过期或与目标不匹配"),
    TOO_MANY_REQUESTS(42900, HttpStatus.TOO_MANY_REQUESTS, "请求过于频繁，请稍后重试"),
    CUSTODY_CODE_LOCKED(42901, HttpStatus.TOO_MANY_REQUESTS, "核销码连续错误次数过多，已临时锁定，请稍后重试"),
    FORBIDDEN(40300, HttpStatus.FORBIDDEN, "无权执行此操作"),
    ADMIN_REGISTER_FORBIDDEN(40301, HttpStatus.FORBIDDEN, "禁止自助注册管理员账号"),
    ESCORT_NOT_APPROVED(40302, HttpStatus.FORBIDDEN, "陪诊员资质未通过审核"),
    ESCORT_BLACKLISTED(40303, HttpStatus.FORBIDDEN, "陪诊员已被列入黑名单"),
    NOT_FOUND(40400, HttpStatus.NOT_FOUND, "资源不存在"),
    CONFLICT(40900, HttpStatus.CONFLICT, "数据状态冲突"),
    USERNAME_EXISTS(40901, HttpStatus.CONFLICT, "用户名已存在"),
    ORDER_ALREADY_TAKEN(40902, HttpStatus.CONFLICT, "订单已被其他陪诊员抢单或状态已变更"),
    INVALID_STATE_TRANSITION(40903, HttpStatus.CONFLICT, "非法的状态流转"),
    UNRETURNED_CUSTODY_ITEMS(40904, HttpStatus.CONFLICT, "存在未归还的重要医疗物件，无法完成订单"),
    IDEMPOTENCY_CONFLICT(40905, HttpStatus.CONFLICT, "幂等键冲突或请求正在处理中"),
    CODE_INVALID_OR_EXPIRED(40906, HttpStatus.CONFLICT, "核销码无效或已过期"),
    CHAIN_VERIFICATION_FAILED(40907, HttpStatus.CONFLICT, "存证链完整性校验失败"),
    PAYLOAD_TOO_LARGE(41300, HttpStatus.PAYLOAD_TOO_LARGE, "上传文件超出大小限制"),
    INTERNAL_ERROR(50000, HttpStatus.INTERNAL_SERVER_ERROR, "系统内部异常"),
    EXTERNAL_SERVICE_ERROR(50200, HttpStatus.BAD_GATEWAY, "外部服务调用失败");

    private final int code;
    private final HttpStatus httpStatus;
    private final String defaultMessage;

    ErrorCode(int code, HttpStatus httpStatus, String defaultMessage) {
        this.code = code;
        this.httpStatus = httpStatus;
        this.defaultMessage = defaultMessage;
    }

    public int getCode() {
        return code;
    }

    public HttpStatus getHttpStatus() {
        return httpStatus;
    }

    public String getDefaultMessage() {
        return defaultMessage;
    }
}
