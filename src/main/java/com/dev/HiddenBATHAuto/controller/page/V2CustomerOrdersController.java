package com.dev.HiddenBATHAuto.controller.page;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import com.dev.HiddenBATHAuto.orderv2.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.dev.HiddenBATHAuto.orderv2.V2StorePreviewAccess;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

import java.io.IOException;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.springframework.data.domain.Page;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.server.ResponseStatusException;

import com.dev.HiddenBATHAuto.orderv2.dto.customer.CustomerPageDtos.TaskListFilter;
import com.dev.HiddenBATHAuto.orderv2.dto.customer.CustomerPageDtos.TaskListRow;
import com.dev.HiddenBATHAuto.orderv2.model.auth.City;
import com.dev.HiddenBATHAuto.orderv2.model.auth.District;
import com.dev.HiddenBATHAuto.model.auth.PrincipalDetails;
import com.dev.HiddenBATHAuto.orderv2.model.auth.Province;
import com.dev.HiddenBATHAuto.orderv2.model.task.Order;
import com.dev.HiddenBATHAuto.orderv2.model.task.OrderItem;
import com.dev.HiddenBATHAuto.orderv2.model.task.OrderStatus;
import com.dev.HiddenBATHAuto.orderv2.model.task.Task;
import com.dev.HiddenBATHAuto.orderv2.repository.catalog.auth.V2CityRepository;
import com.dev.HiddenBATHAuto.orderv2.repository.catalog.auth.V2DistrictRepository;
import com.dev.HiddenBATHAuto.orderv2.repository.catalog.auth.V2ProvinceRepository;
import com.dev.HiddenBATHAuto.orderv2.repository.order.V2OrderRepository;
import com.dev.HiddenBATHAuto.orderv2.repository.order.V2TaskRepository;
import com.dev.HiddenBATHAuto.orderv2.service.customer.V2CustomerExcelExportService;
import com.dev.HiddenBATHAuto.orderv2.service.customer.V2CustomerListViewService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.RequiredArgsConstructor;

@ConditionalOnProperty(name = "hiddenauto.order-v2.enabled", havingValue = "true")
@org.springframework.context.annotation.Conditional(com.dev.HiddenBATHAuto.orderv2.V2DevDatabase.class)
@Controller
@RequiredArgsConstructor
@RequestMapping("/customer/v2")
public class V2CustomerOrdersController {
    private final com.dev.HiddenBATHAuto.orderv2.V2OrderRecords records;

	private final V2StorePreviewAccess storePreviewAccess;
    private final V2Checkout checkout;
    private final V2CustomerChange customerChange;
    private final V2Billing billing;
    private final com.dev.HiddenBATHAuto.orderv2.V2Dashboard board;
    @PostMapping("/taskDetail/{task}/payment")
    public String paymentAction(@AuthenticationPrincipal PrincipalDetails actor,HttpSession session,@PathVariable long task,
            @RequestParam String token,@RequestParam String action,@RequestParam(required=false) List<Long> ids,
            @RequestParam(required=false) String payer,@RequestParam(required=false) String reason,RedirectAttributes flash){
        storePreviewAccess.check(session,token);
        long co=storePreviewAccess.company(actor);
        try{
            switch(action){
                case "request","full" -> {
                    if("request".equals(action)&&(ids==null||ids.isEmpty()))throw new IllegalArgumentException("입금 대상을 선택해 주세요.");
                    billing.request(co,task,"full".equals(action)?null:ids,payer,actor.getId());
                }
                case "all","cancel","modify" -> customerChange.submit(co,task,ids,actor,action,reason);
                default -> throw new IllegalArgumentException("요청을 확인해 주세요.");
            }
            flash.addFlashAttribute("notice","처리했습니다. 입금된 발주의 취소 및 변경 신청은 관리자 검토 후 처리됩니다.");
        }catch(IllegalArgumentException e){flash.addFlashAttribute("notice",e.getMessage());}
        return "redirect:/customer/v2/taskDetail/"+task;
    }

    @PostMapping("/checkout")
    @ResponseBody
    public ResponseEntity<?> place(@AuthenticationPrincipal PrincipalDetails actor,HttpSession session,
            @RequestHeader("X-Store-Token") String token,@RequestBody V2Checkout.Submit request) {
        storePreviewAccess.check(session,token);
        try {
            return ResponseEntity.ok(checkout.submit(actor,storePreviewAccess.company(actor),request));
        } catch(com.dev.HiddenBATHAuto.storefront.checkout.V2StorePreviewService.Changed e){
            return ResponseEntity.status(409).body(Map.of("message","구성이나 금액이 변경되었습니다. 배송비를 다시 확인해 주세요."));
        } catch(IllegalArgumentException e){
            return ResponseEntity.badRequest().body(Map.of("message",Objects.toString(e.getMessage(),"발주 정보를 확인해 주세요.")));
        } catch(ArithmeticException | org.springframework.dao.DataAccessException e){
            return ResponseEntity.status(409).body(Map.of("message","발주 금액 또는 저장 상태를 확인해 주세요. 다시 시도하기 전에 발주 내역을 확인해 주세요."));
        }
    }

