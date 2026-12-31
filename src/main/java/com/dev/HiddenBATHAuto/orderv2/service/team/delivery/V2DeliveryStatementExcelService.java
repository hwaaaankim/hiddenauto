package com.dev.HiddenBATHAuto.orderv2.service.team.delivery;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.openxml4j.opc.OPCPackage;
import org.apache.poi.openxml4j.opc.PackagePartName;
import org.apache.poi.openxml4j.opc.PackageRelationship;
import org.apache.poi.openxml4j.opc.PackagingURIHelper;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.ss.usermodel.PageMargin;
import org.apache.poi.ss.usermodel.PrintSetup;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import com.dev.HiddenBATHAuto.orderv2.dto.delivery.DeliveryStatementExcelRequest;
import com.dev.HiddenBATHAuto.orderv2.model.auth.Company;
import com.dev.HiddenBATHAuto.orderv2.model.auth.Member;
import com.dev.HiddenBATHAuto.orderv2.model.task.Order;
import com.dev.HiddenBATHAuto.orderv2.model.task.OrderItem;
import com.dev.HiddenBATHAuto.orderv2.model.task.Task;
import com.dev.HiddenBATHAuto.orderv2.repository.order.V2OrderRepository;
import com.dev.HiddenBATHAuto.orderv2.service.order.V2DeliveryMethodAssignmentPolicy;
import com.dev.HiddenBATHAuto.orderv2.service.order.V2OrderTransferAmounts;
import com.dev.HiddenBATHAuto.orderv2.utils.DeliveryAddressNormalizationUtil;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.RequiredArgsConstructor;

@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "hiddenauto.order-v2.enabled", havingValue = "true")
@org.springframework.context.annotation.Conditional(com.dev.HiddenBATHAuto.orderv2.V2DevDatabase.class)
@Service
@RequiredArgsConstructor
public class V2DeliveryStatementExcelService {
    private final com.dev.HiddenBATHAuto.orderv2.V2ProductionText productionText;

    private static final String TYPE_SITE = "SITE";
    private static final String TYPE_PARCEL = "PARCEL";

    private static final String DELIVERY_METHOD_SITE = "현장배송";
    private static final String DELIVERY_METHOD_FREIGHT = "화물";
    private static final String DELIVERY_METHOD_VISIT = "방문";
    private static final String DELIVERY_METHOD_PARCEL = "택배";

    private static final String SITE_TEMPLATE_PATH = "excel/delivery-statement/site_statement_template.xlsx";
    private static final String PARCEL_TEMPLATE_PATH = "excel/delivery-statement/parcel_statement_template.xlsx";

    private static final String SITE_SHEET_NAME = "현장명세서";
    private static final String PARCEL_SHEET_NAME = "택배명세서";

    private static final DateTimeFormatter YMD = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private final V2OrderRepository orderRepository;
    private final V2OrderTransferAmounts transferAmounts;
    private final ObjectMapper objectMapper;

    /**
     * 선택된 오더를 명세서 구분별 배송수단으로 필터링한 뒤 업체/실제 배송지/배송수단/배송일 기준으로 묶어 ZIP으로 내려줍니다.
     *
     * - 현장명세서: deliveryMethod.methodName 이 방문, 현장배송 또는 화물인 오더만 출력
     * - 택배명세서: deliveryMethod.methodName 이 택배인 오더만 출력
     * - 같은 묶음 안의 선택 주문들은 하나의 엑셀 파일에 품목 여러 줄로 출력
     * - 선택하지 않은 주문은 출력하지 않음
     */
    @Transactional(transactionManager="v2Tx", readOnly = true)
    public byte[] buildZip(DeliveryStatementExcelRequest request, Member loginMember) throws IOException {
        if (request == null) {
            throw new IllegalArgumentException("잘못된 요청입니다.(요청 데이터 누락)");
        }

        String statementType = normalizeStatementType(request.getStatementType());
        List<Long> orderedOrderIds = normalizeOrderIds(request.getOrderIds());

        if (orderedOrderIds.isEmpty()) {
            throw new IllegalArgumentException("명세서로 출력할 주문을 하나 이상 선택해 주세요.");
        }

        List<Order> orders = loadOrdersInRequestOrder(orderedOrderIds);

        if (orders.isEmpty()) {
            throw new IllegalArgumentException("출력 가능한 주문을 찾지 못했습니다.");
        }

        List<Order> filteredOrders = filterOrdersByStatementType(orders, statementType);

        if (filteredOrders.isEmpty()) {
            if (TYPE_SITE.equals(statementType)) {
                throw new IllegalArgumentException("현장명세서는 배송수단이 방문, 현장배송 또는 화물인 주문만 출력할 수 있습니다.");
            }

            throw new IllegalArgumentException("택배명세서는 배송수단이 택배인 주문만 출력할 수 있습니다.");
        }

        Map<Long,Integer> packing = TYPE_PARCEL.equals(statementType) ? transferAmounts.statementPacking(filteredOrders) : Map.of();
        List<StatementTaskGroup> taskGroups = groupSelectedOrdersByStatementCriteria(filteredOrders, packing);

        if (taskGroups.isEmpty()) {
            throw new IllegalArgumentException("출력 가능한 주문 묶음을 찾지 못했습니다.");
        }

        return buildZipWorkbookFiles(statementType, taskGroups, loginMember);
    }

    public String normalizeStatementType(String statementType) {
        String normalized = statementType == null ? "" : statementType.trim().toUpperCase();

        if (TYPE_SITE.equals(normalized) || TYPE_PARCEL.equals(normalized)) {
            return normalized;
        }

        throw new IllegalArgumentException("명세서 구분이 올바르지 않습니다.(SITE/PARCEL)");
    }

    private List<Long> normalizeOrderIds(List<Long> orderIds) {
        if (orderIds == null || orderIds.isEmpty()) {
            return List.of();
        }

        return orderIds.stream()
                .filter(Objects::nonNull)
                .filter(id -> id > 0)
                .collect(Collectors.toCollection(LinkedHashSet::new))
                .stream()
                .toList();
    }

    private List<Order> loadOrdersInRequestOrder(List<Long> orderedOrderIds) {
        List<Order> loadedOrders = orderRepository.findAllForDeliveryStatementByIds(orderedOrderIds);
        productionText.load(loadedOrders);

        Map<Long, Order> orderMap = loadedOrders.stream()
                .filter(order -> order.getId() != null)
                .collect(Collectors.toMap(Order::getId, order -> order, (a, b) -> a, LinkedHashMap::new));

        List<Order> result = new ArrayList<>();

        for (Long orderId : orderedOrderIds) {
            Order order = orderMap.get(orderId);

            if (order != null) {
                result.add(order);
            }
        }

        return result;
    }

    private List<Order> filterOrdersByStatementType(List<Order> orders, String statementType) {
        if (orders == null || orders.isEmpty()) {
            return List.of();
        }

        return orders.stream()
                .filter(Objects::nonNull)
                .filter(order -> isAllowedDeliveryMethod(order, statementType))
                .toList();
    }

