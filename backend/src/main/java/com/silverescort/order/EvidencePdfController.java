package com.silverescort.order;

import com.silverescort.auth.SecurityUtils;
import java.io.IOException;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
public class EvidencePdfController {
    private final EvidencePdfService reports;
    public EvidencePdfController(EvidencePdfService reports) { this.reports = reports; }
    @GetMapping("/api/v1/orders/{orderId}/evidence-report.pdf")
    public ResponseEntity<byte[]> download(@PathVariable Long orderId) throws IOException {
        var report = reports.export(orderId, SecurityUtils.currentUser());
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("escort-evidence-" + report.orderNo() + ".pdf").build().toString())
                .header("X-Content-Type-Options", "nosniff").header(HttpHeaders.CACHE_CONTROL, "private, no-store").body(report.bytes());
    }
}
