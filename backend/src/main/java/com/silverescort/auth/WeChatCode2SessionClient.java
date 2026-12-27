package com.silverescort.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.silverescort.common.BizException;
import com.silverescort.common.ErrorCode;
import com.silverescort.common.HashUtils;
import com.silverescort.common.config.AppProperties;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.IOException;

@Component
public class WeChatCode2SessionClient {

    private final AppProperties appProperties;
    private final ObjectMapper objectMapper;
    private final RestClient restClient;

    public WeChatCode2SessionClient(AppProperties appProperties, ObjectMapper objectMapper) {
        this.appProperties = appProperties;
        this.objectMapper = objectMapper;
        this.restClient = RestClient.builder().build();
    }

    public WeChatSession code2Session(String code) {
        if (code == null || code.isBlank()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "微信登录凭证 code 不能为空");
        }
        String normalizedCode = code.trim();
        AppProperties.Wechat wechat = appProperties.getWechat();
        boolean hasCredentials = wechat != null
                && wechat.getAppid() != null && !wechat.getAppid().isBlank()
                && wechat.getAppsecret() != null && !wechat.getAppsecret().isBlank();

        if (hasCredentials) {
            return callWeChatApi(wechat, normalizedCode);
        }
        if (wechat != null && wechat.isMockEnabled()) {
            String mockOpenid = "wx_mock_" + HashUtils.sha256Hex(normalizedCode).substring(0, 24);
            return new WeChatSession(mockOpenid, "mock_session_key", null, true);
        }
        throw new BizException(ErrorCode.EXTERNAL_SERVICE_ERROR, "未配置微信小程序 AppID/AppSecret 且已关闭模拟模式");
    }

    private WeChatSession callWeChatApi(AppProperties.Wechat wechat, String code) {
        String uri = UriComponentsBuilder.fromUriString(wechat.getCode2sessionUrl())
                .queryParam("appid", wechat.getAppid().trim())
                .queryParam("secret", wechat.getAppsecret().trim())
                .queryParam("js_code", code)
                .queryParam("grant_type", "authorization_code")
                .build()
                .toUriString();
        try {
            String rawBody = restClient.get()
                    .uri(uri)
                    .retrieve()
                    .body(String.class);
            if (rawBody == null || rawBody.isBlank()) {
                throw new BizException(ErrorCode.EXTERNAL_SERVICE_ERROR, "微信登录接口返回为空");
            }
            JsonNode root = objectMapper.readTree(rawBody);
            int errcode = root.path("errcode").asInt(0);
            if (errcode != 0) {
                String errmsg = root.path("errmsg").asText("unknown");
                throw new BizException(ErrorCode.EXTERNAL_SERVICE_ERROR, "微信 code2Session 失败: " + errcode + " " + errmsg);
            }
            String openid = root.path("openid").asText("");
            if (openid.isBlank()) {
                throw new BizException(ErrorCode.EXTERNAL_SERVICE_ERROR, "微信 code2Session 未返回 openid");
            }
            String sessionKey = root.path("session_key").asText("");
            String unionid = root.hasNonNull("unionid") ? root.get("unionid").asText() : null;
            return new WeChatSession(openid, sessionKey, unionid, false);
        } catch (RestClientException | IOException ex) {
            throw new BizException(ErrorCode.EXTERNAL_SERVICE_ERROR, "调用微信 code2Session 异常", ex);
        }
    }

    public record WeChatSession(
            String openid,
            String sessionKey,
            String unionid,
            boolean mocked
    ) {
    }
}
