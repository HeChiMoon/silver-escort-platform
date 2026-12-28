package com.silverescort.order;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.silverescort.auth.AuthUser;
import com.silverescort.common.*;
import com.silverescort.common.config.AppProperties;
import com.silverescort.custody.CustodyChainService;
import com.silverescort.domain.entity.*;
import com.silverescort.domain.enums.ExtraChargeStatus;
import com.silverescort.domain.mapper.*;
import com.silverescort.spi.AuditLogWriter;
import java.io.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import org.apache.fontbox.ttf.TrueTypeCollection;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class EvidencePdfService {
    private final OrderService orders;
    private final CustodyChainService chains;
    private final CustodyItemMapper items;
    private final OrderExtraChargeMapper charges;
    private final AppProperties properties;
    private final AuditLogWriter audit;
    public EvidencePdfService(OrderService orders, CustodyChainService chains, CustodyItemMapper items,
                              OrderExtraChargeMapper charges, AppProperties properties, AuditLogWriter audit) {
        this.orders = orders;
        this.chains = chains;
        this.items = items;
        this.charges = charges;
        this.properties = properties;
        this.audit = audit;
    }
    public record Report(String orderNo, byte[] bytes) {}
    @Transactional
    public Report export(Long id, AuthUser user) throws IOException {
        var order = orders.getOrderDetail(id, user);
        var chain = chains.verifyChain(id);
        List<String> lines = new ArrayList<>();
        lines.add("银发陪诊 | 履约与存证报告 / Evidence Report");
        lines.add("本报告仅记录陪诊服务，不作为临床诊断或处方依据。");
        lines.add("生成时间 / Generated: " + ZonedDateTime.now(ZoneId.of("Asia/Shanghai")));
        lines.add("01  订单 / Order: " + order.orderNo());
        lines.add(order.hospitalName() + " / " + order.hospitalCampus() + " / " + order.departmentName());
        lines.add("老人电话: " + order.elderPhoneMasked() + "  紧急联系: " + MaskingUtils.maskPhone(order.emergencyContactPhone()));
        lines.add("02  费用 / base + extra = totalAmount");
        lines.add(order.baseAmount() + " + " + order.extraAmount() + " = " + order.totalAmount());
        charges.selectList(new LambdaQueryWrapper<OrderExtraChargeEntity>().eq(OrderExtraChargeEntity::getOrderId, id)
                .eq(OrderExtraChargeEntity::getStatus, ExtraChargeStatus.APPROVED).orderByAsc(OrderExtraChargeEntity::getId))
                .forEach(row -> lines.add("附加费用: " + row.getAmount() + " / " + row.getReason()));
        lines.add("03  履约时间线 / Milestones");
        order.milestones().forEach(row -> {
            lines.add(row.occurredAt() + "  " + row.milestoneType());
            lines.add("photoSha256: " + row.photoSha256());
        });
        lines.add("04  物件交接 / Custody items");
        items.selectList(new LambdaQueryWrapper<CustodyItemEntity>().eq(CustodyItemEntity::getOrderId, id).orderByAsc(CustodyItemEntity::getId))
                .forEach(row -> lines.add(row.getId() + " | " + row.getItemName() + " | " + row.getItemType() + " | " + row.getStatus()));
        lines.add("05  存证链 / SHA-256: " + (chain.valid() ? "VALID" : "BROKEN"));
        lines.add("brokenSeqNo: " + chain.brokenSeqNo() + "  reason: " + chain.reason());
        chain.blocks().forEach(row -> {
            lines.add("seqNo: " + row.seqNo() + "  action: " + row.action() + "  recordedAtMs: " + row.recordedAtMs());
            lines.add("prevHash: " + row.prevHash());
            lines.add("currentHash: " + row.currentHash());
        });
        byte[] bytes = render(lines);
        audit.record(user.userId(), user.role().name(), "EVIDENCE_PDF_EXPORTED", "ESCORT_ORDER", id.toString(), "orderNo=" + order.orderNo());
        return new Report(order.orderNo(), bytes);
    }
    private byte[] render(List<String> lines) throws IOException {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            List<TrueTypeCollection> collections = new ArrayList<>();
            try {
                PDFont font = font(document, collections);
                List<String> wrapped = new ArrayList<>();
                for (String line : lines) {
                    StringBuilder buffer = new StringBuilder();
                    float width = 0;
                    for (int code : line.codePoints().toArray()) {
                        String glyph = Character.isISOControl(code) ? " " : Character.toString(code);
                        float advance;
                        try { advance = font.getStringWidth(glyph) / 100; }
                        catch (IllegalArgumentException missing) { glyph = "?"; advance = font.getStringWidth(glyph) / 100; }
                        if (width + advance > 500) { wrapped.add(buffer.toString()); buffer.setLength(0); width = 0; }
                        buffer.append(glyph);
                        width += advance;
                    }
                    wrapped.add(buffer.toString());
                }
                for (int first = 0; first < wrapped.size(); first += 43) {
                    PDPage page = new PDPage(PDRectangle.A4);
                    document.addPage(page);
                    try (PDPageContentStream text = new PDPageContentStream(document, page)) {
                        text.beginText();
                        text.setFont(font, 10);
                        text.setLeading(17);
                        text.newLineAtOffset(46, 790);
                        for (String line : wrapped.subList(first, Math.min(first + 43, wrapped.size()))) {
                            text.showText(line);
                            text.newLine();
                        }
                        text.endText();
                    }
                }
                document.save(out);
                return out.toByteArray();
            } finally { for (var collection : collections) collection.close(); }
        }
    }
    private PDFont font(PDDocument document, List<TrueTypeCollection> collections) throws IOException {
        List<Path> paths = new ArrayList<>();
        String configured = properties.getPdf().getFontPath();
        if (configured != null && !configured.isBlank()) paths.add(Path.of(configured));
        String windows = System.getenv("WINDIR");
        if (windows != null) for (String name : List.of("simhei.ttf", "msyh.ttc", "simsun.ttc")) paths.add(Path.of(windows, "Fonts", name));
        paths.add(Path.of("/usr/share/fonts/opentype/noto/NotoSansCJK-Regular.ttc"));
        paths.add(Path.of("/usr/share/fonts/truetype/wqy/wqy-zenhei.ttc"));
        for (Path path : paths) {
            if (!Files.isRegularFile(path)) continue;
            try {
                if (!path.toString().toLowerCase(Locale.ROOT).endsWith(".ttc")) return PDType0Font.load(document, path.toFile());
                var collection = new TrueTypeCollection(path.toFile());
                collections.add(collection);
                PDType0Font[] selected = {null};
                collection.processAllFonts(face -> { if (selected[0] == null) selected[0] = PDType0Font.load(document, face, true); });
                if (selected[0] != null) return selected[0];
            } catch (IOException | IllegalArgumentException unsupported) {
                org.slf4j.LoggerFactory.getLogger(getClass()).warn("Skipping unsupported report font");
            }
        }
        return new PDType1Font(Standard14Fonts.FontName.HELVETICA);
    }
}