    private boolean isAllowedDeliveryMethod(Order order, String statementType) {
        String methodName = resolveDeliveryMethodName(order);

        if (TYPE_SITE.equals(statementType)) {
            return V2DeliveryMethodAssignmentPolicy.containsKeyword(methodName, DELIVERY_METHOD_SITE)
                    || V2DeliveryMethodAssignmentPolicy.containsKeyword(methodName, DELIVERY_METHOD_FREIGHT)
                    || V2DeliveryMethodAssignmentPolicy.containsKeyword(methodName, DELIVERY_METHOD_VISIT);
        }

        return V2DeliveryMethodAssignmentPolicy.containsKeyword(methodName, DELIVERY_METHOD_PARCEL);
    }

    /**
     * 출고팀 명세서 묶음 기준:
     * 동일 업체 + 동일 실제 배송지 + 동일 배송수단 + 동일 배송일.
     */
    private List<StatementTaskGroup> groupSelectedOrdersByStatementCriteria(List<Order> orders, Map<Long,Integer> packing) {
        LinkedHashMap<String, StatementTaskGroup> grouped = new LinkedHashMap<>();

        for (Order order : orders) {
            if (order == null || order.getId() == null) {
                continue;
            }

            String key = buildStatementGroupKey(order);
            StatementTaskGroup group = grouped.computeIfAbsent(
                    key,
                    ignored -> new StatementTaskGroup(order.getTask())
            );
            group.addOrder(order);
            Integer cost = packing.get(order.getId());
            if (cost == null) group.packingNeedsReview = true;
            else group.packingCost += cost;
        }

        return grouped.values().stream()
                .filter(group -> !group.orders().isEmpty())
                .toList();
    }

    private String buildStatementGroupKey(Order order) {
        Company company = safeCompany(order);
        String companyKey;

        if (company != null && company.getId() != null) {
            companyKey = "COMPANY:" + company.getId();
        } else if (company != null && StringUtils.hasText(company.getCompanyName())) {
            companyKey = "COMPANY-NAME:" + normalizeGroupingText(company.getCompanyName());
        } else {
            companyKey = "MISSING-COMPANY-ORDER:" + order.getId();
        }

        String addressKey = buildStatementAddressKey(order);
        if (!StringUtils.hasText(addressKey)) {
            addressKey = "MISSING-ADDRESS-ORDER:" + order.getId();
        }

        String methodKey = V2DeliveryMethodAssignmentPolicy.normalize(resolveDeliveryMethodName(order));
        if (!StringUtils.hasText(methodKey)) {
            methodKey = "MISSING-METHOD-ORDER:" + order.getId();
        }

        LocalDate deliveryDate = resolveDeliveryDate(order);
        String dateKey = deliveryDate != null
                ? deliveryDate.toString()
                : "MISSING-DATE-ORDER:" + order.getId();

        return companyKey + "|" + addressKey + "|" + methodKey + "|" + dateKey;
    }

    private String buildStatementAddressKey(Order order) {
        if (order == null) {
            return "";
        }

        boolean useSiteAddress = DeliveryAddressNormalizationUtil.hasAnyMeaningfulAddressText(
                order.getSiteDoName(),
                order.getSiteSiName(),
                order.getSiteGuName(),
                order.getSiteRoadAddress(),
                order.getSiteDetailAddress()
        );

        if (useSiteAddress) {
            return DeliveryAddressNormalizationUtil.build(
                    order.getSiteZipCode(),
                    order.getSiteDoName(),
                    order.getSiteSiName(),
                    order.getSiteGuName(),
                    order.getSiteRoadAddress(),
                    order.getSiteDetailAddress()
            ).key();
        }

        return DeliveryAddressNormalizationUtil.build(
                order.getZipCode(),
                order.getDoName(),
                order.getSiName(),
                order.getGuName(),
                order.getRoadAddress(),
                order.getDetailAddress()
        ).key();
    }

    private String normalizeGroupingText(String value) {
        return Normalizer.normalize(text(value), Normalizer.Form.NFKC)
                .toLowerCase(java.util.Locale.ROOT)
                .replaceAll("\\s+", "")
                .trim();
    }

    private byte[] buildZipWorkbookFiles(String statementType, List<StatementTaskGroup> taskGroups, Member loginMember)
            throws IOException {
        try (ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
             ZipOutputStream zipOutputStream = new ZipOutputStream(outputStream, StandardCharsets.UTF_8)) {

            String prefix = TYPE_SITE.equals(statementType) ? "현장명세서" : "택배명세서";
            int index = 1;

            for (StatementTaskGroup taskGroup : taskGroups) {
                byte[] workbookBytes = TYPE_SITE.equals(statementType)
                        ? buildSingleSiteStatementWorkbook(taskGroup, loginMember)
                        : buildSingleParcelStatementWorkbook(taskGroup, index);

                String entryName = buildEntryFilename(prefix, index, taskGroup.representative());
                zipOutputStream.putNextEntry(new ZipEntry(entryName));
                zipOutputStream.write(workbookBytes);
                zipOutputStream.closeEntry();

                index++;
            }

            zipOutputStream.finish();
            return outputStream.toByteArray();
        }
    }

    private String buildEntryFilename(String prefix, int index, Order representative) {
        String companyName = sanitizeFilenameToken(resolveCompanyName(representative));
        String receiverName = sanitizeFilenameToken(resolveReceiverName(representative));

        List<String> tokens = new ArrayList<>();
        tokens.add(prefix);
        tokens.add(String.format("%03d", index));

        if (StringUtils.hasText(companyName)) {
            tokens.add(companyName);
        }

        if (StringUtils.hasText(receiverName)) {
            tokens.add(receiverName);
        }

        return String.join("_", tokens) + ".xlsx";
    }

    private String sanitizeFilenameToken(String value) {
        String text = text(value);

        if (!StringUtils.hasText(text)) {
            return "";
        }

        return text.replaceAll("[\\\\/:*?\"<>|]", "")
                .replaceAll("\\s+", "")
                .trim();
    }

    private byte[] buildSingleSiteStatementWorkbook(StatementTaskGroup taskGroup, Member loginMember) throws IOException {
        try (InputStream inputStream = new ClassPathResource(SITE_TEMPLATE_PATH).getInputStream();
             XSSFWorkbook workbook = new XSSFWorkbook(inputStream);
             ByteArrayOutputStream outputStream = new ByteArrayOutputStream()) {

            XSSFSheet sheet = keepOnlySheet(workbook, SITE_SHEET_NAME);
            clearAllFormulaCells(sheet);
            clearSiteTemplateDynamicCells(sheet);
            fillSiteSheet(sheet, taskGroup, loginMember);

            workbook.setPrintArea(workbook.getSheetIndex(sheet), 0, 11, 0, 12);
            removeFormulaAndCalculationArtifacts(workbook);
            sheet.setForceFormulaRecalculation(false);
            workbook.write(outputStream);
            return outputStream.toByteArray();
        }
    }

