package com.silverescort.auth;

import com.silverescort.auth.dto.*;
import com.silverescort.common.*;
import com.silverescort.common.config.AppProperties;
import com.silverescort.domain.enums.ResourceTicketType;
import com.silverescort.ops.FileStorageService;
import com.silverescort.security.EphemeralStore;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import org.springframework.stereotype.Service;

@Service
public class ResourceTicketService {
    private final OrderAccessHelper orders;
    private final FileStorageService files;
    private final EphemeralStore store;
    private final AppProperties.Ticket ttl;
    private final SecureRandom random = new SecureRandom();
    public ResourceTicketService(OrderAccessHelper orders, FileStorageService files, EphemeralStore store, AppProperties props) {
        this.orders = orders;
        this.files = files;
        this.store = store;
        ttl = props.getTicket();
    }
    public ResourceTicketResponse issue(ResourceTicketRequest request, AuthUser user) {
        String id = request.resourceId();
        ResourceTicketType type = request.resourceType();
        if (type == ResourceTicketType.FILE) files.assertFileAccessible(id, user);
        else {
            try { orders.requireOrderAccessible(Long.valueOf(id), user); }
            catch (NumberFormatException invalid) { throw new BizException(ErrorCode.BAD_REQUEST); }
        }
        long seconds = switch (type) {
            case FILE -> ttl.getFileTtlSeconds();
            case ORDER_STREAM -> ttl.getStreamTtlSeconds();
            case EVIDENCE_PDF -> ttl.getPdfTtlSeconds();
        };
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String ticket = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        store.set("ticket:" + type + ":" + id + ":" + ticket, user.userId().toString(), Duration.ofSeconds(seconds));
        return new ResourceTicketResponse(ticket, type, id, seconds);
    }
    Long redeem(ResourceTicketType type, String id, String ticket) {
        if (!ticket.matches("[a-zA-Z0-9_-]{43}")) return null;
        String key = "ticket:" + type + ":" + id + ":" + ticket;
        String userId = type == ResourceTicketType.ORDER_STREAM ? store.getAndDelete(key) : store.get(key);
        return userId == null ? null : Long.valueOf(userId);
    }
}