    @PostMapping("/orderDetail/{id}/change")
    public String change(@AuthenticationPrincipal PrincipalDetails actor,HttpSession session,@PathVariable long id,
            @RequestParam String token,@RequestParam String action,@RequestParam(required=false) String name,
            @RequestParam(required=false) String phone,@RequestParam(required=false) String detail,
            @RequestParam(required=false) LocalDate date,RedirectAttributes flash) {
        storePreviewAccess.check(session,token);
        try {
            customerChange.change(storePreviewAccess.company(actor),actor,id,action,name,phone,detail,date);
            flash.addFlashAttribute("notice","변경 사항을 반영했습니다.");
        } catch(IllegalArgumentException e){flash.addFlashAttribute("notice",e.getMessage());}
        return "redirect:/customer/v2/orderDetail/"+id;
    }

    private final com.dev.HiddenBATHAuto.orderv2.V2OrderOptions options;

    @org.springframework.web.bind.annotation.PostMapping("/cart-options")
    @ResponseBody
    public ResponseEntity<?> cartOptions(@AuthenticationPrincipal PrincipalDetails principal,
            jakarta.servlet.http.HttpSession session,
            @org.springframework.web.bind.annotation.RequestHeader("X-Store-Token") String token,
            @org.springframework.web.bind.annotation.RequestBody com.dev.HiddenBATHAuto.storefront.checkout.V2StorePreviewService.Item item) {
        storePreviewAccess.check(session,token);
        try {
            return ResponseEntity.ok(options.preview(storePreviewAccess.company(principal),item));
        } catch (com.dev.HiddenBATHAuto.storefront.checkout.V2StorePreviewService.Changed |
                IllegalArgumentException | IllegalStateException | java.util.NoSuchElementException ex) {
            return ResponseEntity.status(409).build();
        }
    }

    // Applies to every handler, including XLSX and region lookups.
    @ModelAttribute
    public void requireStoreAccount(@AuthenticationPrincipal PrincipalDetails principal,
            HttpServletResponse response) {
        response.setHeader("Cache-Control", "private, no-store");
        storePreviewAccess.company(principal);
    }

	private final V2TaskRepository taskRepository;
	private final V2OrderRepository orderRepository;
	private final ObjectMapper objectMapper;
	private final V2ProvinceRepository provinceRepository;
	private final V2CityRepository cityRepository;
	private final V2DistrictRepository districtRepository;
	private final V2CustomerListViewService customerListViewService;
	private final V2CustomerExcelExportService customerExcelExportService;
	
	@GetMapping("/taskList")
	public String taskList(jakarta.servlet.http.HttpSession session, @AuthenticationPrincipal PrincipalDetails principal,
			@ModelAttribute TaskListFilter filter,
			Model model) {

		Long companyId = storePreviewAccess.company(principal);
        board.customer(model,companyId,null);
        model.addAttribute("cartUser",companyId+":"+principal.getId());
        model.addAttribute("cartToken",storePreviewAccess.token(session));
		if (filter.getDateType() == null || filter.getDateType().isBlank()) {
			filter.setDateType("delivery");
		}
		filter.setPage(customerListViewService.normalizePage(filter.getPage()));
		filter.setSize(customerListViewService.normalizePageSize(filter.getSize()));

		Page<TaskListRow> taskPage = customerListViewService.searchTaskList(companyId, filter);

		model.addAttribute("taskPage", taskPage);
        model.addAttribute("searchChangeGroups", customerListViewService.searchChangeNotices(companyId, filter));
        model.addAttribute("searchActive", com.dev.HiddenBATHAuto.orderv2.service.customer.V2CustomerOrderSearch.active(filter));
		model.addAttribute("filter", filter);
		model.addAttribute("orderStatuses", OrderStatus.values());
		model.addAttribute("selectedOrderStatusLabel", resolveOrderStatusLabel(filter.getStatus()));
		model.addAttribute("taskCategories", List.of("상부장", "하부장", "슬라이드장", "거울", "플랩장", "LED거울"));
		addPaginationModel(model, taskPage);
		addRegionSelectionModel(model, filter.getProvinceId(), filter.getCityId());

		return "front/customer/v2/taskList";
	}