    private byte[] buildSingleParcelStatementWorkbook(StatementTaskGroup taskGroup, int sequence) throws IOException {
        try (InputStream inputStream = new ClassPathResource(PARCEL_TEMPLATE_PATH).getInputStream();
             XSSFWorkbook workbook = new XSSFWorkbook(inputStream);
             ByteArrayOutputStream outputStream = new ByteArrayOutputStream()) {

            XSSFSheet sheet = keepOnlySheet(workbook, PARCEL_SHEET_NAME);
            clearAllFormulaCells(sheet);
            clearParcelTemplateDynamicCells(sheet);
            removeFormulaAndCalculationArtifacts(workbook);
            List<ParcelPage> pages = parcelPages(taskGroup.orders());
            fillParcelSheet(sheet,taskGroup,sequence,"");
            configureParcelPrint(sheet);
            renderParcelPages(sheet,pages);
            workbook.setActiveSheet(0);
            workbook.setSelectedTab(0);
            workbook.setForceFormulaRecalculation(true);
            workbook.write(outputStream);
            return outputStream.toByteArray();
        }
    }

    private XSSFSheet keepOnlySheet(XSSFWorkbook workbook, String sheetName) {
        XSSFSheet sheet = workbook.getSheet(sheetName);

        if (sheet == null) {
            if (workbook.getNumberOfSheets() == 0) {
                throw new IllegalArgumentException("엑셀 양식에 시트가 없습니다. sheetName=" + sheetName);
            }

            sheet = workbook.getSheetAt(0);
            workbook.setSheetName(workbook.getSheetIndex(sheet), sheetName);
        }

        for (int i = workbook.getNumberOfSheets() - 1; i >= 0; i--) {
            if (!sheetName.equals(workbook.getSheetName(i))) {
                workbook.removeSheetAt(i);
            }
        }

        return workbook.getSheet(sheetName);
    }

    private void clearAllFormulaCells(Sheet sheet) {
        if (sheet == null) {
            return;
        }

        for (Row row : sheet) {
            if (row == null) {
                continue;
            }

            for (Cell cell : row) {
                if (cell != null && cell.getCellType() == CellType.FORMULA) {
                    setCellText(sheet, cell.getRowIndex(), cell.getColumnIndex(), "");
                }
            }
        }
    }

    /**
     * 템플릿에 남아 있는 calcChain.xml, 외부참조, 계산 속성을 제거합니다.
     *
     * 셀 수식을 값으로 비운 뒤에도 /xl/calcChain.xml 이 남아 있으면 Excel에서
     * "제거된 레코드: /xl/calcChain.xml 부분의 수식" 복구 경고가 발생할 수 있습니다.
     * 명세서 양식은 수식이 필요 없으므로 출력 직전에 계산 관련 패키지 조각을 제거합니다.
     */
    private void removeFormulaAndCalculationArtifacts(XSSFWorkbook workbook) {
        if (workbook == null) {
            return;
        }

        try {
            if (workbook.getCTWorkbook() != null && workbook.getCTWorkbook().isSetCalcPr()) {
                workbook.getCTWorkbook().unsetCalcPr();
            }
        } catch (Exception ignore) {
            // POI/OOXML 버전에 따라 calcPr 접근이 실패하더라도 파일 생성은 계속 진행합니다.
        }

        try {
            if (workbook.getCTWorkbook() != null && workbook.getCTWorkbook().isSetExternalReferences()) {
                workbook.getCTWorkbook().unsetExternalReferences();
            }
        } catch (Exception ignore) {
            // 외부참조 제거 실패 시에도 아래 패키지 관계 제거를 계속 시도합니다.
        }

        try {
            List<String> relationshipIdsToRemove = new ArrayList<>();

            for (PackageRelationship relationship : workbook.getPackagePart().getRelationships()) {
                String type = relationship.getRelationshipType();

                if ("http://schemas.openxmlformats.org/officeDocument/2006/relationships/calcChain".equals(type)
                        || "http://schemas.openxmlformats.org/officeDocument/2006/relationships/externalLink".equals(type)) {
                    relationshipIdsToRemove.add(relationship.getId());
                }
            }

            for (String relationshipId : relationshipIdsToRemove) {
                workbook.getPackagePart().removeRelationship(relationshipId);
            }
        } catch (Exception ignore) {
            // 관계 제거 실패 시에도 part 제거를 계속 시도합니다.
        }

        try {
            OPCPackage opcPackage = workbook.getPackage();
            removePackagePartIfExists(opcPackage, "/xl/calcChain.xml");
            removePackagePartIfExists(opcPackage, "/xl/externalLinks/externalLink1.xml");
            removePackagePartIfExists(opcPackage, "/xl/externalLinks/_rels/externalLink1.xml.rels");
        } catch (Exception ignore) {
            // 템플릿에 해당 part가 없거나 POI 버전상 제거가 불가능하면 무시합니다.
        }
    }

    private void removePackagePartIfExists(OPCPackage opcPackage, String partName) {
        if (opcPackage == null || !StringUtils.hasText(partName)) {
            return;
        }

        try {
            PackagePartName packagePartName = PackagingURIHelper.createPartName(partName);

            if (opcPackage.containPart(packagePartName)) {
                opcPackage.removePart(packagePartName);
            }
        } catch (Exception ignore) {
            // 없는 part 또는 제거 실패는 출력 차단 사유가 아닙니다.
        }
    }

    private void clearSiteTemplateDynamicCells(Sheet sheet) {
        // 새 양식의 라벨/선/서식은 유지하고, 괄호로 표시된 입력 대상과 이전 출력값만 비웁니다.
        blankCells(sheet,
                "A1", "E1", "L1",
                "A3", "D3", "H3", "K3",
                "A4", "H4",
                "C7", "J7",
                "C8", "J8",
                "C9", "J9",
                "B12", "I12",
                "C13", "J13"
        );
    }

    private void clearParcelTemplateDynamicCells(Sheet sheet) {
        // 새 양식의 라벨/선/서식은 유지하고, 괄호로 표시된 입력 대상과 이전 출력값만 비웁니다.
        blankCells(sheet,
                "C1", "D1", "D3",
                "C5", "F5", "C6", "F6", "C7", "F7", "C8", "C9", "D10", "F10",
                "C13", "F13", "C14", "F14", "C15", "F15", "C16", "C17"
        );
    }

    private void blankCells(Sheet sheet, String... cellRefs) {
        if (cellRefs == null) {
            return;
        }

        for (String cellRef : cellRefs) {
            CellAddressParts address = parseCellAddress(cellRef);
            setCellText(sheet, address.rowIndex(), address.columnIndex(), "");
        }
    }

