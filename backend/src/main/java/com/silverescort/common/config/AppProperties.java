package com.silverescort.common.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app")
public class AppProperties {

    private final Redis redis = new Redis();
    public Redis getRedis() { return redis; }

    public static class Redis {
        private boolean enabled = true;
        public boolean getEnabled() { return enabled; }
        public void setEnabled(boolean value) { enabled = value; }
        private boolean fallbackToMemory = true;
        public boolean getFallbackToMemory() { return fallbackToMemory; }
        public void setFallbackToMemory(boolean value) { fallbackToMemory = value; }
    }

    private final Ticket ticket = new Ticket();
    public Ticket getTicket() { return ticket; }

    public static class Ticket {
        private int streamTtlSeconds = 30;
        public int getStreamTtlSeconds() { return streamTtlSeconds; }
        public void setStreamTtlSeconds(int value) { streamTtlSeconds = value; }
        private int fileTtlSeconds = 60;
        public int getFileTtlSeconds() { return fileTtlSeconds; }
        public void setFileTtlSeconds(int value) { fileTtlSeconds = value; }
        private int pdfTtlSeconds = 60;
        public int getPdfTtlSeconds() { return pdfTtlSeconds; }
        public void setPdfTtlSeconds(int value) { pdfTtlSeconds = value; }
    }

    private final RateLimit rateLimit = new RateLimit();
    public RateLimit getRateLimit() { return rateLimit; }

    public static class RateLimit {
        private int loginMaxFailures = 10;
        public int getLoginMaxFailures() { return loginMaxFailures; }
        public void setLoginMaxFailures(int value) { loginMaxFailures = value; }
        private int loginWindowSeconds = 300;
        public int getLoginWindowSeconds() { return loginWindowSeconds; }
        public void setLoginWindowSeconds(int value) { loginWindowSeconds = value; }
        private int loginLockSeconds = 600;
        public int getLoginLockSeconds() { return loginLockSeconds; }
        public void setLoginLockSeconds(int value) { loginLockSeconds = value; }
        private int orderCreateMaxPerMinute = 10;
        public int getOrderCreateMaxPerMinute() { return orderCreateMaxPerMinute; }
        public void setOrderCreateMaxPerMinute(int value) { orderCreateMaxPerMinute = value; }
        private int custodyCodeMaxFailures = 5;
        public int getCustodyCodeMaxFailures() { return custodyCodeMaxFailures; }
        public void setCustodyCodeMaxFailures(int value) { custodyCodeMaxFailures = value; }
        private int custodyCodeWindowSeconds = 300;
        public int getCustodyCodeWindowSeconds() { return custodyCodeWindowSeconds; }
        public void setCustodyCodeWindowSeconds(int value) { custodyCodeWindowSeconds = value; }
        private int custodyCodeLockSeconds = 600;
        public int getCustodyCodeLockSeconds() { return custodyCodeLockSeconds; }
        public void setCustodyCodeLockSeconds(int value) { custodyCodeLockSeconds = value; }
    }

    private final Pdf pdf = new Pdf();
    public Pdf getPdf() { return pdf; }

    public static class Pdf {
        private String fontPath = "";
        public String getFontPath() { return fontPath; }
        public void setFontPath(String value) { fontPath = value; }
    }

    private Jwt jwt = new Jwt();
    private Upload upload = new Upload();
    private Wechat wechat = new Wechat();
    private Patrol patrol = new Patrol();

    public Jwt getJwt() {
        return jwt;
    }

    public void setJwt(Jwt jwt) {
        this.jwt = jwt;
    }

    public Upload getUpload() {
        return upload;
    }

    public void setUpload(Upload upload) {
        this.upload = upload;
    }

    public Wechat getWechat() {
        return wechat;
    }

    public void setWechat(Wechat wechat) {
        this.wechat = wechat;
    }

    public Patrol getPatrol() {
        return patrol;
    }

    public void setPatrol(Patrol patrol) {
        this.patrol = patrol;
    }

    public static class Jwt {
        private String secret;
        private long expirationSeconds = 86400;
        private String issuer = "silver-escort-platform";

        public String getSecret() {
            return secret;
        }

        public void setSecret(String secret) {
            this.secret = secret;
        }

        public long getExpirationSeconds() {
            return expirationSeconds;
        }

        public void setExpirationSeconds(long expirationSeconds) {
            this.expirationSeconds = expirationSeconds;
        }

        public String getIssuer() {
            return issuer;
        }

        public void setIssuer(String issuer) {
            this.issuer = issuer;
        }
    }

    public static class Upload {
        private String dir = "./uploads";
        private long maxBytes = 5242880L;

        public String getDir() {
            return dir;
        }

        public void setDir(String dir) {
            this.dir = dir;
        }

        public long getMaxBytes() {
            return maxBytes;
        }

        public void setMaxBytes(long maxBytes) {
            this.maxBytes = maxBytes;
        }
    }

    public static class Wechat {
        private String appid = "";
        private String appsecret = "";
        private boolean mockEnabled = true;
        private String code2sessionUrl = "https://api.weixin.qq.com/sns/jscode2session";

        public String getAppid() {
            return appid;
        }

        public void setAppid(String appid) {
            this.appid = appid;
        }

        public String getAppsecret() {
            return appsecret;
        }

        public void setAppsecret(String appsecret) {
            this.appsecret = appsecret;
        }

        public boolean isMockEnabled() {
            return mockEnabled;
        }

        public void setMockEnabled(boolean mockEnabled) {
            this.mockEnabled = mockEnabled;
        }

        public String getCode2sessionUrl() {
            return code2sessionUrl;
        }

        public void setCode2sessionUrl(String code2sessionUrl) {
            this.code2sessionUrl = code2sessionUrl;
        }
    }

    public static class Patrol {
        private boolean enabled = true;
        private long fixedDelayMs = 60000L;
        private int lateArrivalMinutes = 15;
        private int milestoneStagnantMinutes = 90;
        private int unreturnedCustodyHours = 4;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public long getFixedDelayMs() {
            return fixedDelayMs;
        }

        public void setFixedDelayMs(long fixedDelayMs) {
            this.fixedDelayMs = fixedDelayMs;
        }

        public int getLateArrivalMinutes() {
            return lateArrivalMinutes;
        }

        public void setLateArrivalMinutes(int lateArrivalMinutes) {
            this.lateArrivalMinutes = lateArrivalMinutes;
        }

        public int getMilestoneStagnantMinutes() {
            return milestoneStagnantMinutes;
        }

        public void setMilestoneStagnantMinutes(int milestoneStagnantMinutes) {
            this.milestoneStagnantMinutes = milestoneStagnantMinutes;
        }

        public int getUnreturnedCustodyHours() {
            return unreturnedCustodyHours;
        }

        public void setUnreturnedCustodyHours(int unreturnedCustodyHours) {
            this.unreturnedCustodyHours = unreturnedCustodyHours;
        }
    }
}