	@GetMapping("/taskList/excel")
	@ResponseBody
	public ResponseEntity<byte[]> taskListExcel(@AuthenticationPrincipal PrincipalDetails principal,
			@ModelAttribute TaskListFilter filter) {

		Long companyId = storePreviewAccess.company(principal);
		if (filter.getDateType() == null || filter.getDateType().isBlank()) {
			filter.setDateType("delivery");
		}
		filter.setPage(0);
		filter.setSize(customerListViewService.normalizePageSize(filter.getSize()));

		List<TaskListRow> rows = customerListViewService.searchTaskListAll(companyId, filter);
		List<String> filterDescriptions = customerListViewService.describeTaskFilters(filter, rows.size());
		byte[] workbook = customerExcelExportService.buildTaskListWorkbook(rows, filterDescriptions);

		return excelResponse("task_list_" + LocalDate.now() + ".xlsx", workbook);
	}

	@GetMapping("/taskDetail/{taskId}")
	public String taskDetail(HttpSession session,@PathVariable Long taskId, @AuthenticationPrincipal PrincipalDetails principal,
			Model model) {
		Task task = taskRepository.findById(taskId)
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));

		if (!owns(task, storePreviewAccess.company(principal))) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND);
		}

		List<Order> taskOrders = task.getOrders() == null ? List.of() : task.getOrders().stream()
				.filter(Objects::nonNull)
				.sorted(Comparator.comparing(Order::getId, Comparator.nullsLast(Long::compareTo)))
				.toList();
		if (taskOrders.isEmpty()) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND);
		}

		board.customer(model,storePreviewAccess.company(principal),taskId);
        model.addAttribute("paymentToken",storePreviewAccess.token(session));
        model.addAttribute("canSelect",billing.selection());
        var detailBills=billing.byTask(storePreviewAccess.company(principal),taskId);
        for (Order order : taskOrders) {
            prepareOrderOptionMap(order,detailBills.get(order.getId()));
		}

		model.addAttribute("task", task);
		model.addAttribute("taskOrders", taskOrders);
        model.addAttribute("bills",detailBills.values().stream().sorted(java.util.Comparator.comparingLong(V2Billing.Bill::id)).toList());
		model.addAttribute("taskSummary", customerListViewService.buildTaskListRow(task));
		return "front/customer/v2/taskDetail";
	}

	@org.springframework.web.bind.annotation.PostMapping("/orderDetail/{orderId}/return")
    public String requestReturn(@PathVariable long orderId, @AuthenticationPrincipal PrincipalDetails principal,
            jakarta.servlet.http.HttpSession session, @org.springframework.web.bind.annotation.RequestParam String token,
            @org.springframework.web.bind.annotation.RequestParam String reason) {
        storePreviewAccess.check(session,token);
        records.request(orderId,storePreviewAccess.company(principal),principal.getId(),reason);
        return "redirect:/customer/v2/orderDetail/"+orderId;
    }

    @GetMapping("/orderDetail/{orderId}")
	public String orderDetail(jakarta.servlet.http.HttpSession session, @PathVariable Long orderId, @AuthenticationPrincipal PrincipalDetails principal,
			Model model) {

		Order order = orderRepository.findById(orderId)
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "해당 주문을 찾을 수 없습니다."));

		Long memberCompanyId = storePreviewAccess.company(principal);
		

		if (!owns(order.getTask(), memberCompanyId)) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND, "해당 주문에 접근할 수 없습니다.");
		}

		var bill=billing.customer(orderId,memberCompanyId);
        prepareOrderOptionMap(order,bill);

		model.addAttribute("order", order);
        model.addAttribute("receipt",records.receipt(order));
        model.addAttribute("bill",bill);
        model.addAttribute("returnResult",records.result(orderId,memberCompanyId));
        model.addAttribute("canReturn",records.available(order));
        model.addAttribute("returnToken",storePreviewAccess.token(session));
		var summary = customerListViewService.buildTaskListRow(order.getTask());
        model.addAttribute("taskSummary", summary);
        var orderSummary = customerListViewService.buildTaskOrderSummary(order,bill);
        orderSummary.setChanges(summary.getChanges().stream().filter(c -> order.getId().equals(c.getOrderId())).toList());
        model.addAttribute("orderSummary", orderSummary);
        model.addAttribute("orderChanges", summary.getChanges().stream().filter(c -> order.getId().equals(c.getOrderId())).toList());
		return "front/customer/v2/orderDetail";
	}

	@GetMapping("/api/regions/province/{provinceId}/children")
	@ResponseBody
	public Map<String, Object> customerRegionChildren(@PathVariable Long provinceId) {
		List<City> cities = cityRepository.findByProvinceId(provinceId).stream()
				.sorted(Comparator.comparing(City::getName, Comparator.nullsLast(String::compareTo)))
				.toList();

		if (!cities.isEmpty()) {
			return Map.of(
					"mode", "CITY",
					"items", cities.stream().map(city -> Map.of("id", city.getId(), "name", city.getName() != null ? city.getName() : "-")).toList());
		}

		List<District> districts = districtRepository.findByProvinceId(provinceId).stream()
				.sorted(Comparator.comparing(District::getName, Comparator.nullsLast(String::compareTo)))
				.toList();

		return Map.of(
				"mode", districts.isEmpty() ? "NONE" : "DISTRICT",
				"items", districts.stream().map(district -> Map.of("id", district.getId(), "name", district.getName() != null ? district.getName() : "-")).toList());
	}

	@GetMapping("/api/regions/city/{cityId}/districts")
	@ResponseBody
	public Map<String, Object> customerCityDistricts(@PathVariable Long cityId) {
		List<District> districts = districtRepository.findByCityId(cityId).stream()
				.sorted(Comparator.comparing(District::getName, Comparator.nullsLast(String::compareTo)))
				.toList();

		return Map.of(
				"mode", districts.isEmpty() ? "NONE" : "DISTRICT",
				"items", districts.stream().map(district -> Map.of("id", district.getId(), "name", district.getName() != null ? district.getName() : "-")).toList());
	}

	private String resolveOrderStatusLabel(String rawStatus) {
		if (rawStatus == null || rawStatus.isBlank() || "all".equalsIgnoreCase(rawStatus)) {
			return null;
		}

		try {
			return OrderStatus.valueOf(rawStatus.trim().toUpperCase()).getLabel();
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	private boolean owns(Task task, long companyId) {
        return task != null && task.getRequestedBy() != null
                && task.getRequestedBy().getCompany() != null
                && Long.valueOf(companyId).equals(task.getRequestedBy().getCompany().getId());
    }

    private void prepareOrderOptionMap(Order order,V2Billing.Bill bill) {
        if(order!=null && order.getOrderItem()!=null && bill!=null && bill.customer()!=null){
            order.getOrderItem().setParsedOptionMap(bill.customer().isBlank()?Map.of():Map.of("선택 옵션",bill.customer()));
            return;
        }
		if (order == null) {
			return;
		}

		OrderItem item = order.getOrderItem();
		if (item == null || item.getOptionJson() == null || item.getOptionJson().isBlank()) {
			return;
		}

		try {
			Map<String, String> parsedMap = objectMapper.readValue(
					item.getOptionJson(),
					new TypeReference<Map<String, String>>() {
					});
			if (parsedMap != null) {
                parsedMap.keySet().removeIf(k -> Set.of("제품시리즈id", "id", "관리자비고", "관리자메모", "adminmemo")
                    .contains(k.replace(" ", "").toLowerCase(java.util.Locale.ROOT)));
            }
            item.setParsedOptionMap(parsedMap);
		} catch (IOException e) {
			item.setParsedOptionMap(new HashMap<>());
		}
	}

	private void addPaginationModel(Model model, Page<?> page) {
		if (page == null || page.getTotalPages() <= 0) {
			model.addAttribute("pageStart", 0);
			model.addAttribute("pageEnd", -1);
			return;
		}

		int start = (page.getNumber() / 5) * 5;
		int end = Math.min(start + 4, page.getTotalPages() - 1);
		model.addAttribute("pageStart", start);
		model.addAttribute("pageEnd", end);
	}

	private void addRegionSelectionModel(Model model, Long provinceId, Long cityId) {
		List<Province> provinces = provinceRepository.findAll().stream()
				.sorted(Comparator.comparing(Province::getName, Comparator.nullsLast(String::compareTo)))
				.toList();

		List<City> cities = List.of();
		List<District> districts = List.of();
		String regionMode = "NONE";

		if (provinceId != null) {
			cities = cityRepository.findByProvinceId(provinceId).stream()
					.sorted(Comparator.comparing(City::getName, Comparator.nullsLast(String::compareTo)))
					.toList();

			if (!cities.isEmpty()) {
				regionMode = "CITY";
				if (cityId != null) {
					districts = districtRepository.findByCityId(cityId).stream()
							.sorted(Comparator.comparing(District::getName, Comparator.nullsLast(String::compareTo)))
							.toList();
				}
			} else {
				districts = districtRepository.findByProvinceId(provinceId).stream()
						.sorted(Comparator.comparing(District::getName, Comparator.nullsLast(String::compareTo)))
						.toList();
				regionMode = districts.isEmpty() ? "NONE" : "DISTRICT";
			}
		}

		model.addAttribute("regionProvinces", provinces);
		model.addAttribute("regionCities", cities);
		model.addAttribute("regionDistricts", districts);
		model.addAttribute("regionMode", regionMode);
	}

	private ResponseEntity<byte[]> excelResponse(String filename, byte[] workbook) {
		return ResponseEntity.ok()
				.header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
				.contentType(MediaType.parseMediaType(
						"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
				.body(workbook);
	}
}