    /**
     * 현장명세서: 좌측 공급자용, 우측 공급받는자용에 동일한 하차지 정보를 채웁니다.
     */
    private void fillSiteSheet(Sheet sheet, StatementTaskGroup group, Member loginMember) {
        Order representative = group.representativeForHeader();

        String dateText = resolveDeliveryDate(representative).format(YMD);
        String companyName = resolveCompanyName(representative);
        String deliveryMethodName = resolveDeliveryMethodName(representative);
        String address = resolveDeliveryAddress(representative);
        String receiverName = resolveReceiverName(representative);
        String receiverPhone = resolveReceiverPhone(representative);
        String receiverContact = joinNonBlank(" / ", receiverName, receiverPhone);
        String itemText = buildSelectedItemText(group.orders());
        String note = resolveNoteText(representative);

        // 상단 운송수단 표시. NO/오더ID 성격의 칸은 계속 빈칸으로 둡니다.
        setCellText(sheet, 0, 0, "");
        setCellText(sheet, 0, 4, deliveryMethodName);
        setCellText(sheet, 0, 11, deliveryMethodName);

        // 공급자용(좌측)
        setCellText(sheet, 2, 0, dateText);              // A3 오늘날짜
        setCellText(sheet, 2, 3, "");                   // D3 NO/오더ID 제거
        setCellText(sheet, 3, 0, companyName);           // A4 거래처
        setCellText(sheet, 6, 2, address);               // C7 하차지 주소
        setCellText(sheet, 7, 2, receiverPhone);         // C8 하차지 연락처: 전화번호만
        setCellText(sheet, 8, 2, receiverContact);       // C9 배송자 이름 / 연락처: 주문자명 / 연락처
        setCellText(sheet, 11, 1, itemText);             // B12 출고목록
        setCellText(sheet, 12, 2, note);                 // C13 비고

        // 공급받는자용(우측)
        setCellText(sheet, 2, 7, dateText);              // H3 오늘날짜
        setCellText(sheet, 2, 10, "");                  // K3 NO/오더ID 제거
        setCellText(sheet, 3, 7, companyName);           // H4 거래처
        setCellText(sheet, 6, 9, address);               // J7 하차지 주소
        setCellText(sheet, 7, 9, receiverPhone);         // J8 하차지 연락처: 전화번호만
        setCellText(sheet, 8, 9, receiverContact);       // J9 배송자 이름 / 연락처: 주문자명 / 연락처
        setCellText(sheet, 11, 8, itemText);             // I12 출고목록
        setCellText(sheet, 12, 9, note);                 // J13 비고

        applySiteOutputStyles(sheet, itemText, address, receiverContact, note);
    }

    /**
     * 택배명세서: 한 파일 안에 보관용/출고용을 같은 값으로 채웁니다. 운송장번호는 비워 두고 파일 순번을 양쪽에 표시합니다.
     */
    private void fillParcelSheet(Sheet sheet, StatementTaskGroup group, int sequence, String itemText) {
        Order representative = group.representativeForHeader();

        String dateText = resolveDeliveryDate(representative).format(YMD);
        String deliveryMethodName = resolveDeliveryMethodName(representative);
        String packingText = ""; // Manual material entry only. Monetary settlement is independent.
        String receiverName = resolveReceiverName(representative);
        String receiverPhone = resolveReceiverPhone(representative);
        String address = resolveDeliveryAddress(representative);
        String companyName = resolveCompanyName(representative);

        // 가장 상단 날짜
        setCellText(sheet, 0, 2, dateText);             // C1 날짜

        for(int row:new int[]{3,11}){
            setCellText(sheet,row,1,Integer.toString(sequence));
            applyWrappedTextStyle(sheet,row,1,Integer.toString(sequence),18,true,8,39);
            getOrCreateCell(sheet,row,1).getCellStyle().setAlignment(HorizontalAlignment.CENTER);
        }
        // 보관용
        setCellText(sheet, 4, 2, dateText);             // C5 발송일
        setCellText(sheet, 4, 5, "");                  // F5 운송장번호 빈칸
        setCellText(sheet, 5, 2, deliveryMethodName);   // C6 운임구분
        setCellText(sheet, 5, 5, packingText);          // F6 포장
        setCellText(sheet, 6, 2, receiverName);         // C7 받는분
        setCellText(sheet, 6, 5, receiverPhone);        // F7 전화번호
        setCellText(sheet, 7, 2, address);              // C8 주소
        setCellText(sheet, 8, 2, itemText);             // C9 품명
        setCellText(sheet, 9, 3, companyName);          // D10 거래처
        String managers = group.orders().stream().map(Order::getTask).filter(java.util.Objects::nonNull)
                .map(Task::getManagedBy).filter(java.util.Objects::nonNull).map(m -> text(m.getName()))
                .filter(StringUtils::hasText).distinct().collect(java.util.stream.Collectors.joining(" / "));
        setCellText(sheet, 9, 5, managers);            // F10 보관용에만 발주 담당자

        // 출고용
        setCellText(sheet, 12, 2, dateText);            // C13 발송일
        setCellText(sheet, 12, 5, "");                 // F13 운송장번호 빈칸
        setCellText(sheet, 13, 2, deliveryMethodName);  // C14 운임구분
        setCellText(sheet, 13, 5, packingText);         // F14 포장
        setCellText(sheet, 14, 2, receiverName);        // C15 받는분
        setCellText(sheet, 14, 5, receiverPhone);       // F15 전화번호
        setCellText(sheet, 15, 2, address);             // C16 주소
        setCellText(sheet, 16, 2, itemText);            // C17 품명

        applyParcelOutputStyles(sheet, itemText, address);
        for(int i:new int[]{0,8}){
            setCellText(sheet,5+i,4,"포장재");
            for(int r:new int[]{4+i,5+i}){
                Cell cell=getOrCreateCell(sheet,r,5);
                CellStyle style=cloneCellStyle(sheet.getWorkbook(),cell);
                style.setDataFormat(sheet.getWorkbook().createDataFormat().getFormat("@"));
                style.setLocked(false);
                cell.setCellStyle(style);
            }
        }
    }

    private void applySiteOutputStyles(Sheet sheet, String itemText, String address, String receiverContact, String note) {
        prepareSiteSheetLayout(sheet);
        applyBorderToRange(sheet, 0, 0, 12, 5);          // 좌측 양식 A1:F13
        applyBorderToRange(sheet, 0, 7, 12, 11);         // 우측 양식 H1:L13

        applyWrappedTextStyle(sheet, 6, 2, address, 10, false, 44, 30.0f);          // C7 주소
        applyWrappedTextStyle(sheet, 6, 9, address, 10, false, 44, 30.0f);          // J7 주소
        applyWrappedTextStyle(sheet, 7, 2, receiverContact, 10, false, 28, 24.0f);  // C8 연락처
        applyWrappedTextStyle(sheet, 7, 9, receiverContact, 10, false, 28, 24.0f);  // J8 연락처
        applyWrappedTextStyle(sheet, 8, 2, receiverContact, 10, false, 28, 24.0f);  // C9 배송자 이름/연락처
        applyWrappedTextStyle(sheet, 8, 9, receiverContact, 10, false, 28, 24.0f);  // J9 배송자 이름/연락처
        applyWrappedTextStyle(sheet, 11, 1, itemText, 14, true, 44, 84.0f);         // B12 출고목록 좌측
        applyWrappedTextStyle(sheet, 11, 8, itemText, 14, true, 44, 84.0f);         // I12 출고목록 우측
        applyWrappedTextStyle(sheet, 12, 2, note, 10, false, 34, 24.0f);            // C13 비고
        applyWrappedTextStyle(sheet, 12, 9, note, 10, false, 34, 24.0f);            // J13 비고
    }

