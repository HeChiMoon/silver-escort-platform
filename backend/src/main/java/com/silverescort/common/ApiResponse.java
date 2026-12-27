package com.silverescort.common;

public record ApiResponse<T>(
        int code,
        String message,
        T data,
        String traceId,
        long timestamp
) {

    public static ApiResponse<Void> ok() {
        return new ApiResponse<>(ErrorCode.SUCCESS.getCode(), ErrorCode.SUCCESS.getDefaultMessage(), null, TraceIdFilter.currentTraceId(), System.currentTimeMillis());
    }

    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(ErrorCode.SUCCESS.getCode(), ErrorCode.SUCCESS.getDefaultMessage(), data, TraceIdFilter.currentTraceId(), System.currentTimeMillis());
    }

    public static <T> ApiResponse<T> ok(String message, T data) {
        return new ApiResponse<>(ErrorCode.SUCCESS.getCode(), message, data, TraceIdFilter.currentTraceId(), System.currentTimeMillis());
    }

    public static <T> ApiResponse<T> error(ErrorCode errorCode) {
        return new ApiResponse<>(errorCode.getCode(), errorCode.getDefaultMessage(), null, TraceIdFilter.currentTraceId(), System.currentTimeMillis());
    }

    public static <T> ApiResponse<T> error(ErrorCode errorCode, String message) {
        String resolved = (message == null || message.isBlank()) ? errorCode.getDefaultMessage() : message;
        return new ApiResponse<>(errorCode.getCode(), resolved, null, TraceIdFilter.currentTraceId(), System.currentTimeMillis());
    }

    public static <T> ApiResponse<T> error(int code, String message) {
        return new ApiResponse<>(code, message, null, TraceIdFilter.currentTraceId(), System.currentTimeMillis());
    }
}
