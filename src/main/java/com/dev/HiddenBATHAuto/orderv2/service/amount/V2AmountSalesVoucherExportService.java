package com.dev.HiddenBATHAuto.orderv2.service.amount;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import com.dev.HiddenBATHAuto.orderv2.dto.amount.AmountCustomerMatchResult;
import com.dev.HiddenBATHAuto.orderv2.dto.amount.AmountItemMatchResult;
import com.dev.HiddenBATHAuto.orderv2.dto.amount.AmountParsedOrderProduct;
import com.dev.HiddenBATHAuto.orderv2.model.amount.AmountCustomerMaster;
import com.dev.HiddenBATHAuto.orderv2.model.amount.AmountItemMaster;
import com.dev.HiddenBATHAuto.orderv2.model.auth.Company;
import com.dev.HiddenBATHAuto.orderv2.model.task.Order;
import com.dev.HiddenBATHAuto.orderv2.model.task.OrderItem;
import com.dev.HiddenBATHAuto.orderv2.model.task.OrderStatus;
import com.dev.HiddenBATHAuto.orderv2.model.task.Task;
import com.dev.HiddenBATHAuto.orderv2.repository.catalog.amount.V2AmountCustomerMasterRepository;
import com.dev.HiddenBATHAuto.orderv2.repository.catalog.amount.V2AmountItemMasterRepository;
import com.dev.HiddenBATHAuto.orderv2.repository.catalog.auth.V2TeamCategoryRepository;
import com.dev.HiddenBATHAuto.orderv2.repository.order.V2OrderRepository;
import com.dev.HiddenBATHAuto.orderv2.service.order.V2DeliveryMethodAssignmentPolicy;
import com.dev.HiddenBATHAuto.orderv2.utils.DeliveryAddressNormalizationUtil;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;

@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "hiddenauto.order-v2.enabled", havingValue = "true")
@org.springframework.context.annotation.Conditional(com.dev.HiddenBATHAuto.orderv2.V2DevDatabase.class)
@Service
@RequiredArgsConstructor
public class V2AmountSalesVoucherExportService {

    private static final DateTimeFormatter YMD = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final String SALES_DIVISION_CODE = "1";
    private static final String TAX_TYPE_CODE = "1";
    private static final String MIRROR_CUTTING_CATEGORY_FILTER = "-9000001";

    private final V2OrderRepository orderRepository;
    private final V2AmountCustomerMasterRepository customerRepository;
    private final V2AmountItemMasterRepository itemRepository;
    private final V2TeamCategoryRepository teamCategoryRepository;
    private final V2AmountOrderOptionParser optionParser;
    private final V2OpenAiAmountProductMatchClient aiProductMatchClient;

    private final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * 기존 호출부 보호용 오버로드입니다.
     */
    @Transactional(transactionManager="v2Tx", readOnly = true)
    public void downloadSalesVoucher(String keyword,
                                     String dateCriteria,
                                     String startDate,
                                     String endDate,
                                     String productCategoryId,
                                     String orderStatus,
                                     String standard,
                                     String sortField,
                                     String sortDir,
                                     HttpServletResponse response) throws IOException {
        downloadSalesVoucher(
                keyword,
                null,
                dateCriteria,
                startDate,
                endDate,
                productCategoryId,
                orderStatus,
                standard,
                sortField,
                sortDir,
                response
        );
    }

    @Transactional(transactionManager="v2Tx", readOnly = true)
    public void downloadSalesVoucher(String keyword,
                                     String productName,
                                     String dateCriteria,
                                     String startDate,
                                     String endDate,
                                     String productCategoryId,
                                     String orderStatus,
                                     String standard,
                                     String sortField,
                                     String sortDir,
                                     HttpServletResponse response) throws IOException {
        downloadSalesVoucher(
                keyword,
                null,
                productName,
                dateCriteria,
                startDate,
                endDate,
                productCategoryId,
                orderStatus,
                standard,
                sortField,
                sortDir,
                response
        );
    }

    @Transactional(transactionManager="v2Tx", readOnly = true)
    public void downloadSalesVoucher(String keyword,
                                     String orderId,
                                     String productName,
                                     String dateCriteria,
                                     String startDate,
                                     String endDate,
                                     String productCategoryId,
                                     String orderStatus,
                                     String standard,
                                     String sortField,
                                     String sortDir,
                                     HttpServletResponse response) throws IOException {
        downloadSalesVoucher(
                keyword,
                null,
                null,
                orderId,
                productName,
                dateCriteria,
                startDate,
                endDate,
                productCategoryId,
                orderStatus,
                standard,
                sortField,
                sortDir,
                response
        );
    }

    /**
     * 관리자 발주관리 화면의 현재 조회조건 전체를 기준으로 매출전표를 생성합니다.
     * 체크박스 선택값은 받지 않으며, 기존 단건 orderId는 범위 파라미터가 없을 때만 사용합니다.
     */
    @Transactional(transactionManager="v2Tx", readOnly = true)
    public void downloadSalesVoucher(String keyword,
                                     String orderIdFrom,
                                     String orderIdTo,
                                     String orderId,
                                     String productName,
                                     String dateCriteria,
                                     String startDate,
                                     String endDate,
                                     String productCategoryId,
                                     String orderStatus,
                                     String standard,
                                     String sortField,
                                     String sortDir,
                                     HttpServletResponse response) throws IOException {
        downloadSalesVoucher(keyword, orderIdFrom, orderIdTo, orderId, productName, dateCriteria, startDate, endDate, productCategoryId, orderStatus, standard, sortField, sortDir, null, null, response);
    }

    @Transactional(transactionManager="v2Tx", readOnly = true)
    public void downloadSalesVoucher(String keyword,
                                     String orderIdFrom,
                                     String orderIdTo,
                                     String orderId,
                                     String productName,
                                     String dateCriteria,
                                     String startDate,
                                     String endDate,
                                     String productCategoryId,
                                     String orderStatus,
                                     String standard,
                                     String sortField,
                                     String sortDir,
                                     String keywordFields, String keywordMatch, HttpServletResponse response) throws IOException {
        downloadSalesVoucher(keyword, orderIdFrom, orderIdTo, orderId, productName, dateCriteria, startDate, endDate, productCategoryId, orderStatus, standard, sortField, sortDir, keywordFields, keywordMatch, null, response);
    }

    @Transactional(transactionManager="v2Tx", readOnly = true)
    public void downloadSalesVoucher(String keyword,
                                     String orderIdFrom,
                                     String orderIdTo,
                                     String orderId,
                                     String productName,
                                     String dateCriteria,
                                     String startDate,
                                     String endDate,
                                     String productCategoryId,
                                     String orderStatus,
                                     String standard,
                                     String sortField,
                                     String sortDir,
                                     String keywordFields, String keywordMatch, Long deliveryMethodId, HttpServletResponse response) throws IOException {
        String finalDateCriteria = normalizeDateCriteria(dateCriteria);
        DateRange range = buildDateRangeForCriteria(finalDateCriteria, startDate, endDate);
        Long finalOrderId = parsePositiveLongOrNull(orderId);
        Long finalOrderIdFrom = parsePositiveLongOrNull(orderIdFrom);
        Long finalOrderIdTo = parsePositiveLongOrNull(orderIdTo);
        if (finalOrderIdFrom == null && finalOrderIdTo == null && finalOrderId != null) {
            finalOrderIdFrom = finalOrderId;
            finalOrderIdTo = finalOrderId;
        }
        if (finalOrderIdFrom != null && finalOrderIdTo != null && finalOrderIdFrom > finalOrderIdTo) {
            throw new IllegalArgumentException("오더 ID FROM은 TO보다 클 수 없습니다.");
        }

        boolean mirrorCuttingOnly = MIRROR_CUTTING_CATEGORY_FILTER.equals(
                productCategoryId != null ? productCategoryId.trim() : null
        );
        Long categoryId = mirrorCuttingOnly ? null : parseLongOrNullAllowAll(productCategoryId);
        OrderStatus status = parseOrderStatusOrNullWithDefault(orderStatus, null);
        Boolean standardBool = parseStandardOrNull(standard);
        String finalKeyword = normalizeNullableText(keyword);
        String finalProductName = normalizeNullableText(productName);

        List<Order> orders = orderRepository.findFilteredOrdersForExcelWithOrderIdRangeAndProductName(
                finalKeyword,
                finalOrderIdFrom,
                finalOrderIdTo,
                finalProductName,
                finalDateCriteria,
                range.start(),
                range.end(),
                categoryId,
                mirrorCuttingOnly,
                status,
                standardBool, keywordFields, keywordMatch, deliveryMethodId);

        List<AmountCustomerMaster> customers = customerRepository.findAll();
        List<AmountItemMaster> items = itemRepository.findAll(Sort.by(Sort.Direction.ASC, "itemName"));

        List<TaskVoucherBlock> blocks = buildTaskBlocks(orders, customers, items, sortField, sortDir);
        VoucherFilterSummary filterSummary = buildVoucherFilterSummary(
                finalKeyword,
                finalOrderIdFrom,
                finalOrderIdTo,
                finalProductName,
                finalDateCriteria,
                startDate,
                endDate,
                categoryId,
                mirrorCuttingOnly,
                status,
                standardBool,
                orders.size()
        );
        writeWorkbook(blocks, customers, items, filterSummary, response);
    }