    private record ParcelPage(String left,String right,int points) {}
    private static final int PAGE_ROWS=14, MAX_LINES=10;

    // Conservative widths in half-em units. Never split a surrogate pair.
    private List<String> parcelLines(String value,int units){
        List<String> lines=new ArrayList<>();
        for(String line:value.split("\\R",-1)){
            StringBuilder buffer=new StringBuilder();
            int width=0;
            for(int i=0;i<line.length();){
                int cp=line.codePointAt(i);
                i+=Character.charCount(cp);
                int advance=cp==' '?6:cp>127||"WMwm@%".indexOf(cp)>=0?20:
                        cp>='A'&&cp<='Z'?15:12;
                if(width+advance>units*10 && width>0){
                    lines.add(buffer.toString());
                    buffer.setLength(0);
                    width=0;
                }
                buffer.appendCodePoint(cp);
                width+=advance;
            }
            lines.add(buffer.toString());
        }
        return lines;
    }

    // A part is normally one complete order. Only a single oversized line item
    // may continue on another page. Preserve order even when descriptions repeat.
    private List<ParcelPage> parcelPages(List<Order> orders){
        List<String> parts=new ArrayList<>();
        for(Order order:orders){
            String value=buildSelectedItemLine(order);
            if(!StringUtils.hasText(value))continue;
            List<String> wide=parcelLines(value,72);
            if(wide.size()<=MAX_LINES)parts.add(value);
            else for(int i=0;i<wide.size();i+=MAX_LINES)
                parts.add(String.join("\n",wide.subList(i,Math.min(i+MAX_LINES,wide.size()))));
        }
        if(parts.isEmpty())throw new IllegalArgumentException("택배명세서에 출력할 품목이 없습니다.");
        List<ParcelPage> pages=new ArrayList<>();
        for(int start=0;start<parts.size();){
            int best=0;
            ParcelPage chosen=null;
            // Select the longest prefix. Ties prefer larger type and a single column.
            for(int pt:new int[]{14,12,10}){
                int capacity=pt==14?7:pt==12?8:MAX_LINES;
                for(int columns=1;columns<=2;columns++){
                    List<String> left=new ArrayList<>(),right=new ArrayList<>();
                    int end=start;
                    while(end<parts.size()){
                        List<String> lines=parcelLines(parts.get(end),(columns==1?720:340)/pt);
                        if(right.isEmpty()&&left.size()+lines.size()<=capacity)left.addAll(lines);
                        else if(columns==2&&!left.isEmpty()&&right.size()+lines.size()<=capacity)right.addAll(lines);
                        else break;
                        end++;
                    }
                    if(end-start>best){
                        chosen=new ParcelPage(String.join("\n",left),String.join("\n",right),pt);
                        best=end-start;
                    }
                }
            }
            if(chosen==null)throw new IllegalStateException("택배명세서 "+(start+1)+"번째 품목의 줄바꿈을 확인해 주세요.");
            pages.add(chosen);
            start+=best;
        }
        return pages;
    }

    private CellStyle parcelStyle(Sheet sheet,Cell base,int pt,boolean bold,boolean wrap){
        CellStyle style=cloneCellStyle(sheet.getWorkbook(),base);
        Font font=sheet.getWorkbook().createFont();
        font.setFontName("맑은 고딕");
        font.setFontHeightInPoints((short)pt);
        font.setBold(bold);
        style.setFont(font);
        style.setWrapText(wrap);
        style.setShrinkToFit(!wrap);
        style.setIndention((short)1);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        style.setAlignment(HorizontalAlignment.LEFT);
        return style;
    }

    private void renderParcelPages(XSSFSheet sheet,List<ParcelPage> pages){
        XSSFWorkbook book=sheet.getWorkbook();
        // Excel's Fit To mode can override manual breaks. Use fixed scaling with
        // one continuous active print area and an explicit break after each pair.
        book.setPrintArea(0,1,6,3,2+PAGE_ROWS*pages.size());
        for(int off:new int[]{0,8}){
            sheet.getRow(6+off).setHeightInPoints(52);
            sheet.getRow(7+off).setHeightInPoints(53);
            sheet.getRow(8+off).setHeightInPoints(191);
            for(int r:new int[]{4,5,6}){
                Cell cell=getOrCreateCell(sheet,r+off,2);
                cell.setCellStyle(parcelStyle(sheet,cell,r==6?20:11,r==6,false));
                Cell other=getOrCreateCell(sheet,r+off,5);
                other.setCellStyle(parcelStyle(sheet,other,11,false,false));
            }
            Cell addr=getOrCreateCell(sheet,7+off,2);
            String value=addr.getStringCellValue();
            List<String> lines=parcelLines(value,70);
            if(lines.size()<=3)addr.setCellValue(String.join("\n",lines));
            addr.setCellStyle(parcelStyle(sheet,addr,10,false,lines.size()<=3));
        }
        for(int col:new int[]{2,5}){
            Cell cell=getOrCreateCell(sheet,9,col);
            cell.setCellStyle(parcelStyle(sheet,cell,10,false,false));
        }
        sheet.getRow(9).setHeightInPoints(31);
        sheet.getRow(10).setHeightInPoints(16);
        // Clone the clean header before writing any item text or links.
        for(int i=sheet.getNumMergedRegions()-1;i>=0;i--){
            var m=sheet.getMergedRegion(i);
            if((m.getFirstRow()==8||m.getFirstRow()==16)&&m.getFirstColumn()==2)sheet.removeMergedRegion(i);
        }
        var header=sheet.getMergedRegions();
        for(int i=1;i<pages.size();i++){
            int shift=i*PAGE_ROWS;
            sheet.setRowBreak(shift+2);
            for(int row=3;row<=16;row++){
                Row original=sheet.getRow(row);
                Row copy=sheet.createRow(row+shift);
                copy.setHeight(original.getHeight());
                for(int col=1;col<=6;col++){
                    Cell source=original.getCell(col);
                    if(source==null)continue;
                    Cell target=copy.createCell(col);
                    target.setCellStyle(source.getCellStyle());
                    if(source.getCellType()==CellType.STRING)target.setCellValue(source.getStringCellValue());
                    if(source.getCellType()==CellType.NUMERIC)target.setCellValue(source.getNumericCellValue());
                }
            }
            for(var m:header)if(m.getFirstRow()>=3&&m.getLastRow()<=16)
                sheet.addMergedRegion(new org.apache.poi.ss.util.CellRangeAddress(
                    shift+m.getFirstRow(),shift+m.getLastRow(),m.getFirstColumn(),m.getLastColumn()));
        }
        Map<Integer,CellStyle> styles=new LinkedHashMap<>();
        CellStyle input=cloneCellStyle(book,getOrCreateCell(sheet,4,5));
        input.setFillForegroundColor(org.apache.poi.ss.usermodel.IndexedColors.LEMON_CHIFFON.getIndex());
        input.setFillPattern(org.apache.poi.ss.usermodel.FillPatternType.SOLID_FOREGROUND);
        for(int i=0;i<pages.size();i++){
            ParcelPage page=pages.get(i);
            boolean two=!page.right().isEmpty();
            for(int off:new int[]{i*PAGE_ROWS,i*PAGE_ROWS+8}){
                if(pages.size()>1)setCellText(sheet,3+off,2,"택배 출고 명세서  ("+(i+1)+"/"+pages.size()+")");
                for(int r:new int[]{4,5}){
                    Cell cell=getOrCreateCell(sheet,r+off,5);
                    if(off==0)cell.setCellStyle(input);
                    else{
                        String ref="$F$"+(r+1);
                        cell.setCellFormula("IF("+ref+"=\"\",\"\","+ref+")");
                    }
                }
                int row=8+off;
                for(int col:new int[]{2,4}){
                    if(col==4&&!two)continue;
                    int last=col==2&&two?3:6;
                    sheet.addMergedRegion(new org.apache.poi.ss.util.CellRangeAddress(row,row,col,last));
                    Cell cell=getOrCreateCell(sheet,row,col);
                    CellStyle style=styles.computeIfAbsent(page.points(),pt->{
                        CellStyle result=parcelStyle(sheet,cell,pt,pt>=12,true);
                        result.setBorderTop(BorderStyle.THIN);
                        result.setBorderBottom(BorderStyle.THIN);
                        result.setBorderLeft(BorderStyle.THIN);
                        result.setBorderRight(BorderStyle.THIN);
                        return result;
                    });
                    cell.setCellStyle(style);
                    cell.setCellValue(col==2?page.left():page.right());
                }
            }
        }
        sheet.setActiveCell(new org.apache.poi.ss.util.CellAddress("F5"));
        book.getCreationHelper().createFormulaEvaluator().evaluateAll();
    }

    private void applyParcelOutputStyles(Sheet sheet, String itemText, String address) {
        prepareParcelSheetLayout(sheet);
        applyBorderToRange(sheet, 0, 1, 0, 2);           // 상단 날짜 영역
        applyBorderToRange(sheet, 3, 1, 8, 6);           // 보관용 B4:G10
        applyBorderToRange(sheet, 11, 1, 16, 6);         // 출고용 B12:G17

        applyWrappedTextStyle(sheet, 7, 2, address, 10, false, 44, 32.0f);          // C8 주소
        applyWrappedTextStyle(sheet, 15, 2, address, 10, false, 44, 32.0f);         // C16 주소
        applyWrappedTextStyle(sheet, 8, 2, itemText, 14, true, 42, 76.0f);          // C9 품명 보관용
        applyWrappedTextStyle(sheet, 16, 2, itemText, 14, true, 42, 76.0f);         // C17 품명 출고용
    }

    private void prepareSiteSheetLayout(Sheet sheet) {
        setColumnWidth(sheet, 0, 18);   // A: 라벨/거래처
        setColumnWidth(sheet, 1, 4);    // B
        setColumnWidth(sheet, 2, 42);   // C: 주소/연락처
        setColumnWidth(sheet, 3, 10);   // D
        setColumnWidth(sheet, 4, 20);   // E
        setColumnWidth(sheet, 5, 8);    // F
        setColumnWidth(sheet, 6, 3);    // G: 간격
        setColumnWidth(sheet, 7, 18);   // H: 라벨/거래처
        setColumnWidth(sheet, 8, 4);    // I
        setColumnWidth(sheet, 9, 42);   // J: 주소/연락처
        setColumnWidth(sheet, 10, 10);  // K
        setColumnWidth(sheet, 11, 20);  // L
    }

    private void configureParcelPrint(Sheet sheet) {
        // B4:G10 archive, row 11 cut line, B12:G17 shipping. Exclude the old date header.

        sheet.setFitToPage(false);
        sheet.setAutobreaks(true);
        sheet.setHorizontallyCenter(true);
        sheet.setVerticallyCenter(true);
        sheet.setPrintGridlines(false);
        sheet.setDisplayGridlines(false);
        for (int row : sheet.getRowBreaks()) sheet.removeRowBreak(row);
        for (int col : sheet.getColumnBreaks()) sheet.removeColumnBreak(col);
        PrintSetup ps=sheet.getPrintSetup();
        ps.setPaperSize(PrintSetup.A4_PAPERSIZE);
        ps.setLandscape(false);
        ps.setFitWidth((short)1);
        ps.setFitHeight((short)0);
        ps.setScale((short)82);
        for (PageMargin margin : new PageMargin[]{PageMargin.LEFT,PageMargin.RIGHT,PageMargin.TOP,PageMargin.BOTTOM})
            sheet.setMargin(margin,0.24);
        sheet.setMargin(PageMargin.HEADER,0);
        sheet.setMargin(PageMargin.FOOTER,0);
        for(int offset:new int[]{0,8}){
            sheet.getRow(3+offset).setHeightInPoints(39);
            sheet.getRow(4+offset).setHeightInPoints(30);
            sheet.getRow(5+offset).setHeightInPoints(30);
            String name=getOrCreateCell(sheet,6+offset,2).getStringCellValue();
            applyWrappedTextStyle(sheet,6+offset,2,name,20,true,8,46);
            Row items=sheet.getRow(8+offset);
            items.setHeightInPoints(Math.max(158,items.getHeightInPoints()));
            Cell badge=getOrCreateCell(sheet,3+offset,6);
            badge.setCellValue(offset==0?"보관용":"출고용");
            CellStyle style=cloneCellStyle(sheet.getWorkbook(),badge);
            style.setAlignment(HorizontalAlignment.CENTER);
            style.setVerticalAlignment(VerticalAlignment.CENTER);
            style.setFillForegroundColor((offset==0?org.apache.poi.ss.usermodel.IndexedColors.LIGHT_GREEN:
                    org.apache.poi.ss.usermodel.IndexedColors.LIGHT_YELLOW).getIndex());
            style.setFillPattern(org.apache.poi.ss.usermodel.FillPatternType.SOLID_FOREGROUND);
            badge.setCellStyle(style);
        }
        // A single private line above the cut. Avoid printing any metadata on the lower copy.
        sheet.addMergedRegion(new org.apache.poi.ss.util.CellRangeAddress(9,9,2,3));
        sheet.addMergedRegion(new org.apache.poi.ss.util.CellRangeAddress(9,9,5,6));
        String company=getOrCreateCell(sheet,9,3).getStringCellValue();
        String manager=getOrCreateCell(sheet,9,5).getStringCellValue();
        setCellText(sheet,9,3,"");
        setCellText(sheet,9,2,"거래처 : "+company);
        setCellText(sheet,9,4,"");
        setCellText(sheet,9,5,"담당자 : "+manager);
        for(int col:new int[]{2,5}){
            Cell value=getOrCreateCell(sheet,9,col);
            applyWrappedTextStyle(sheet,9,col,value.getStringCellValue(),10,false,16,26);
        }
        getOrCreateCell(sheet,10,1).getRow().setHeightInPoints(16);
        for(int col=1;col<=6;col++){
            Cell cut=getOrCreateCell(sheet,10,col);
            CellStyle style=cloneCellStyle(sheet.getWorkbook(),cut);
            style.setBorderTop(BorderStyle.DASHED);
            cut.setCellStyle(style);
        }
    }