    /**
	 * 전산입력용 출력 구조:
	 * 출고일 + 거래처별 오더들 - 각 Task 운임비/포장비 각 1회 ...
     *
     * deliveryCost/packingCost는 현재 Order에 있지만 실제 업무 의미는 Task 단위 비용이므로,
     * Task 안의 여러 Order에 중복 저장되어 있어도 중복 합산하지 않고 비용별 양수 최대값 1회만 사용합니다.
     * 비용이 0원 이하이면 해당 비용 품목행만 생략합니다.
     * 주소 보조행은 비용 유무와 별개로 각 출고일의 Task별 실제 주소를 출력합니다.
     */
    private List<TaskVoucherBlock> buildTaskBlocks(List<Order> orders,
                                                   List<AmountCustomerMaster> customers,
                                                   List<AmountItemMaster> items,
                                                   String sortField,
                                                   String sortDir) {
        if (orders == null || orders.isEmpty()) {
            return List.of();
        }

        List<Order> sortedOrders = orders.stream()
                .sorted(buildVoucherDispatchDateComparator(sortField, sortDir))
                .toList();

		Map<Long, List<Order>> allOrdersByTask = new LinkedHashMap<>();
        for (Order order : sortedOrders) {
            Long taskId = resolveTaskId(order);
			allOrdersByTask.computeIfAbsent(taskId, key -> new ArrayList<>()).add(order);
        }

		Map<VoucherDispatchGroupKey, List<Order>> dispatchGroups = new LinkedHashMap<>();
		for (Order order : sortedOrders) {
			Company company = resolveCompany(order);
			String companyName = company != null
					? safe(company.getCompanyName())
					: safe(() -> order.getTask().getRequestedBy().getCompany().getCompanyName());
			String companyKey = company != null && company.getId() != null
					? "ID:" + company.getId()
					: "NAME:" + companyName.toLowerCase(Locale.ROOT);
			dispatchGroups.computeIfAbsent(
					new VoucherDispatchGroupKey(resolveVoucherTransactionDate(order), companyKey, companyName),
					ignored -> new ArrayList<>()
			).add(order);
		}

        List<TaskVoucherBlock> blocks = new ArrayList<>();
		Set<Long> chargedTaskIds = new java.util.HashSet<>();
		for (Map.Entry<VoucherDispatchGroupKey, List<Order>> groupEntry : dispatchGroups.entrySet()) {
			VoucherDispatchGroupKey groupKey = groupEntry.getKey();
			List<Order> groupOrders = groupEntry.getValue();
			if (groupOrders.isEmpty()) {
				continue;
			}

			Company company = resolveCompany(groupOrders.get(0));
			String companyName = groupKey.companyName();
            String businessNumber = company != null ? safe(company.getBusinessNumber()) : "";
            AmountCustomerMatchResult customerMatch = matchCustomer(companyName, businessNumber, customers);
			LocalDate transactionDate = groupKey.dispatchDate();

            List<VoucherLine> lines = new ArrayList<>();
			Map<Long, List<Order>> groupOrdersByTask = new LinkedHashMap<>();
			for (Order order : groupOrders) {
				groupOrdersByTask.computeIfAbsent(resolveTaskId(order), ignored -> new ArrayList<>()).add(order);
			}

			for (Map.Entry<Long, List<Order>> taskEntry : groupOrdersByTask.entrySet()) {
				Long taskId = taskEntry.getKey();
				List<Order> taskOrdersForDate = taskEntry.getValue().stream()
						.sorted(Comparator.comparing(Order::getId, Comparator.nullsLast(Long::compareTo)))
						.toList();
				for (Order order : taskOrdersForDate) {
					VoucherLine line = buildOrderLine(
							order, taskId, transactionDate, companyName, customerMatch, items);
					if (line != null) {
						lines.add(line);
					}
				}

				// Task 단위 비용은 출고일 그룹이 나뉘어도 최초 그룹에만 한 번 반영합니다.
				if (chargedTaskIds.add(taskId)) {
					List<Order> fullTaskOrders = allOrdersByTask.getOrDefault(taskId, taskOrdersForDate);
					List<VoucherLine> chargeLines = buildTaskChargeLines(
							taskId, transactionDate, companyName, customerMatch, fullTaskOrders, items);
					lines.addAll(chargeLines);
				}

				// 주소는 비용 발생 여부와 독립적입니다. 같은 Task가 여러 출고일로
				// 나뉘어도 현재 출고일에 속한 주문의 주소를 각각 남깁니다.
				VoucherLine addressLine = buildTaskAddressLine(
						taskId, transactionDate, companyName, customerMatch, taskOrdersForDate);
				if (addressLine != null) {
					lines.add(addressLine);
				}
			}

            BigDecimal taskTotal = lines.stream()
                    .map(VoucherLine::total)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);

			Long singleTaskId = groupOrdersByTask.size() == 1
					? groupOrdersByTask.keySet().iterator().next()
					: null;
			blocks.add(new TaskVoucherBlock(
					singleTaskId, transactionDate, companyName, customerMatch, lines, taskTotal));
        }
        return blocks;
    }

    private VoucherLine buildOrderLine(Order order,
                                       Long taskId,
                                       LocalDate transactionDate,
                                       String companyName,
                                       AmountCustomerMatchResult customerMatch,
                                       List<AmountItemMaster> items) {
        if (order == null) {
            return null;
        }
        String sourceItemName = resolveOrderItemName(order);
        AmountParsedOrderProduct parsed = optionParser.parse(order);
        AmountItemMatchResult itemMatch = matchItem(
                sourceItemName,
                parsed,
                items,
                resolveOrderStandard(order),
                order.isMirrorCuttingProduct()
        );
        AmountItemMaster matchedItem = itemMatch.item();

        int qty = resolveQuantity(order);
        Money money = resolveProductMoney(order, qty);
        String spec = StringUtils.hasText(parsed.sizeText()) ? parsed.sizeText() : value(matchedItem, AmountItemMaster::getSpecification);
        String actualOrderCategory = parsed != null ? safe(parsed.category()) : "";
        String unit = StringUtils.hasText(actualOrderCategory)
                ? actualOrderCategory
                : value(matchedItem, AmountItemMaster::getUnit);
        String memo = buildOrderMemo(order, itemMatch, customerMatch);
        String optionText = buildOrderOptionText(order);

        return new VoucherLine(
                taskId,
                order.getId(),
                false,
                false,
                transactionDate,
                companyName,
                customerMatch,
                itemMatch,
                itemMatch.item() != null ? itemMatch.item().getItemCode() : "",
                itemMatch.item() != null ? itemMatch.item().getItemName() : fallbackProductName(parsed, order),
                spec,
                unit,
                qty,
                money.unitPrice(),
                money.supply(),
                money.vat(),
                money.total(),
                memo,
                optionText
        );
    }

    /**
     * 운임비와 포장비는 품목 마스터의 서로 다른 품목으로 각각 출력합니다.
     * 저장된 비용은 기존 입력 흐름의 VAT 포함 금액이며 전표에서만 공급가와 부가세를 분리합니다.
     *
     * 기존 업무 규칙대로 같은 Task 안에 동일 비용이 여러 Order에 중복 저장될 수 있으므로
     * 각 비용별 양수 최대값을 실제 Order 값으로 1회만 사용합니다.
     * 0원 이하인 비용은 품목행 자체를 만들지 않습니다.
     */
    private List<VoucherLine> buildTaskChargeLines(Long taskId,
                                                   LocalDate transactionDate,
                                                   String companyName,
                                                   AmountCustomerMatchResult customerMatch,
                                                   List<Order> taskOrders,
                                                   List<AmountItemMaster> items) {
        List<VoucherLine> result = new ArrayList<>();

        for (ChargeType chargeType : ChargeType.values()) {
            TaskChargeAmount chargeAmount = resolveTaskChargeAmount(taskOrders, chargeType);
            if (chargeAmount.amount() <= 0) {
                continue;
            }

            VoucherLine chargeLine = buildTaskChargeLine(
                    taskId,
                    transactionDate,
                    companyName,
                    customerMatch,
                    chargeType,
                    chargeAmount,
                    items
            );
            if (chargeLine != null) {
                result.add(chargeLine);
            }
        }
        return result;
    }

    private VoucherLine buildTaskChargeLine(Long taskId,
                                            LocalDate transactionDate,
                                            String companyName,
                                            AmountCustomerMatchResult customerMatch,
                                            ChargeType chargeType,
                                            TaskChargeAmount chargeAmount,
                                            List<AmountItemMaster> items) {
        if (chargeAmount == null || chargeAmount.amount() <= 0) {
            return null;
        }

        AmountItemMatchResult chargeMatch = matchChargeItem(chargeType, items);
        AmountItemMaster matchedItem = chargeMatch.item();

        // 기존 입력/저장 비용은 VAT 포함 합계입니다. 전표의 단가·공급가만 별도로 분리합니다.
        // 합계에서 역산해야 저장된 44,000원을 공급가 44,000원으로 다시 과세하지 않습니다.
        BigDecimal total = BigDecimal.valueOf(chargeAmount.amount());
        BigDecimal supply = total.divide(new BigDecimal("1.1"), 0, RoundingMode.HALF_UP);
        BigDecimal vat = total.subtract(supply);

        String sourceOrderText = chargeAmount.sourceOrderId() == null
                ? ""
                : " / 기준 Order=" + chargeAmount.sourceOrderId();
        String memo = "Task " + taskId + " " + chargeType.itemName() + " 1회 처리"
                + sourceOrderText
                + " / 실제 Order 금액=" + chargeAmount.amount()
                + " / Task 내 중복 저장값은 양수 최대값 1회만 반영";

        return new VoucherLine(
                taskId,
                chargeAmount.sourceOrderId(),
                true,
                false,
                transactionDate,
                companyName,
                customerMatch,
                chargeMatch,
                matchedItem != null ? safe(matchedItem.getItemCode()) : "",
                matchedItem != null ? safe(matchedItem.getItemName()) : chargeType.itemName(),
                matchedItem != null ? safe(matchedItem.getSpecification()) : "",
                matchedItem != null && StringUtils.hasText(matchedItem.getUnit())
                        ? matchedItem.getUnit()
                        : "기타",
                1,
                supply,
                supply,
                vat,
                total,
                memo,
                ""
        );
    }

    private TaskChargeAmount resolveTaskChargeAmount(List<Order> taskOrders, ChargeType chargeType) {
        if (taskOrders == null || taskOrders.isEmpty() || chargeType == null) {
            return new TaskChargeAmount(0, null);
        }

        int maxAmount = 0;
        Long sourceOrderId = null;
        for (Order order : taskOrders) {
            if (order == null) {
                continue;
            }
            int amount = Math.max(0, chargeType.amount(order));
            if (amount > maxAmount) {
                maxAmount = amount;
                sourceOrderId = order.getId();
            }
        }
        return new TaskChargeAmount(maxAmount, sourceOrderId);
    }

    private AmountItemMatchResult matchChargeItem(ChargeType chargeType, List<AmountItemMaster> items) {
        if (chargeType == null) {
            return AmountItemMatchResult.empty("비용 품목 유형이 없습니다.");
        }
        if (items == null || items.isEmpty()) {
            return AmountItemMatchResult.empty(
                    "품목 마스터가 비어 있어 " + chargeType.itemName() + " 코드를 찾지 못했습니다.");
        }

        Optional<AmountItemMaster> exact = items.stream()
                .filter(item -> item != null && same(chargeType.itemName(), item.getItemName()))
                .sorted(Comparator.comparing(item -> safe(item.getItemCode())))
                .findFirst();
        if (exact.isPresent()) {
            return new AmountItemMatchResult(
                    exact.get(),
                    100,
                    "EXACT",
                    chargeType.itemName() + " 품목명 100% 일치",
                    false
            );
        }

        List<AmountItemMaster> relatedCandidates = items.stream()
                .filter(item -> item != null && chargeType.isRelatedItemName(item.getItemName()))
                .toList();
        if (relatedCandidates.isEmpty()) {
            return AmountItemMatchResult.empty(
                    "품목 마스터에서 " + chargeType.itemName() + " 관련 항목을 찾지 못했습니다.");
        }

        AmountItemMaster bestItem = null;
        int bestScore = -1;
        for (AmountItemMaster item : relatedCandidates) {
            int score = chargeType.matchScore(item.getItemName());
            if (score > bestScore) {
                bestScore = score;
                bestItem = item;
            } else if (score == bestScore && bestItem != null
                    && safe(item.getItemCode()).compareTo(safe(bestItem.getItemCode())) < 0) {
                bestItem = item;
            }
        }

        if (bestItem == null) {
            return AmountItemMatchResult.empty(
                    "품목 마스터에서 " + chargeType.itemName() + " 관련 항목을 찾지 못했습니다.");
        }

        int finalScore = Math.max(0, Math.min(100, bestScore));
        return new AmountItemMatchResult(
                bestItem,
                finalScore,
                level(finalScore),
                chargeType.itemName() + " 유사 품목명 매칭: " + safe(bestItem.getItemName())
                        + ", score=" + finalScore,
                false
        );
    }

    private VoucherLine buildTaskAddressLine(Long taskId,
                                             LocalDate transactionDate,
                                             String companyName,
                                             AmountCustomerMatchResult customerMatch,
                                             List<Order> taskOrders) {
        String address = buildTaskAddressText(taskOrders);
        if (!StringUtils.hasText(address)) {
            return null;
        }
        String phoneMemo = buildTaskAddressMemo(taskOrders);
        AmountItemMatchResult addressMatch = new AmountItemMatchResult(null, 100, "EXACT", "출고일별 Task 주소 보조행", false);
        BigDecimal zero = BigDecimal.ZERO;

        return new VoucherLine(
                taskId,
                null,
                false,
                true,
                transactionDate,
                companyName,
                customerMatch,
                addressMatch,
                "",
                address,
                "",
                "",
                0,
                zero,
                zero,
                zero,
                zero,
                phoneMemo,
                ""
        );
    }

    private String buildTaskAddressText(List<Order> taskOrders) {
        if (taskOrders == null || taskOrders.isEmpty()) {
            return "";
        }
        return taskOrders.stream()
                .map(this::buildOrderAddressText)
                .filter(StringUtils::hasText)
                .distinct()
                .collect(Collectors.joining(" / "));
    }

    private String buildOrderAddressText(Order order) {
        if (order == null || isVoucherAddressExcluded(order)) {
            return "";
        }

        // 직배송은 일반주소를 사용합니다. 배송수단 변경 전 남은 SITE 주소가
        // 있더라도 직배송 주소를 덮어쓰지 않도록 명시적으로 분리합니다.
        if (!isDirectDeliveryOrder(order) && order.hasMeaningfulSiteDeliveryAddress()) {
            return formatVoucherAddress(
                    order.getSiteDoName(), order.getSiteSiName(), order.getSiteGuName(),
                    order.getSiteRoadAddress(), order.getSiteDetailAddress());
        }

        // 현장/화물 등은 SITE 주소 우선, SITE가 비어 있는 과거 데이터는 일반주소 사용.
        return formatVoucherAddress(
                order.getDoName(), order.getSiName(), order.getGuName(),
                order.getRoadAddress(), order.getDetailAddress());
    }

    private boolean isVoucherAddressExcluded(Order order) {
        String methodName = order != null && order.getDeliveryMethod() != null
                ? order.getDeliveryMethod().getMethodName() : null;
        return V2DeliveryMethodAssignmentPolicy.containsKeyword(methodName, "미배송")
                || V2DeliveryMethodAssignmentPolicy.containsKeyword(methodName, "택배");
    }

    private String formatVoucherAddress(String doName, String siName, String guName,
                                        String roadAddress, String detailAddress) {
        // 기존 배송지 표시 규칙을 재사용해 '-', '없음'과 지역/상세주소 중복을 피합니다.
        String display = DeliveryAddressNormalizationUtil.cleanAddressComponent(
                DeliveryAddressNormalizationUtil.build(
                        null, doName, siName, guName, roadAddress, detailAddress).display());
        if (StringUtils.hasText(display)) {
            return display;
        }
        // 도로명 없이 행정구역만 저장된 과거 데이터도 확인할 수 있도록 남깁니다.
        return joinNonBlank(" ",
                DeliveryAddressNormalizationUtil.cleanAddressComponent(doName),
                DeliveryAddressNormalizationUtil.cleanAddressComponent(siName),
                DeliveryAddressNormalizationUtil.cleanAddressComponent(guName));
    }

    private String buildTaskAddressMemo(List<Order> taskOrders) {
        if (taskOrders == null || taskOrders.isEmpty()) {
            return "";
        }
        return taskOrders.stream()
				.filter(order -> StringUtils.hasText(buildOrderAddressText(order)))
                .map(order -> joinNonBlank(" ", order.getOrdererName(), order.getOrdererPhone()))
                .filter(StringUtils::hasText)
                .distinct()
                .collect(Collectors.joining(" / "));
    }

    private String joinNonBlank(String delimiter, String... values) {
        if (values == null || values.length == 0) {
            return "";
        }
        return java.util.Arrays.stream(values)
                .map(this::safe)
                .filter(StringUtils::hasText)
                .collect(Collectors.joining(delimiter));
    }

    private AmountCustomerMatchResult matchCustomer(String companyName, String businessNumber, List<AmountCustomerMaster> customers) {
        if (customers == null || customers.isEmpty()) {
            return AmountCustomerMatchResult.empty("거래처 마스터가 비어 있습니다.");
        }

        String companyBusinessDigits = digitsOnly(businessNumber);
        if (StringUtils.hasText(companyBusinessDigits)) {
            Optional<AmountCustomerMaster> byBusinessNo = customers.stream()
                    .filter(customer -> companyBusinessDigits.equals(digitsOnly(customer.getBusinessNo())))
                    .findFirst();
            if (byBusinessNo.isPresent()) {
                return new AmountCustomerMatchResult(byBusinessNo.get(), 100, "EXACT", "사업자번호 100% 일치");
            }
        }

        if (!StringUtils.hasText(companyName)) {
            return AmountCustomerMatchResult.empty("거래처명 없음");
        }

        AmountCustomerMaster best = null;
        int bestScore = 0;
        String bestReason = "";
        for (AmountCustomerMaster customer : customers) {
            int score1 = V2AmountTextNormalizer.similarity100(companyName, customer.getCustomerName());
            int score2 = V2AmountTextNormalizer.similarity100(companyName, customer.getBusinessName());
            int score = Math.max(score1, score2);
            if (score > bestScore) {
                bestScore = score;
                best = customer;
                bestReason = score1 >= score2 ? "거래처명 비교" : "상호명 비교";
            }
        }
        return new AmountCustomerMatchResult(best, bestScore, level(bestScore), bestReason);
    }

    /**
     * 품목 매칭 진입점입니다.
     *
     * 1) OrderItem.itemName이 실제로 저장되어 있으면 원문 품목명 모드로 매칭합니다.
     * 2) 값이 없으면 원문 품목명 관련 점수/완전일치 로직을 전혀 사용하지 않고
     *    기존 옵션(제품명, 시리즈, 색상, 사이즈, 도어 수 등) 기반 매칭으로만 처리합니다.
     */
    private AmountItemMatchResult matchItem(String sourceItemName,
                                            AmountParsedOrderProduct parsed,
                                            List<AmountItemMaster> items,
                                            Boolean orderStandard,
                                            boolean orderMirrorCuttingProduct) {
        if (items == null || items.isEmpty()) {
            return AmountItemMatchResult.empty("품목 마스터가 비어 있습니다.");
        }

        ItemCandidateContext candidateContext = resolveItemCandidateContext(items, orderStandard);
        String normalizedSourceItemName = safe(sourceItemName);

        if (StringUtils.hasText(normalizedSourceItemName)) {
            return matchItemByStoredItemName(
                    normalizedSourceItemName,
                    parsed,
                    candidateContext,
                    orderStandard,
                    orderMirrorCuttingProduct
            );
        }

        return matchItemByLegacyOptions(
                parsed,
                applyOrderCategoryFilter(candidateContext, parsed != null ? parsed.category() : ""),
                orderStandard,
                orderMirrorCuttingProduct
        );
    }

    private ItemCandidateContext resolveItemCandidateContext(List<AmountItemMaster> items,
                                                             Boolean orderStandard) {
        List<AmountItemMaster> candidates = items;
        StringBuilder reasonPrefix = new StringBuilder();

        if (orderStandard != null) {
            List<AmountItemMaster> filtered = candidates.stream()
                    .filter(item -> item != null && item.isStandard() == orderStandard.booleanValue())
                    .toList();
            if (!filtered.isEmpty()) {
                candidates = filtered;
                reasonPrefix.append("규격구분 선필터[주문=")
                        .append(standardLabel(orderStandard))
                        .append("] 적용 / ");
            } else {
                reasonPrefix.append("규격구분 선필터 후보 없음[주문=")
                        .append(standardLabel(orderStandard))
                        .append("] → 전체 후보 유지 / ");
            }
        }

        return new ItemCandidateContext(candidates, reasonPrefix.toString());
    }

    private ItemCandidateContext applyOrderCategoryFilter(ItemCandidateContext context,
                                                          String orderCategory) {
        if (context == null) {
            return new ItemCandidateContext(List.of(), "");
        }

        String normalizedOrderCategory = safe(orderCategory);
        if (!StringUtils.hasText(normalizedOrderCategory)) {
            return context;
        }

        List<AmountItemMaster> categoryFiltered = context.candidates().stream()
                .filter(item -> item != null && matchesOrderCategory(normalizedOrderCategory, item))
                .toList();

        StringBuilder reasonPrefix = new StringBuilder(safe(context.standardReasonPrefix()));
        if (!categoryFiltered.isEmpty()) {
            reasonPrefix.append("발주분류 선필터[optionJson 우선=")
                    .append(normalizedOrderCategory)
                    .append("] 적용 / ");
            return new ItemCandidateContext(categoryFiltered, reasonPrefix.toString());
        }

        reasonPrefix.append("발주분류 후보 없음[optionJson 우선=")
                .append(normalizedOrderCategory)
                .append("] → 기존 후보 유지 / ");
        return new ItemCandidateContext(context.candidates(), reasonPrefix.toString());
    }

    private boolean matchesOrderCategory(String orderCategory, AmountItemMaster item) {
        if (!StringUtils.hasText(orderCategory) || item == null) {
            return false;
        }

        String expected = V2AmountTextNormalizer.compact(orderCategory);
        if (!StringUtils.hasText(expected)) {
            return false;
        }

        return categoryValueMatches(expected, item.getCategoryName())
                || categoryValueMatches(expected, item.getUnit());
    }

    private boolean categoryValueMatches(String expectedCompact, String candidateValue) {
        String candidateCompact = V2AmountTextNormalizer.compact(candidateValue);
        if (!StringUtils.hasText(candidateCompact)) {
            return false;
        }
        return candidateCompact.equals(expectedCompact)
                || candidateCompact.contains(expectedCompact)
                || expectedCompact.contains(candidateCompact);
    }

    /**
     * 신규/보정 데이터용 원문 품목명 매칭 모드입니다.
     * OrderItem.itemName이 있을 때만 진입합니다.
     */
    private AmountItemMatchResult matchItemByStoredItemName(String sourceItemName,
                                                            AmountParsedOrderProduct parsed,
                                                            ItemCandidateContext candidateContext,
                                                            Boolean orderStandard,
                                                            boolean orderMirrorCuttingProduct) {
        List<AmountItemMaster> candidates = candidateContext.candidates();
        String standardReasonPrefix = candidateContext.standardReasonPrefix();
        String orderCategory = parsed != null ? safe(parsed.category()) : "";

        List<AmountItemMaster> exactNameMatches = candidates.stream()
                .filter(item -> item != null && same(sourceItemName, item.getItemName()))
                .toList();
        if (!exactNameMatches.isEmpty()) {
            AmountItemMaster exactItem = chooseExactNameMatch(
                    exactNameMatches,
                    parsed,
                    orderMirrorCuttingProduct,
                    orderCategory
            );
            int exactScore = 100;
            String reason = standardReasonPrefix
                    + "원문 품목명 매칭 모드 / "
                    + "OrderItem.itemName ↔ AmountItemMaster.itemName 정규화 100% 일치"
                    + " / 원문품목명=" + sourceItemName;

            if (exactNameMatches.size() > 1) {
                reason += " / 동일 품목명 후보 " + exactNameMatches.size()
                        + "건 중 발주분류·거울재단 여부·기존 옵션점수로 선택";
            }
            if (StringUtils.hasText(orderCategory)) {
                reason += " / 실제발주분류[optionJson 우선]=" + orderCategory;
                if (exactItem != null && !matchesOrderCategory(orderCategory, exactItem)) {
                    reason += " / 동일 품목명 후보 중 분류일치 없음 → 품목명 일치 우선";
                }
            }
            if (exactItem != null
                    && exactItem.isMirrorCuttingProduct() != orderMirrorCuttingProduct) {
                reason += " / 거울재단구분 불일치: 주문="
                        + mirrorCuttingLabel(orderMirrorCuttingProduct)
                        + ", 품목=" + mirrorCuttingLabel(exactItem.isMirrorCuttingProduct());
            }
            if (orderStandard != null && exactItem != null
                    && exactItem.isStandard() != orderStandard.booleanValue()) {
                exactScore = 50;
                reason += " / 규격구분 불일치: 주문=" + standardLabel(orderStandard)
                        + ", 품목=" + standardLabel(exactItem.isStandard());
            }

            return new AmountItemMatchResult(
                    exactItem,
                    exactScore,
                    level(exactScore),
                    reason,
                    false
            );
        }

        ItemCandidateContext categoryAwareContext = applyOrderCategoryFilter(candidateContext, orderCategory);
        candidates = categoryAwareContext.candidates();
        standardReasonPrefix = categoryAwareContext.standardReasonPrefix();

        List<ScoredItem> scored = candidates.stream()
                .filter(item -> item != null)
                .map(item -> scoreStoredItemNameCandidate(sourceItemName, parsed, item))
                .sorted(Comparator.comparingInt(ScoredItem::score).reversed()
                        .thenComparing(Comparator.comparingInt(ScoredItem::nameScore).reversed())
                        .thenComparing(scoredItem -> safe(scoredItem.item().getItemCode())))
                .limit(25)
                .toList();
        ScoredItem best = scored.isEmpty() ? null : scored.get(0);
        if (best == null) {
            return AmountItemMatchResult.empty("품목 후보 없음");
        }

        boolean aiUsed = false;
        String reason = standardReasonPrefix + buildStoredItemNameReason(
                parsed,
                sourceItemName,
                best.item(),
                best.score(),
                best.nameScore(),
                best.optionScore()
        );
        int finalScore = best.score();
        AmountItemMaster finalItem = best.item();

        boolean ambiguous = scored.size() > 1
                && (Math.abs(scored.get(0).score() - scored.get(1).score()) <= 5
                || Math.abs(scored.get(0).nameScore() - scored.get(1).nameScore()) <= 3);
        if (finalScore < 97 || ambiguous) {
            AmountParsedOrderProduct aiParsed = withProductName(parsed, sourceItemName);
            Optional<V2OpenAiAmountProductMatchClient.AiProductChoice> aiChoice = aiProductMatchClient.chooseBest(
                    aiParsed,
                    scored.stream().map(ScoredItem::item).toList()
            );
            if (aiChoice.isPresent()) {
                V2OpenAiAmountProductMatchClient.AiProductChoice choice = aiChoice.get();
                Optional<ScoredItem> selected = scored.stream()
                        .filter(scoredItem -> same(choice.itemCode(), scoredItem.item().getItemCode())
                                || same(choice.itemName(), scoredItem.item().getItemName()))
                        .findFirst();
                if (selected.isPresent()) {
                    ScoredItem selectedItem = selected.get();
                    finalItem = selectedItem.item();
                    finalScore = Math.max(selectedItem.score(), choice.confidence());
                    reason = standardReasonPrefix
                            + "원문 품목명 매칭 모드 / AI선택: " + choice.reason()
                            + " / 원문품목명=" + sourceItemName
                            + " / 선택품목명=" + safe(finalItem.getItemName())
                            + " / 이름점수=" + selectedItem.nameScore()
                            + " / 옵션점수=" + selectedItem.optionScore();
                    aiUsed = true;
                }
            }
        }

        return finishItemMatch(
                finalItem,
                finalScore,
                reason,
                aiUsed,
                orderStandard,
                orderMirrorCuttingProduct
        );
    }

    /**
     * 기존 주문 데이터용 옵션 매칭 모드입니다.
     *
     * OrderItem.itemName이 없을 때만 진입하며, 원문 품목명 완전일치 및
     * 품목명 90% 가중치를 사용하지 않습니다. 기존 scoreItem 계산과
     * 기존 AI 호출 조건(97점 미만 또는 상위 후보 점수차 5점 이하)을 그대로 사용합니다.
     */
    private AmountItemMatchResult matchItemByLegacyOptions(AmountParsedOrderProduct parsed,
                                                            ItemCandidateContext candidateContext,
                                                            Boolean orderStandard,
                                                            boolean orderMirrorCuttingProduct) {
        List<ScoredItem> scored = candidateContext.candidates().stream()
                .filter(item -> item != null)
                .map(item -> {
                    int optionScore = scoreItem(parsed, item);
                    return new ScoredItem(item, optionScore, 0, optionScore);
                })
                .sorted(Comparator.comparingInt(ScoredItem::score).reversed()
                        .thenComparing(scoredItem -> safe(scoredItem.item().getItemCode())))
                .limit(25)
                .toList();
        ScoredItem best = scored.isEmpty() ? null : scored.get(0);
        if (best == null) {
            return AmountItemMatchResult.empty("품목 후보 없음");
        }

        String standardReasonPrefix = candidateContext.standardReasonPrefix();
        boolean aiUsed = false;
        String reason = standardReasonPrefix + buildLegacyItemReason(parsed, best.item(), best.score());
        int finalScore = best.score();
        AmountItemMaster finalItem = best.item();

        boolean ambiguous = scored.size() > 1
                && Math.abs(scored.get(0).score() - scored.get(1).score()) <= 5;
        if (finalScore < 97 || ambiguous) {
            Optional<V2OpenAiAmountProductMatchClient.AiProductChoice> aiChoice = aiProductMatchClient.chooseBest(
                    parsed,
                    scored.stream().map(ScoredItem::item).toList()
            );
            if (aiChoice.isPresent()) {
                V2OpenAiAmountProductMatchClient.AiProductChoice choice = aiChoice.get();
                Optional<ScoredItem> selected = scored.stream()
                        .filter(scoredItem -> same(choice.itemCode(), scoredItem.item().getItemCode())
                                || same(choice.itemName(), scoredItem.item().getItemName()))
                        .findFirst();
                if (selected.isPresent()) {
                    ScoredItem selectedItem = selected.get();
                    finalItem = selectedItem.item();
                    finalScore = Math.max(selectedItem.score(), choice.confidence());
                    reason = standardReasonPrefix
                            + "기존 옵션 매칭 모드[OrderItem.itemName 없음] / AI선택: " + choice.reason()
                            + " / 주문옵션=" + (parsed == null ? "" : parsed.displayText())
                            + " / 선택품목명=" + safe(finalItem.getItemName())
                            + " / 옵션점수=" + selectedItem.optionScore();
                    aiUsed = true;
                }
            }
        }

        return finishItemMatch(
                finalItem,
                finalScore,
                reason,
                aiUsed,
                orderStandard,
                orderMirrorCuttingProduct
        );
    }

    private AmountItemMatchResult finishItemMatch(AmountItemMaster finalItem,
                                                  int finalScore,
                                                  String reason,
                                                  boolean aiUsed,
                                                  Boolean orderStandard,
                                                  boolean orderMirrorCuttingProduct) {
        String finalReason = safe(reason);
        int boundedScore = Math.max(0, Math.min(100, finalScore));

        if (orderStandard != null && finalItem != null
                && finalItem.isStandard() != orderStandard.booleanValue()) {
            boundedScore = Math.min(boundedScore, 50);
            finalReason = finalReason + " / 규격구분 불일치: 주문=" + standardLabel(orderStandard)
                    + ", 품목=" + standardLabel(finalItem.isStandard());
        }
        if (finalItem != null
                && finalItem.isMirrorCuttingProduct() != orderMirrorCuttingProduct) {
            finalReason = finalReason + " / 거울재단구분 불일치: 주문="
                    + mirrorCuttingLabel(orderMirrorCuttingProduct)
                    + ", 품목=" + mirrorCuttingLabel(finalItem.isMirrorCuttingProduct());
        }

        return new AmountItemMatchResult(
                finalItem,
                boundedScore,
                level(boundedScore),
                finalReason,
                aiUsed
        );
    }

    private AmountParsedOrderProduct withProductName(AmountParsedOrderProduct parsed,
                                                      String productName) {
        if (parsed == null) {
            return null;
        }
        return new AmountParsedOrderProduct(
                parsed.orderId(),
                parsed.category(),
                parsed.series(),
                safe(productName),
                parsed.color(),
                parsed.sizeText(),
                parsed.width(),
                parsed.height(),
                parsed.depth(),
                parsed.doorCount(),
                parsed.unitHint(),
                parsed.optionMap()
        );
    }

    private AmountItemMaster chooseExactNameMatch(List<AmountItemMaster> exactNameMatches,
                                                   AmountParsedOrderProduct parsed,
                                                   boolean orderMirrorCuttingProduct,
                                                   String orderCategory) {
        if (exactNameMatches == null || exactNameMatches.isEmpty()) {
            return null;
        }

        return exactNameMatches.stream()
                .sorted(Comparator
                        .comparingInt((AmountItemMaster item) ->
                                StringUtils.hasText(orderCategory) && matchesOrderCategory(orderCategory, item) ? 0 : 1)
                        .thenComparingInt((AmountItemMaster item) ->
                                item.isMirrorCuttingProduct() == orderMirrorCuttingProduct ? 0 : 1)
                        .thenComparing(
                                Comparator.comparingInt((AmountItemMaster item) -> scoreItem(parsed, item)).reversed())
                        .thenComparing(item -> safe(item.getItemCode())))
                .findFirst()
                .orElse(exactNameMatches.get(0));
    }

    private ScoredItem scoreStoredItemNameCandidate(String sourceItemName,
                                                    AmountParsedOrderProduct parsed,
                                                    AmountItemMaster item) {
        int optionScore = scoreItem(parsed, item);
        int nameScore = V2AmountTextNormalizer.similarity100(sourceItemName, item.getItemName());
        int combinedScore = Math.round(nameScore * 0.90f + optionScore * 0.10f);
        return new ScoredItem(
                item,
                Math.max(0, Math.min(100, combinedScore)),
                Math.max(0, Math.min(100, nameScore)),
                optionScore
        );
    }

    private int scoreItem(AmountParsedOrderProduct parsed, AmountItemMaster item) {
        String itemName = V2AmountTextNormalizer.compact(item.getItemName());
        String itemSpec = V2AmountTextNormalizer.compact(item.getSpecification());
        String unit = V2AmountTextNormalizer.compact(item.getUnit());
        String categoryName = V2AmountTextNormalizer.compact(item.getCategoryName());
        String middleCategoryName = V2AmountTextNormalizer.compact(item.getMiddleCategoryName());
        String all = itemName + itemSpec + unit + categoryName + middleCategoryName;

        int score = 0;
        String product = V2AmountTextNormalizer.compact(parsed.productName());
        String series = V2AmountTextNormalizer.compact(parsed.series());
        String color = V2AmountTextNormalizer.compact(parsed.color());
        String category = V2AmountTextNormalizer.compact(parsed.category());

        if (StringUtils.hasText(product)) {
            score += Math.round(V2AmountTextNormalizer.similarity100(product, item.getItemName()) * 0.30f);
            if (itemName.contains(product) || product.contains(itemName)) {
                score += 10;
            }
        }
        if (StringUtils.hasText(category)) {
            int categoryScore = Math.max(
                    V2AmountTextNormalizer.similarity100(category, item.getCategoryName()),
                    V2AmountTextNormalizer.similarity100(category, item.getUnit())
            );
            score += Math.round(categoryScore * 0.12f);
            if (categoryName.contains(category) || all.contains(category)) {
                score += 8;
            }
        }
        if (StringUtils.hasText(series)) {
            int seriesScore = Math.max(
                    V2AmountTextNormalizer.similarity100(series, item.getMiddleCategoryName()),
                    V2AmountTextNormalizer.similarity100(series, item.getItemName())
            );
            score += Math.round(seriesScore * 0.14f);
            if (middleCategoryName.contains(series) || all.contains(series)) {
                score += 12;
            }
        }
        if (StringUtils.hasText(color) && all.contains(color)) {
            score += 16;
        }
        if (parsed.width() != null) {
            String width = String.valueOf(parsed.width());
            if (all.contains(width)) {
                score += 18;
            }
        }
        if (parsed.height() != null && itemSpec.contains(String.valueOf(parsed.height()))) {
            score += 8;
        }
        if (parsed.depth() != null && itemSpec.contains(String.valueOf(parsed.depth()))) {
            score += 5;
        }
        if (parsed.doorCount() != null) {
            String door = parsed.doorCount() + "도어";
            if (all.contains(V2AmountTextNormalizer.compact(door)) || (parsed.doorCount() == 1 && all.contains("원도어"))) {
                score += 10;
            }
        }
        if (StringUtils.hasText(parsed.sizeText())) {
            score += Math.round(V2AmountTextNormalizer.similarity100(parsed.sizeText(), item.getSpecification()) * 0.08f);
        }
        return Math.max(0, Math.min(100, score));
    }

    private String buildStoredItemNameReason(AmountParsedOrderProduct parsed,
                                             String sourceItemName,
                                             AmountItemMaster item,
                                             int score,
                                             int nameScore,
                                             int optionScore) {
        return "원문 품목명 매칭 모드 / 원문품목명[" + safe(sourceItemName) + "] ↔ 품목["
                + value(item, AmountItemMaster::getItemName)
                + " / 대분류=" + value(item, AmountItemMaster::getCategoryName)
                + " / 중분류=" + value(item, AmountItemMaster::getMiddleCategoryName)
                + " / 규격구분=" + (item != null ? standardLabel(item.isStandard()) : "")
                + " / 사이즈=" + value(item, AmountItemMaster::getSpecification)
                + " / 단위=" + value(item, AmountItemMaster::getUnit)
                + "], 최종점수=" + score
                + ", 이름점수=" + nameScore
                + ", 옵션점수=" + optionScore
                + ", 주문옵션=" + (parsed == null ? "" : parsed.displayText());
    }

    private String buildLegacyItemReason(AmountParsedOrderProduct parsed,
                                         AmountItemMaster item,
                                         int score) {
        return "기존 옵션 매칭 모드[OrderItem.itemName 없음] / 주문["
                + (parsed == null ? "" : parsed.displayText())
                + "] ↔ 품목["
                + value(item, AmountItemMaster::getItemName)
                + " / 대분류=" + value(item, AmountItemMaster::getCategoryName)
                + " / 중분류=" + value(item, AmountItemMaster::getMiddleCategoryName)
                + " / 규격구분=" + (item != null ? standardLabel(item.isStandard()) : "")
                + " / 사이즈=" + value(item, AmountItemMaster::getSpecification)
                + " / 단위=" + value(item, AmountItemMaster::getUnit)
                + "], 옵션점수=" + score;
    }

    private Money resolveProductMoney(Order order, int qty) {
        // 저장 금액은 기존 등록/수정 흐름에서 양수로 보관될 수 있습니다.
        // 단가와 금액 크기를 먼저 계산한 뒤 회수 수량의 부호를 전표 금액에 적용합니다.
        // BigDecimal로 절댓값을 구해 Integer.MIN_VALUE 수량에서도 오버플로를 피합니다.
        BigDecimal quantityMagnitude = BigDecimal.valueOf(qty).abs().max(BigDecimal.ONE);
        BigDecimal supply = money(order.getSupplyPrice());
        BigDecimal total = money(order.getTotalAmount());
        BigDecimal unitPrice = money(order.getProductCost());

        if (supply.signum() <= 0 && unitPrice.signum() > 0) {
            supply = unitPrice.multiply(quantityMagnitude);
        }
        // 품목 마스터는 품목 코드/명칭 매칭에만 사용합니다. 주문에 저장된
        // 단가/공급가/합계가 모두 0원이면 AS·무상 주문이므로 0원을 유지합니다.
        // 합계만 남아 있는 과거 데이터는 OrderUpdateService와 동일하게 역산합니다.
        if (supply.signum() <= 0 && total.signum() > 0) {
            supply = total.divide(new BigDecimal("1.1"), 0, RoundingMode.HALF_UP);
        }
        if (unitPrice.signum() <= 0) {
            unitPrice = supply.divide(quantityMagnitude, 0, RoundingMode.HALF_UP);
        }

        BigDecimal vat;
        if (total.signum() > 0 && supply.signum() > 0 && total.compareTo(supply) >= 0) {
            vat = total.subtract(supply);
        } else {
            vat = supply.multiply(BigDecimal.valueOf(0.1)).setScale(0, RoundingMode.HALF_UP);
            total = supply.add(vat);
        }
        if (qty < 0) {
            supply = supply.negate();
            vat = vat.negate();
            total = total.negate();
        }
        return new Money(unitPrice, supply, vat, total);
    }

    private void writeWorkbook(List<TaskVoucherBlock> blocks,
                               List<AmountCustomerMaster> customers,
                               List<AmountItemMaster> items,
                               VoucherFilterSummary filterSummary,
                               HttpServletResponse response) throws IOException {
        try (Workbook workbook = new XSSFWorkbook()) {
            Map<String, CellStyle> styles = createStyles(workbook);
            Sheet sheet = workbook.createSheet("매입매출");
            Sheet customerSheet = workbook.createSheet("거래처");
            Sheet itemSheet = workbook.createSheet("제품");
            Sheet infoSheet = workbook.createSheet("설명");

            sheet.setDefaultRowHeightInPoints(18);
            customerSheet.setDefaultRowHeightInPoints(18);
            itemSheet.setDefaultRowHeightInPoints(18);
            infoSheet.setDefaultRowHeightInPoints(18);

            writeReferenceSheets(customerSheet, itemSheet, infoSheet, customers, items, styles);
            writeMainSheet(sheet, blocks, filterSummary, styles);
            workbook.setForceFormulaRecalculation(true);

            String filename = "전산입력용_매출전표_" + LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE) + ".xlsx";
            String encoded = URLEncoder.encode(filename, StandardCharsets.UTF_8).replace("+", "%20");
            response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
            response.setHeader("Content-Disposition", "attachment; filename*=UTF-8''" + encoded);
            try (ServletOutputStream os = response.getOutputStream()) {
                workbook.write(os);
                os.flush();
            }
        }
    }

    private void writeMainSheet(Sheet sheet,
                                List<TaskVoucherBlock> blocks,
                                VoucherFilterSummary filterSummary,
                                Map<String, CellStyle> styles) {
        Row title = sheet.createRow(0);
        title.setHeightInPoints(18);
        cell(title, 2, "매입매출전표품목내역입력", styles.get("title"));

        Row filterRow = sheet.createRow(1);
        filterRow.setHeightInPoints(36);
        cell(filterRow, 0,
                filterSummary != null ? filterSummary.displayText() : "조회조건: 전체",
                styles.get("filter"));
        sheet.addMergedRegion(new CellRangeAddress(1, 1, 0, 26));

        Row resultCountRow = sheet.createRow(2);
        resultCountRow.setHeightInPoints(20);
        cell(resultCountRow, 0,
                "검색 결과 주문 " + (filterSummary != null ? filterSummary.resultCount() : 0) + "건",
                styles.get("filter"));
        sheet.addMergedRegion(new CellRangeAddress(2, 2, 0, 26));

        Row note = sheet.createRow(17);
        note.setHeightInPoints(62);
        cell(note, 0, "구분코드참고:\n\n1.매출\n2.매입\n3.매출환입\n4.매입환출\n5.고정자산", styles.get("note"));
        cell(note, 3, "유형코드참고:\n\n1.과세\n2.영세\n3.면세", styles.get("note"));
        cell(note, 5, "결제장부코드참고:\n\n1.현금\n2.예금\n3.외상\n4.카드\n5.어음", styles.get("note"));
        BigDecimal total = blocks.stream().map(TaskVoucherBlock::taskTotal).reduce(BigDecimal.ZERO, BigDecimal::add);
        cell(note, 8, "합계금액\n" + total.setScale(0, RoundingMode.HALF_UP).toPlainString(), styles.get("note"));

        String[] headers = {"거래일\n(예:2014-10-23)", "구분", "코드", "거래처명", "유형", "적요", "결제\n장부", "은행/카드\n코드", "거래금액", "품목코드", "품목명", "규격", "단위", "수량", "단가", "공급가", "부가세", "합계금액", "창고번호", "창고명", "원산지코드", "조달청식별코드", "매칭상태", "비고", "매칭점수", "옵션", "바이트"};
        Row header = sheet.createRow(18);
        header.setHeightInPoints(24);
        for (int i = 0; i < headers.length; i++) {
            cell(header, i, headers[i], styles.get("header"));
            sheet.setColumnWidth(i, switch (i) {
                case 3, 10, 23 -> 9000;
                case 25 -> 14000;
                case 11 -> 6500;
                case 0 -> 4800;
                case 26 -> 3200;
                default -> 4200;
            });
        }

        int rowIndex = 19;
        for (TaskVoucherBlock block : blocks) {
            boolean first = true;
            for (VoucherLine line : block.lines()) {
                Row row = sheet.createRow(rowIndex++);
                writeVoucherRow(row, line, first, block.taskTotal(), styles);
                first = false;
            }
        }
    }

    private void writeVoucherRow(Row row, VoucherLine line, boolean firstInTask, BigDecimal taskTotal, Map<String, CellStyle> styles) {
        row.setHeightInPoints(18);
        CellStyle base = styles.get("body");
        CellStyle money = styles.get("money");
        CellStyle itemStyle = line.addressLine()
                ? base
                : switch (line.itemMatch().level()) {
                    case "EXACT" -> styles.get("itemExact");
                    case "PARTIAL" -> styles.get("itemPartial");
                    default -> styles.get("itemReview");
                };
        CellStyle customerStyle = switch (line.customerMatch().level()) {
            case "EXACT" -> styles.get("itemExact");
            case "PARTIAL" -> styles.get("itemPartial");
            default -> styles.get("itemReview");
        };

        // 각 품목/비용행을 독립적으로 확인할 수 있도록 거래정보를 반복합니다.
        // 주소 보조행과 거래금액의 그룹별 1회 출력은 기존 전표 구조를 유지합니다.
        boolean showTransactionHeader = firstInTask || !line.addressLine();
        cell(row, 0, showTransactionHeader ? line.transactionDate().format(YMD) : "", base);
        cell(row, 1, showTransactionHeader ? SALES_DIVISION_CODE : "", base);
        cell(row, 2, showTransactionHeader ? value(line.customerMatch().customer(), AmountCustomerMaster::getCustomerCode) : "", customerStyle);
        cell(row, 3, showTransactionHeader ? line.companyName() : "", customerStyle);
        cell(row, 4, showTransactionHeader ? TAX_TYPE_CODE : "", base);
        cell(row, 5, "", base);
        cell(row, 6, "", base);
        cell(row, 7, "", base);
        numeric(row, 8, firstInTask ? taskTotal : null, money);
        cell(row, 9, line.addressLine() ? "" : line.itemCode(), itemStyle);
        cell(row, 10, line.itemName(), itemStyle);
        cell(row, 11, line.addressLine() ? "" : line.specification(), itemStyle);
        cell(row, 12, line.addressLine() ? "" : line.unit(), itemStyle);

        if (line.addressLine()) {
            cell(row, 13, "", base);
            cell(row, 14, "", money);
            numeric(row, 15, BigDecimal.ZERO, money);
            numeric(row, 16, BigDecimal.ZERO, money);
            numeric(row, 17, BigDecimal.ZERO, money);
        } else {
            numeric(row, 13, BigDecimal.valueOf(line.quantity()), base);
            numeric(row, 14, line.unitPrice(), money);
            numeric(row, 15, line.supply(), money);
            numeric(row, 16, line.vat(), money);
            numeric(row, 17, line.total(), money);
        }

        cell(row, 18, "", base);
        cell(row, 19, "", base);
        cell(row, 20, "", base);
        cell(row, 21, line.addressLine() ? "" : value(line.itemMatch().item(), AmountItemMaster::getProcurementIdentifierCode), base);
        cell(row, 22, line.addressLine() ? "ADDRESS" : line.itemMatch().level(), itemStyle);
        cell(row, 23, line.memo(), base);
        if (line.addressLine()) {
            cell(row, 24, "", base);
        } else {
            numeric(row, 24, BigDecimal.valueOf(Math.min(line.itemMatch().score(), line.customerMatch().score())), base);
        }

        String optionText = line.addressLine() || line.chargeLine() ? "" : safe(line.optionText());
        cell(row, 25, optionText, styles.get("option"));
        formula(row, 26, "LENB(" + excelCellRef(row, 25) + ")", base);
    }

    private void writeReferenceSheets(Sheet customerSheet, Sheet itemSheet, Sheet infoSheet,
                                      List<AmountCustomerMaster> customers, List<AmountItemMaster> items,
                                      Map<String, CellStyle> styles) {
        Row ch = customerSheet.createRow(0);
        ch.setHeightInPoints(20);
        cell(ch, 0, "거래처명", styles.get("header"));
        cell(ch, 1, "코드", styles.get("header"));
        int rowIndex = 1;
        for (AmountCustomerMaster customer : customers) {
            Row row = customerSheet.createRow(rowIndex++);
            row.setHeightInPoints(18);
            cell(row, 0, customer.getCustomerName(), styles.get("body"));
            cell(row, 1, customer.getCustomerCode(), styles.get("body"));
        }
        customerSheet.setColumnWidth(0, 10000);
        customerSheet.setColumnWidth(1, 4000);

        Row ih = itemSheet.createRow(0);
        ih.setHeightInPoints(20);
        cell(ih, 0, "품목명", styles.get("header"));
        cell(ih, 1, "코드", styles.get("header"));
        cell(ih, 2, "대분류", styles.get("header"));
        cell(ih, 3, "중분류", styles.get("header"));
        cell(ih, 4, "규격구분", styles.get("header"));
        cell(ih, 5, "거울재단", styles.get("header"));
        cell(ih, 6, "사이즈", styles.get("header"));
        rowIndex = 1;
        for (AmountItemMaster item : items) {
            Row row = itemSheet.createRow(rowIndex++);
            row.setHeightInPoints(18);
            cell(row, 0, item.getItemName(), styles.get("body"));
            cell(row, 1, item.getItemCode(), styles.get("body"));
            cell(row, 2, item.getCategoryName(), styles.get("body"));
            cell(row, 3, item.getMiddleCategoryName(), styles.get("body"));
            cell(row, 4, standardLabel(item.isStandard()), styles.get("body"));
            cell(row, 5, item.isMirrorCuttingProduct() ? "재단필요" : "", styles.get("body"));
            cell(row, 6, item.getSpecification(), styles.get("body"));
        }
        itemSheet.setColumnWidth(0, 12000);
        itemSheet.setColumnWidth(1, 4000);
        itemSheet.setColumnWidth(2, 6000);
        itemSheet.setColumnWidth(3, 6000);
        itemSheet.setColumnWidth(4, 4000);
        itemSheet.setColumnWidth(5, 4000);
        itemSheet.setColumnWidth(6, 6500);

        Row row = infoSheet.createRow(0);
        row.setHeightInPoints(18);
        cell(row, 0, "검정/무채색: 97점 이상 정확 매칭, 주황: 51~96점 부분 매칭, 빨강: 50점 이하 재검토 필요", styles.get("body"));
        Row row2 = infoSheet.createRow(1);
        row2.setHeightInPoints(18);
        cell(row2, 0, "비용 품목: 운임비와 포장비를 품목 마스터에서 각각 매칭해 Task 마지막에 별도 행으로 출력합니다. 각 실제 Order 금액이 0원보다 클 때만 출력하며, 같은 Task에 중복 저장된 값은 비용별 양수 최대값 1회만 사용합니다. 주소 보조행은 비용 유무와 무관하게 각 출고일의 Task별로 출력합니다. 미배송·택배는 제외하며, 직배송은 일반주소, 그 외는 현장주소 우선(없으면 일반주소)으로 출력합니다.", styles.get("body"));
        Row row3 = infoSheet.createRow(2);
        row3.setHeightInPoints(18);
        cell(row3, 0, "모든 품목행에 거래일·구분·거래처 코드·거래처명·유형을 표시합니다. 거래금액은 출고일/거래처 묶음의 첫 행에만 표시합니다. 회수 품목은 저장된 음수 수량을 유지하고 단가는 양수, 공급가·부가세·합계금액은 음수로 표시합니다. 제품 금액은 Order 저장값을 기준으로 하며, 0원 주문을 품목 마스터 판매가로 대체하지 않습니다.", styles.get("body"));
        infoSheet.setColumnWidth(0, 28000);
    }

    private Map<String, CellStyle> createStyles(Workbook workbook) {
        Map<String, CellStyle> styles = new LinkedHashMap<>();
        Font normal = workbook.createFont();
        normal.setFontHeightInPoints((short) 9);

        Font bold = workbook.createFont();
        bold.setBold(true);
        bold.setFontHeightInPoints((short) 9);

        CellStyle title = workbook.createCellStyle();
        title.setFont(bold);
        title.setAlignment(HorizontalAlignment.CENTER);
        title.setVerticalAlignment(VerticalAlignment.CENTER);
        styles.put("title", title);

        CellStyle header = workbook.createCellStyle();
        header.setFont(bold);
        header.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
        header.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        header.setAlignment(HorizontalAlignment.CENTER);
        header.setVerticalAlignment(VerticalAlignment.CENTER);
        header.setWrapText(true);
        border(header);
        styles.put("header", header);

        CellStyle filter = workbook.createCellStyle();
        filter.setFont(normal);
        filter.setWrapText(true);
        filter.setVerticalAlignment(VerticalAlignment.CENTER);
        styles.put("filter", filter);

        CellStyle body = workbook.createCellStyle();
        body.setFont(normal);
        body.setVerticalAlignment(VerticalAlignment.CENTER);
        body.setWrapText(false);
        border(body);
        styles.put("body", body);

        CellStyle money = workbook.createCellStyle();
        money.cloneStyleFrom(body);
        money.setDataFormat(workbook.createDataFormat().getFormat("#,##0"));
        styles.put("money", money);

        CellStyle note = workbook.createCellStyle();
        note.cloneStyleFrom(body);
        note.setWrapText(true);
        note.setVerticalAlignment(VerticalAlignment.CENTER);
        styles.put("note", note);

        CellStyle option = workbook.createCellStyle();
        option.cloneStyleFrom(body);
        option.setWrapText(true);
        option.setVerticalAlignment(VerticalAlignment.CENTER);
        styles.put("option", option);

        CellStyle exact = workbook.createCellStyle();
        exact.cloneStyleFrom(body);
        styles.put("itemExact", exact);

        CellStyle partial = workbook.createCellStyle();
        partial.cloneStyleFrom(body);
        partial.setFillForegroundColor(IndexedColors.LIGHT_ORANGE.getIndex());
        partial.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        styles.put("itemPartial", partial);

        CellStyle review = workbook.createCellStyle();
        review.cloneStyleFrom(body);
        review.setFillForegroundColor(IndexedColors.ROSE.getIndex());
        review.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        styles.put("itemReview", review);
        return styles;
    }

    private void border(CellStyle style) {
        style.setBorderTop(BorderStyle.THIN);
        style.setBorderBottom(BorderStyle.THIN);
        style.setBorderLeft(BorderStyle.THIN);
        style.setBorderRight(BorderStyle.THIN);
    }

    private void cell(Row row, int col, String value, CellStyle style) {
        Cell cell = row.createCell(col);
        cell.setCellValue(value == null ? "" : value);
        if (style != null) {
            cell.setCellStyle(style);
        }
    }

    private void formula(Row row, int col, String formula, CellStyle style) {
        Cell cell = row.createCell(col);
        cell.setCellFormula(formula);
        if (style != null) {
            cell.setCellStyle(style);
        }
    }

    private String excelCellRef(Row row, int col) {
        return CellReference.convertNumToColString(col) + (row.getRowNum() + 1);
    }

    private void numeric(Row row, int col, BigDecimal value, CellStyle style) {
        Cell cell = row.createCell(col);
        if (value != null) {
            cell.setCellValue(value.setScale(0, RoundingMode.HALF_UP).doubleValue());
        }
        if (style != null) {
            cell.setCellStyle(style);
        }
    }

    private Comparator<Order> buildTaskOrderComparator(String sortField, String sortDir) {
        boolean desc = "desc".equalsIgnoreCase(sortDir);
        Comparator<Order> comparator = switch (sortField == null ? "" : sortField) {
            case "agencyName", "companyName" -> Comparator
                    .comparing((Order o) -> safe(() -> o.getTask().getRequestedBy().getCompany().getCompanyName()), Comparator.nullsLast(String::compareTo))
                    .thenComparing(o -> resolveTaskCreatedAt(o.getTask()), Comparator.nullsLast(LocalDateTime::compareTo))
                    .thenComparing(this::resolveTaskId, Comparator.nullsLast(Long::compareTo))
                    .thenComparing(Order::getId, Comparator.nullsLast(Long::compareTo));
            case "preferredDeliveryDate" -> Comparator
                    .comparing(Order::getPreferredDeliveryDate, Comparator.nullsLast(LocalDateTime::compareTo))
                    .thenComparing(this::resolveTaskId, Comparator.nullsLast(Long::compareTo))
                    .thenComparing(Order::getId, Comparator.nullsLast(Long::compareTo));
            default -> Comparator
                    .comparing((Order o) -> safe(() -> o.getTask().getRequestedBy().getCompany().getCompanyName()), Comparator.nullsLast(String::compareTo))
                    .thenComparing(o -> resolveTaskCreatedAt(o.getTask()), Comparator.nullsLast(LocalDateTime::compareTo))
                    .thenComparing(this::resolveTaskId, Comparator.nullsLast(Long::compareTo))
                    .thenComparing(Order::getId, Comparator.nullsLast(Long::compareTo));
        };
        return desc && ("preferredDeliveryDate".equals(sortField)) ? comparator.reversed() : comparator;
    }

	private Comparator<Order> buildVoucherDispatchDateComparator(String sortField, String sortDir) {
		Comparator<LocalDate> dateComparator = "desc".equalsIgnoreCase(sortDir)
				&& "preferredDeliveryDate".equals(sortField)
				? Comparator.nullsLast(Comparator.reverseOrder())
				: Comparator.nullsLast(Comparator.naturalOrder());

		return Comparator
				.comparing(this::resolveVoucherTransactionDate, dateComparator)
				.thenComparing(order -> {
					Company company = resolveCompany(order);
					return company != null ? safe(company.getCompanyName()) : "";
				}, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER))
				.thenComparing(this::resolveTaskId, Comparator.nullsLast(Long::compareTo))
				.thenComparing(Order::getId, Comparator.nullsLast(Long::compareTo));
	}

	private LocalDate resolveVoucherTransactionDate(Order order) {
		if (order != null && order.getPreferredDeliveryDate() != null) {
			return order.getPreferredDeliveryDate().toLocalDate();
		}
		if (order != null && order.getTask() != null && order.getTask().getCreatedAt() != null) {
			return order.getTask().getCreatedAt().toLocalDate();
		}
		if (order != null && order.getCreatedAt() != null) {
			return order.getCreatedAt().toLocalDate();
		}
		return LocalDate.now();
	}

	private boolean isDirectDeliveryOrder(Order order) {
		return order != null
				&& order.getDeliveryMethod() != null
				&& V2DeliveryMethodAssignmentPolicy.containsKeyword(
						order.getDeliveryMethod().getMethodName(), "직배송");
	}

    private Long resolveTaskId(Order order) {
        if (order != null && order.getTask() != null && order.getTask().getId() != null) {
            return order.getTask().getId();
        }
        return order != null && order.getId() != null ? -order.getId() : Long.MIN_VALUE;
    }

    private LocalDateTime resolveTaskCreatedAt(Task task) {
        return task != null ? task.getCreatedAt() : null;
    }

    private LocalDate resolveTaskTransactionDate(Task task, List<Order> taskOrders) {
        if (task != null && task.getCreatedAt() != null) {
            return task.getCreatedAt().toLocalDate();
        }
        return taskOrders.stream()
                .map(Order::getCreatedAt)
                .filter(value -> value != null)
                .min(LocalDateTime::compareTo)
                .map(LocalDateTime::toLocalDate)
                .orElse(LocalDate.now());
    }

    private Company resolveCompany(Order order) {
        try {
            if (order != null && order.getTask() != null && order.getTask().getRequestedBy() != null) {
                return order.getTask().getRequestedBy().getCompany();
            }
        } catch (Exception ignored) {
        }
        return null;
    }


    private String resolveOrderItemName(Order order) {
        return safe(() -> order.getOrderItem().getItemName());
    }

    private Boolean resolveOrderStandard(Order order) {
        if (order == null) {
            return null;
        }
        return order.isStandard();
    }

    private String standardLabel(Boolean standard) {
        if (standard == null) {
            return "";
        }
        return standard ? "규격" : "비규격";
    }

    private String mirrorCuttingLabel(boolean mirrorCuttingProduct) {
        return mirrorCuttingProduct ? "재단필요" : "재단없음";
    }

    private int resolveQuantity(Order order) {
        if (order.getQuantity() != 0) {
            return order.getQuantity();
        }
        OrderItem item = order.getOrderItem();
        if (item != null && item.getQuantity() != 0) {
            return item.getQuantity();
        }
        return 1;
    }

    private String fallbackProductName(AmountParsedOrderProduct parsed, Order order) {
        String originalItemName = safe(() -> order.getOrderItem().getItemName());
        if (StringUtils.hasText(originalItemName)) {
            return originalItemName;
        }
        if (parsed != null && StringUtils.hasText(parsed.productName())) {
            return parsed.productName();
        }
        return safe(() -> order.getOrderItem().getProductName());
    }

    private String buildOrderOptionText(Order order) {
        String optionJson = safe(() -> order.getOrderItem().getOptionJson());
        if (!StringUtils.hasText(optionJson)) {
            return "";
        }

        try {
            Object parsed = objectMapper.readValue(optionJson, Object.class);
            String optionText = formatOnlyOptionLines(flattenOptionValue(parsed, ""));
            return StringUtils.hasText(optionText) ? optionText : "";
        } catch (Exception e) {
            String optionText = formatOnlyOptionLines(splitFormattedOptionText(optionJson));
            return StringUtils.hasText(optionText) ? optionText : "";
        }
    }

    private String formatOnlyOptionLines(List<String> lines) {
        if (lines == null || lines.isEmpty()) {
            return "";
        }

        return lines.stream()
                .map(this::safe)
                .filter(StringUtils::hasText)
                .filter(this::isOptionKeyLine)
                .collect(Collectors.joining(" / "));
    }

    private List<String> splitFormattedOptionText(String text) {
        if (!StringUtils.hasText(text)) {
            return List.of();
        }

        return java.util.Arrays.stream(text.split("\\s*/\\s*"))
                .map(this::safe)
                .filter(StringUtils::hasText)
                .toList();
    }

    private boolean isOptionKeyLine(String line) {
        if (!StringUtils.hasText(line)) {
            return false;
        }

        int colonIndex = line.indexOf(":");
        if (colonIndex < 0) {
            colonIndex = line.indexOf("：");
        }
        if (colonIndex < 0) {
            return false;
        }

        String key = line.substring(0, colonIndex).trim();

        // 중첩 JSON일 경우 예: product.옵션2
        if (key.contains(".")) {
            key = key.substring(key.lastIndexOf(".") + 1).trim();
        }

        // 배열 JSON일 경우 예: 옵션[1]
        int bracketIndex = key.indexOf("[");
        if (bracketIndex >= 0) {
            key = key.substring(0, bracketIndex).trim();
        }

        return "옵션".equals(key) || key.matches("옵션\\d+");
    }

    private List<String> flattenOptionValue(Object value, String prefix) {
        List<String> lines = new ArrayList<>();
        if (value == null) {
            return lines;
        }

        if (value instanceof Map<?, ?> map) {
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                String key = entry.getKey() == null ? "" : String.valueOf(entry.getKey()).trim();
                if (!StringUtils.hasText(key)) {
                    continue;
                }
                String nextPrefix = StringUtils.hasText(prefix) ? prefix + "." + key : key;
                Object child = entry.getValue();
                if (isSimpleOptionValue(child)) {
                    String childValue = simpleOptionValue(child);
                    if (StringUtils.hasText(childValue)) {
                        lines.add(nextPrefix + ": " + childValue);
                    }
                } else {
                    lines.addAll(flattenOptionValue(child, nextPrefix));
                }
            }
            return lines;
        }

        if (value instanceof List<?> list) {
            for (int i = 0; i < list.size(); i++) {
                String nextPrefix = StringUtils.hasText(prefix) ? prefix + "[" + (i + 1) + "]" : "[" + (i + 1) + "]";
                Object child = list.get(i);
                if (isSimpleOptionValue(child)) {
                    String childValue = simpleOptionValue(child);
                    if (StringUtils.hasText(childValue)) {
                        lines.add(nextPrefix + ": " + childValue);
                    }
                } else {
                    lines.addAll(flattenOptionValue(child, nextPrefix));
                }
            }
            return lines;
        }

        String simpleValue = simpleOptionValue(value);
        if (StringUtils.hasText(simpleValue)) {
            lines.add(StringUtils.hasText(prefix) ? prefix + ": " + simpleValue : simpleValue);
        }
        return lines;
    }

    private boolean isSimpleOptionValue(Object value) {
        return value == null
                || value instanceof String
                || value instanceof Number
                || value instanceof Boolean;
    }

    private String simpleOptionValue(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private String buildOrderMemo(Order order, AmountItemMatchResult itemMatch, AmountCustomerMatchResult customerMatch) {
        List<String> parts = new ArrayList<>();
        if (StringUtils.hasText(order.getOrderComment())) {
            parts.add(order.getOrderComment().trim());
        }
        if (StringUtils.hasText(order.getAdminMemo())) {
            parts.add(order.getAdminMemo().trim());
        }
        if (!"EXACT".equals(itemMatch.level())) {
            parts.add("품목확인:" + itemMatch.reason());
        }
        if (!"EXACT".equals(customerMatch.level())) {
            parts.add("거래처확인:" + customerMatch.reason() + ", score=" + customerMatch.score());
        }
        Boolean orderStandard = resolveOrderStandard(order);
        if (orderStandard != null && itemMatch.item() != null && itemMatch.item().isStandard() != orderStandard.booleanValue()) {
            parts.add("규격구분확인: 주문=" + standardLabel(orderStandard) + ", 품목=" + standardLabel(itemMatch.item().isStandard()));
        }
        String memo = String.join(" / ", parts);
        return memo.length() > 500 ? memo.substring(0, 500) : memo;
    }

    private String level(int score) {
        if (score >= 97) {
            return "EXACT";
        }
        if (score >= 51) {
            return "PARTIAL";
        }
        return "REVIEW";
    }

    private VoucherFilterSummary buildVoucherFilterSummary(String keyword,
                                                           Long orderIdFrom,
                                                           Long orderIdTo,
                                                           String productName,
                                                           String dateCriteria,
                                                           String startDate,
                                                           String endDate,
                                                           Long categoryId,
                                                           boolean mirrorCuttingOnly,
                                                           OrderStatus status,
                                                           Boolean standard,
                                                           int resultCount) {
        String categoryLabel = mirrorCuttingOnly
                ? "재단(거울)"
                : categoryId == null
                        ? "전체"
                        : teamCategoryRepository.findById(categoryId)
                        .map(category -> safe(category.getName()))
                        .filter(StringUtils::hasText)
                        .orElse("ID " + categoryId);

        String period;
        if ("order".equals(dateCriteria)) {
            period = "발주일 " + buildVoucherDateRangeText(startDate, endDate);
        } else if ("delivery".equals(dateCriteria)) {
            period = "출고일 " + buildVoucherDateRangeText(startDate, endDate);
        } else {
            period = "전체기간";
        }

        String displayText = String.join(" | ",
                "오더 ID: " + buildVoucherOrderIdRangeText(orderIdFrom, orderIdTo),
                "제품명: " + (StringUtils.hasText(productName) ? productName : "전체"),
                "키워드: " + (StringUtils.hasText(keyword) ? keyword : "전체"),
                "기간: " + period,
                "제품분류: " + categoryLabel,
                "발주상태: " + (status != null ? status.getLabel() : "전체"),
                "규격 여부: " + (standard == null ? "전체" : (standard ? "규격" : "비규격"))
        );

        return new VoucherFilterSummary(displayText, Math.max(0, resultCount));
    }

    private String buildVoucherOrderIdRangeText(Long orderIdFrom, Long orderIdTo) {
        if (orderIdFrom == null && orderIdTo == null) {
            return "전체";
        }
        if (orderIdFrom != null && orderIdTo != null) {
            return orderIdFrom.equals(orderIdTo)
                    ? String.valueOf(orderIdFrom)
                    : orderIdFrom + " ~ " + orderIdTo;
        }
        return orderIdFrom != null ? orderIdFrom + " 이상" : orderIdTo + " 이하";
    }

    private String buildVoucherDateRangeText(String startDate, String endDate) {
        String start = normalizeNullableText(startDate);
        String end = normalizeNullableText(endDate);
        if (start == null && end == null) {
            return "전체";
        }
        return (start != null ? start : "처음") + " ~ " + (end != null ? end : "현재");
    }

    private String normalizeNullableText(String value) {
        if (value == null) {
            return null;
        }
        String normalized = value.trim();
        return normalized.isEmpty() ? null : normalized;
    }

    private String normalizeDateCriteria(String dateCriteria) {
        if (!StringUtils.hasText(dateCriteria)) {
            return "all";
        }
        String v = dateCriteria.trim().toLowerCase(Locale.ROOT);
        return Set.of("all", "order", "delivery").contains(v) ? v : "all";
    }

    private DateRange buildDateRangeForCriteria(String dateCriteria, String startDateStr, String endDateStr) {
        if ("all".equals(normalizeDateCriteria(dateCriteria))) {
            return new DateRange(null, null);
        }
        LocalDate startDate = parseYmdOrNull(startDateStr);
        LocalDate endDate = parseYmdOrNull(endDateStr);
        LocalDateTime start = startDate == null ? null : startDate.atStartOfDay();
        LocalDateTime end = endDate == null ? null : endDate.atTime(LocalTime.MAX);
        return new DateRange(start, end);
    }

    private LocalDate parseYmdOrNull(String value) {
        if (!StringUtils.hasText(value)) {
            return null;
        }
        try {
            return LocalDate.parse(value.trim(), YMD);
        } catch (Exception e) {
            return null;
        }
    }

    private Long parsePositiveLongOrNull(String value) {
        String normalized = normalizeNullableText(value);
        if (normalized == null) {
            return null;
        }
        try {
            long parsed = Long.parseLong(normalized);
            return parsed > 0 ? parsed : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private Long parseLongOrNullAllowAll(String value) {
        if (!StringUtils.hasText(value) || "all".equalsIgnoreCase(value.trim())) {
            return null;
        }
        try {
            return Long.valueOf(value.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private OrderStatus parseOrderStatusOrNullWithDefault(String value, OrderStatus defaultValue) {
        if (!StringUtils.hasText(value) || "all".equalsIgnoreCase(value.trim())) {
            return null;
        }
        try {
            return OrderStatus.valueOf(value.trim());
        } catch (Exception e) {
            return defaultValue;
        }
    }

    private Boolean parseStandardOrNull(String value) {
        if (!StringUtils.hasText(value) || "all".equalsIgnoreCase(value.trim())) {
            return null;
        }
        if ("true".equalsIgnoreCase(value.trim())) {
            return Boolean.TRUE;
        }
        if ("false".equalsIgnoreCase(value.trim())) {
            return Boolean.FALSE;
        }
        return null;
    }

    private BigDecimal money(int value) {
        return BigDecimal.valueOf(value).abs();
    }

    private boolean same(String a, String b) {
        return V2AmountTextNormalizer.compact(a).equals(V2AmountTextNormalizer.compact(b));
    }

    private String digitsOnly(String value) {
        if (!StringUtils.hasText(value)) {
            return "";
        }
        return value.replaceAll("[^0-9]", "");
    }

    private <T> String value(T target, Function<T, String> getter) {
        if (target == null) {
            return "";
        }
        try {
            String value = getter.apply(target);
            return value == null ? "" : value.trim();
        } catch (Exception e) {
            return "";
        }
    }

    private String safe(String value) {
        return value == null ? "" : value.trim();
    }

    private String safe(SafeSupplier supplier) {
        try {
            String value = supplier.get();
            return value == null ? "" : value.trim();
        } catch (Exception e) {
            return "";
        }
    }

    @FunctionalInterface
    private interface SafeSupplier {
        String get();
    }

    private record VoucherFilterSummary(String displayText, int resultCount) {
    }

    private record DateRange(LocalDateTime start, LocalDateTime end) {
    }

    private record TaskVoucherBlock(Long taskId,
                                    LocalDate transactionDate,
                                    String companyName,
                                    AmountCustomerMatchResult customerMatch,
                                    List<VoucherLine> lines,
                                    BigDecimal taskTotal) {
    }

	private record VoucherDispatchGroupKey(
			LocalDate dispatchDate,
			String companyKey,
			String companyName
	) {
	}

    private record VoucherLine(Long taskId,
                               Long orderId,
                               boolean chargeLine,
                               boolean addressLine,
                               LocalDate transactionDate,
                               String companyName,
                               AmountCustomerMatchResult customerMatch,
                               AmountItemMatchResult itemMatch,
                               String itemCode,
                               String itemName,
                               String specification,
                               String unit,
                               int quantity,
                               BigDecimal unitPrice,
                               BigDecimal supply,
                               BigDecimal vat,
                               BigDecimal total,
                               String memo,
                               String optionText) {
    }

    private enum ChargeType {
        DELIVERY("운임비", List.of("운임비", "배송비", "화물비", "운송비")) {
            @Override
            int amount(Order order) {
                return order == null ? 0 : order.getDeliveryCost();
            }
        },
        PACKING("포장비", List.of("포장비", "포장료", "포장비용")) {
            @Override
            int amount(Order order) {
                return order == null ? 0 : order.getPackingCost();
            }
        };

        private final String itemName;
        private final List<String> aliases;

        ChargeType(String itemName, List<String> aliases) {
            this.itemName = itemName;
            this.aliases = aliases;
        }

        String itemName() {
            return itemName;
        }

        abstract int amount(Order order);

        boolean isRelatedItemName(String candidateName) {
            String compactCandidate = V2AmountTextNormalizer.compact(candidateName);
            if (!StringUtils.hasText(compactCandidate)) {
                return false;
            }
            return aliases.stream()
                    .map(V2AmountTextNormalizer::compact)
                    .anyMatch(alias -> StringUtils.hasText(alias)
                            && (compactCandidate.contains(alias) || alias.contains(compactCandidate)));
        }

        int matchScore(String candidateName) {
            if (sameCompact(itemName, candidateName)) {
                return 100;
            }
            boolean exactAlias = aliases.stream().anyMatch(alias -> sameCompact(alias, candidateName));
            if (exactAlias) {
                return 95;
            }
            int score = aliases.stream()
                    .mapToInt(alias -> V2AmountTextNormalizer.similarity100(alias, candidateName))
                    .max()
                    .orElse(0);
            return Math.min(score, 94);
        }

        private static boolean sameCompact(String left, String right) {
            return V2AmountTextNormalizer.compact(left).equals(V2AmountTextNormalizer.compact(right));
        }
    }

    private record TaskChargeAmount(int amount, Long sourceOrderId) {
    }

    private record Money(BigDecimal unitPrice, BigDecimal supply, BigDecimal vat, BigDecimal total) {
    }

    private record ItemCandidateContext(List<AmountItemMaster> candidates,
                                        String standardReasonPrefix) {
    }

    private record ScoredItem(AmountItemMaster item, int score, int nameScore, int optionScore) {
    }
}