    private void prepareParcelSheetLayout(Sheet sheet) {
        int[] widths={14,23,17,15,17,12};
        for(int i=0;i<widths.length;i++)setColumnWidth(sheet,i+1,widths[i]);
    }

    private void setColumnWidth(Sheet sheet, int columnIndex, int widthCharacters) {
        sheet.setColumnWidth(columnIndex, Math.max(1, widthCharacters) * 256);
    }

    private void applyWrappedTextStyle(Sheet sheet, int rowIndex, int columnIndex, String value,
            int fontSize, boolean bold, int charsPerLine, float minimumHeight) {
        Cell cell = getOrCreateCell(sheet, rowIndex, columnIndex);
        Workbook workbook = sheet.getWorkbook();
        CellStyle style = cloneCellStyle(workbook, cell);
        Font font = workbook.createFont();
        font.setFontName("맑은 고딕");
        font.setFontHeightInPoints((short) fontSize);
        font.setBold(bold);
        style.setFont(font);
        style.setWrapText(true);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        style.setAlignment(HorizontalAlignment.LEFT);
        cell.setCellStyle(style);

        Row row = sheet.getRow(rowIndex);
        if (row != null) {
            int estimatedLines = estimateWrappedLineCount(value, charsPerLine);
            float calculatedHeight = Math.max(minimumHeight, 20.0f + estimatedLines * Math.max(16.0f, fontSize + 7.0f));
            row.setHeightInPoints(Math.max(row.getHeightInPoints(), calculatedHeight));
        }
    }

    private int estimateWrappedLineCount(String value, int charsPerLine) {
        String text = text(value);
        if (!StringUtils.hasText(text)) {
            return 1;
        }

        int safeCharsPerLine = Math.max(10, charsPerLine);
        int lineCount = 0;

        for (String line : text.split("\\n", -1)) {
            int length = Math.max(1, line.length());
            lineCount += (int) Math.ceil((double) length / (double) safeCharsPerLine);
        }

        return Math.max(1, lineCount);
    }

    private void applyBorderToRange(Sheet sheet, int firstRow, int firstColumn, int lastRow, int lastColumn) {
        for (int rowIndex = firstRow; rowIndex <= lastRow; rowIndex++) {
            Row row = sheet.getRow(rowIndex);
            if (row == null) {
                row = sheet.createRow(rowIndex);
            }

            for (int columnIndex = firstColumn; columnIndex <= lastColumn; columnIndex++) {
                Cell cell = getOrCreateCell(sheet, rowIndex, columnIndex);
                CellStyle style = cloneCellStyle(sheet.getWorkbook(), cell);
                style.setBorderTop(BorderStyle.THIN);
                style.setBorderBottom(BorderStyle.THIN);
                style.setBorderLeft(BorderStyle.THIN);
                style.setBorderRight(BorderStyle.THIN);
                cell.setCellStyle(style);
            }
        }
    }

    private CellStyle cloneCellStyle(Workbook workbook, Cell cell) {
        CellStyle style = workbook.createCellStyle();
        if (cell != null && cell.getCellStyle() != null) {
            style.cloneStyleFrom(cell.getCellStyle());
        }
        return style;
    }

    private Cell getOrCreateCell(Sheet sheet, int rowIndex, int columnIndex) {
        Row row = sheet.getRow(rowIndex);
        if (row == null) {
            row = sheet.createRow(rowIndex);
        }

        Cell cell = row.getCell(columnIndex, Row.MissingCellPolicy.RETURN_BLANK_AS_NULL);
        if (cell == null) {
            cell = row.createCell(columnIndex, CellType.STRING);
        }

        return cell;
    }

    private int countTextLines(String value) {
        if (!StringUtils.hasText(value)) {
            return 1;
        }

        return (int) java.util.Arrays.stream(value.split("\n", -1))
                .filter(StringUtils::hasText)
                .count();
    }

    private void setCellText(Sheet sheet, int rowIndex, int columnIndex, String value) {
        Cell cell = getOrCreateCell(sheet, rowIndex, columnIndex);
        CellStyle originalStyle = cell.getCellStyle();

        if (cell.getCellType() == CellType.FORMULA) {
            cell.setCellFormula(null);
        }

        cell.setCellValue(value == null ? "" : value);

        if (originalStyle != null) {
            cell.setCellStyle(originalStyle);
        }
    }

    private CellAddressParts parseCellAddress(String cellRef) {
        if (!StringUtils.hasText(cellRef)) {
            throw new IllegalArgumentException("셀 주소가 비어 있습니다.");
        }

        String normalized = cellRef.trim().toUpperCase();
        int splitIndex = 0;

        while (splitIndex < normalized.length() && Character.isLetter(normalized.charAt(splitIndex))) {
            splitIndex++;
        }

        if (splitIndex == 0 || splitIndex >= normalized.length()) {
            throw new IllegalArgumentException("셀 주소가 올바르지 않습니다. cellRef=" + cellRef);
        }

        String columnLetters = normalized.substring(0, splitIndex);
        String rowText = normalized.substring(splitIndex);

        int columnIndex = 0;
        for (int i = 0; i < columnLetters.length(); i++) {
            columnIndex = columnIndex * 26 + (columnLetters.charAt(i) - 'A' + 1);
        }
        columnIndex--;

        int rowIndex = Integer.parseInt(rowText) - 1;

        return new CellAddressParts(rowIndex, columnIndex);
    }

    private LocalDate resolveStatementDate() {
        return LocalDate.now();
    }

    private LocalDate resolveDeliveryDate(Order order) {
        if (order != null && order.getPreferredDeliveryDate() != null) {
            return order.getPreferredDeliveryDate().toLocalDate();
        }

        return LocalDate.now();
    }

    private String resolveDeliveryAddress(Order order) {
        if (order == null) {
            return "";
        }

        boolean useSiteAddress = DeliveryAddressNormalizationUtil.hasAnyMeaningfulAddressText(
                order.getSiteDoName(),
                order.getSiteSiName(),
                order.getSiteGuName(),
                order.getSiteRoadAddress(),
                order.getSiteDetailAddress()
        );

        if (useSiteAddress) {
            return buildAddress(
                    order.getSiteZipCode(),
                    order.getSiteDoName(),
                    order.getSiteSiName(),
                    order.getSiteGuName(),
                    order.getSiteRoadAddress(),
                    order.getSiteDetailAddress()
            );
        }

        return buildAddress(
                order.getZipCode(),
                order.getDoName(),
                order.getSiName(),
                order.getGuName(),
                order.getRoadAddress(),
                order.getDetailAddress()
        );
    }

    private boolean hasDeliveryAddress(Order order) {
        return StringUtils.hasText(resolveDeliveryAddress(order));
    }

    private boolean hasReceiver(Order order) {
        return StringUtils.hasText(resolveReceiverName(order)) || StringUtils.hasText(resolveReceiverPhone(order));
    }

    private String resolveNoteText(Order order) {
        if (order == null) {
            return "";
        }

        String orderNote = firstNonBlank(order.getOrderComment(), order.getAdminMemo());
        if (StringUtils.hasText(orderNote)) {
            return orderNote;
        }

        Task task = order.getTask();
        if (task == null) {
            return "";
        }

        return firstNonBlank(task.getCustomerNote(), task.getInternalNote());
    }

    private String buildAddress(String zipCode, String doName, String siName, String guName, String roadAddress,
            String detailAddress) {
        String address = DeliveryAddressNormalizationUtil
                .build(zipCode, doName, siName, guName, roadAddress, detailAddress)
                .display();
        return "-".equals(address) ? "" : address;
    }

    private void addIfText(Collection<String> tokens, String value) {
        if (StringUtils.hasText(value)) {
            tokens.add(value.trim());
        }
    }

    private String resolveReceiverName(Order order) {
        if (order == null) {
            return "";
        }

        String ordererName = text(order.getOrdererName());
        if (StringUtils.hasText(ordererName)) {
            return ordererName;
        }

        Member requestedBy = safeRequestedBy(order);
        return requestedBy != null ? text(requestedBy.getName()) : "";
    }

    private String resolveReceiverPhone(Order order) {
        if (order == null) {
            return "";
        }

        String ordererPhone = text(order.getOrdererPhone());
        if (StringUtils.hasText(ordererPhone)) {
            return ordererPhone;
        }

        Member requestedBy = safeRequestedBy(order);
        if (requestedBy == null) {
            return "";
        }

        String phone = text(requestedBy.getPhone());
        if (StringUtils.hasText(phone)) {
            return phone;
        }

        return text(requestedBy.getTelephone());
    }

    private String resolveCompanyName(Order order) {
        Company company = safeCompany(order);
        return company != null ? text(company.getCompanyName()) : "";
    }

    private String resolveDeliveryMethodName(Order order) {
        if (order == null || order.getDeliveryMethod() == null) {
            return "";
        }

        return text(order.getDeliveryMethod().getMethodName());
    }

    private String resolveLoginMemberName(Member loginMember) {
        return loginMember != null ? text(loginMember.getName()) : "";
    }

    private Member safeRequestedBy(Order order) {
        if (order == null || order.getTask() == null) {
            return null;
        }

        return order.getTask().getRequestedBy();
    }

    private Company safeCompany(Order order) {
        Member requestedBy = safeRequestedBy(order);

        if (requestedBy == null) {
            return null;
        }

        return requestedBy.getCompany();
    }

    private String buildSelectedItemText(List<Order> orders) {
        if (orders == null || orders.isEmpty()) {
            return "";
        }

        List<String> lines = new ArrayList<>();

        for (Order order : orders) {
            String line = buildSelectedItemLine(order);

            if (StringUtils.hasText(line)) {
                lines.add(line);
            }
        }

        return String.join("\n", lines);
    }

    private String buildSelectedItemLine(Order order) {
        if (order == null) {
            return "";
        }

        OrderItem item = order.getOrderItem();
        Map<String, Object> optionMap = parseOptionMap(productionText.managementJson(order));

        String productName = firstNonBlank(
                pick(optionMap, "제품명", "productName", "ProductName", "제품"),
                item != null ? item.getProductName() : null
        );

        String size = pick(optionMap, "사이즈", "size", "Size", "제품사이즈");
        String color = pick(optionMap, "색상", "color", "Color", "컬러", "제품색상");
        int quantity = order.getQuantity();

        List<String> tokens = new ArrayList<>();
        addIfText(tokens, productName);
        addIfText(tokens, size);
        addIfText(tokens, color);
        tokens.add(quantity + "개");

        return String.join(" / ", tokens);
    }

    private Map<String, Object> parseOptionMap(String optionJson) {
        if (!StringUtils.hasText(optionJson)) {
            return Map.of();
        }

        try {
            return objectMapper.readValue(optionJson, new TypeReference<LinkedHashMap<String, Object>>() {
            });
        } catch (Exception e) {
            return Map.of();
        }
    }

    private String pick(Map<String, Object> map, String... keys) {
        if (map == null || map.isEmpty() || keys == null) {
            return "";
        }

        for (String key : keys) {
            if (key == null) {
                continue;
            }

            String value = text(map.get(key));

            if (StringUtils.hasText(value)) {
                return value;
            }
        }

        return "";
    }

    private String firstNonBlank(String... values) {
        if (values == null || values.length == 0) {
            return "";
        }

        for (String value : values) {
            String text = text(value);

            if (StringUtils.hasText(text)) {
                return text;
            }
        }

        return "";
    }

    private String joinNonBlank(String delimiter, String... values) {
        if (values == null || values.length == 0) {
            return "";
        }

        return java.util.Arrays.stream(values)
                .map(this::text)
                .filter(StringUtils::hasText)
                .collect(Collectors.joining(delimiter));
    }

    private String text(Object value) {
        if (value == null) {
            return "";
        }

        return String.valueOf(value)
                .replace("\r", " ")
                .replace("\t", " ")
                .replaceAll(" {2,}", " ")
                .trim();
    }

    private record CellAddressParts(int rowIndex, int columnIndex) {
    }

    private final class StatementTaskGroup {
        private long packingCost;
        private boolean packingNeedsReview;
        private final Task task;
        private final List<Order> orders = new ArrayList<>();

        private StatementTaskGroup(Task task) {
            this.task = task;
        }

        private void addOrder(Order order) {
            if (order != null) {
                this.orders.add(order);
            }
        }

        private List<Order> orders() {
            return orders;
        }

        private Order representative() {
            if (orders.isEmpty()) {
                throw new IllegalStateException("명세서 대표 주문이 없습니다.");
            }

            return orders.get(0);
        }

        private Order representativeForHeader() {
            if (orders.isEmpty()) {
                throw new IllegalStateException("명세서 대표 주문이 없습니다.");
            }

            return orders.stream()
                    .filter(order -> hasDeliveryAddress(order) || hasReceiver(order))
                    .findFirst()
                    .orElseGet(this::representative);
        }
    }
}
