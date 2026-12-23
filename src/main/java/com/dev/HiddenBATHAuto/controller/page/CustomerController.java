package com.dev.HiddenBATHAuto.controller.page;

import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.dev.HiddenBATHAuto.dto.as.CustomerAsUpdateRequest;
import com.dev.HiddenBATHAuto.dto.customer.CustomerPageDtos.AsListFilter;
import com.dev.HiddenBATHAuto.dto.customer.CustomerPageDtos.AsListRow;
import com.dev.HiddenBATHAuto.dto.customer.CustomerPageDtos.TaskListFilter;
import com.dev.HiddenBATHAuto.dto.customer.CustomerPageDtos.TaskListRow;
import com.dev.HiddenBATHAuto.enums.AsBillingTarget;
import com.dev.HiddenBATHAuto.model.auth.City;
import com.dev.HiddenBATHAuto.model.auth.Company;
import com.dev.HiddenBATHAuto.model.auth.District;
import com.dev.HiddenBATHAuto.model.auth.CompanyDeliveryAddress;
import com.dev.HiddenBATHAuto.model.auth.Member;
import com.dev.HiddenBATHAuto.model.auth.MemberRole;
import com.dev.HiddenBATHAuto.model.auth.PrincipalDetails;
import com.dev.HiddenBATHAuto.model.auth.Province;
import com.dev.HiddenBATHAuto.model.task.AsStatus;
import com.dev.HiddenBATHAuto.model.task.AsTask;
import com.dev.HiddenBATHAuto.model.task.Order;
import com.dev.HiddenBATHAuto.model.task.OrderItem;
import com.dev.HiddenBATHAuto.model.task.OrderStatus;
import com.dev.HiddenBATHAuto.model.task.ProductMark;
import com.dev.HiddenBATHAuto.model.task.Task;
import com.dev.HiddenBATHAuto.repository.auth.CityRepository;
import com.dev.HiddenBATHAuto.repository.auth.CompanyRepository;
import com.dev.HiddenBATHAuto.repository.auth.DistrictRepository;
import com.dev.HiddenBATHAuto.repository.auth.MemberRepository;
import com.dev.HiddenBATHAuto.repository.auth.ProvinceRepository;
import com.dev.HiddenBATHAuto.repository.nonstandard.ProductMarkRepository;
import com.dev.HiddenBATHAuto.repository.order.OrderRepository;
import com.dev.HiddenBATHAuto.repository.order.TaskRepository;
import com.dev.HiddenBATHAuto.service.as.AsTaskService;
import com.dev.HiddenBATHAuto.service.auth.CustomerOrdererInfoService;
import com.dev.HiddenBATHAuto.service.auth.AddressRegionResolver;
import com.dev.HiddenBATHAuto.service.auth.MemberService;
import com.dev.HiddenBATHAuto.service.customer.CustomerExcelExportService;
import com.dev.HiddenBATHAuto.service.customer.CustomerListViewService;
import com.dev.HiddenBATHAuto.utils.FileUtil;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.Data;
import lombok.RequiredArgsConstructor;

@Controller
@RequiredArgsConstructor
@RequestMapping("/customer")
public class CustomerController {

	@Value("${spring.upload.path}")
	private String uploadPath;

	private final MemberRepository memberRepository;
	private final AsTaskService asTaskService;
	private final TaskRepository taskRepository;
	private final OrderRepository orderRepository;
	private final ObjectMapper objectMapper;
	private final CompanyRepository companyRepository;
	private final PasswordEncoder passwordEncoder;
	private final MemberService memberService;
	private final AddressRegionResolver addressRegionResolver;
	private final ProductMarkRepository productMarkRepository;
	private final CustomerOrdererInfoService customerOrdererInfoService;
	private final ProvinceRepository provinceRepository;
	private final CityRepository cityRepository;
	private final DistrictRepository districtRepository;
	private final CustomerListViewService customerListViewService;
    private final com.dev.HiddenBATHAuto.service.customer.CustomerOrderChangeService customerOrderChangeService;
	private final CustomerExcelExportService customerExcelExportService;
	
	@org.springframework.security.access.prepost.PreAuthorize("@storePreviewAccess.allowed(authentication.principal)")
	@GetMapping("/productMarkList")
	public String productMarkList(Model model, @AuthenticationPrincipal PrincipalDetails principalDetails)
			throws Exception {
		Member member = principalDetails.getMember();
		List<ProductMark> markList = productMarkRepository.findByMember(member);

		ObjectMapper mapper = new ObjectMapper();

		// JSON → Map으로 파싱된 리스트 준비
		List<Map<String, String>> localizedMapList = markList.stream().map(mark -> {
			try {
				return mapper.readValue(mark.getLocalizedOptionJson(), new TypeReference<Map<String, String>>() {
				});
			} catch (Exception e) {
				return new HashMap<String, String>(); // fallback
			}
		}).collect(Collectors.toList());

		model.addAttribute("markList", markList);
		model.addAttribute("localizedOptionMapList", localizedMapList);
		return "front/order/productMarkList"; // 렌더할 HTML
	}

	@GetMapping("/taskList")
	public String taskList(@AuthenticationPrincipal PrincipalDetails principal,
			@ModelAttribute TaskListFilter filter,
			Model model) {

		Long companyId = principal.getMember().getCompany().getId();
		if (filter.getDateType() == null || filter.getDateType().isBlank()) {
			filter.setDateType("delivery");
		}
		filter.setPage(customerListViewService.normalizePage(filter.getPage()));
		filter.setSize(customerListViewService.normalizePageSize(filter.getSize()));

		Page<TaskListRow> taskPage = customerListViewService.searchTaskList(companyId, filter);

		model.addAttribute("taskPage", taskPage);
        model.addAttribute("searchChangeGroups", customerListViewService.searchChangeNotices(companyId, filter));
        model.addAttribute("searchActive", com.dev.HiddenBATHAuto.service.customer.CustomerOrderSearch.active(filter));
		model.addAttribute("filter", filter);
		model.addAttribute("orderStatuses", OrderStatus.values());
		model.addAttribute("selectedOrderStatusLabel", resolveOrderStatusLabel(filter.getStatus()));
		model.addAttribute("taskCategories", List.of("상부장", "하부장", "슬라이드장", "거울", "플랩장", "LED거울"));
		addPaginationModel(model, taskPage);
		addRegionSelectionModel(model, filter.getProvinceId(), filter.getCityId());

		return "front/customer/task/taskList";
	}

	@GetMapping("/taskList/excel")
	@ResponseBody
	public ResponseEntity<byte[]> taskListExcel(@AuthenticationPrincipal PrincipalDetails principal,
			@ModelAttribute TaskListFilter filter) {

		Long companyId = principal.getMember().getCompany().getId();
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
	public String taskDetail(@PathVariable Long taskId, @AuthenticationPrincipal PrincipalDetails principal,
			Model model) {
		Task task = taskRepository.findById(taskId)
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));

		if (!principal.getMember().getCompany().getId().equals(task.getRequestedBy().getCompany().getId())) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN);
		}

		List<Order> taskOrders = task.getOrders() == null ? List.of() : task.getOrders().stream()
				.filter(Objects::nonNull)
				.sorted(Comparator.comparing(Order::getId, Comparator.nullsLast(Long::compareTo)))
				.toList();
		if (taskOrders.isEmpty()) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND);
		}

		for (Order order : taskOrders) {
			prepareOrderOptionMap(order);
		}

		model.addAttribute("task", task);
		model.addAttribute("taskOrders", taskOrders);
		model.addAttribute("taskSummary", customerListViewService.buildTaskListRow(task));
		return "front/customer/task/taskDetail";
	}

	@GetMapping("/orderDetail/{orderId}")
	public String orderDetail(@PathVariable Long orderId, @AuthenticationPrincipal PrincipalDetails principal,
			Model model) {

		Order order = orderRepository.findById(orderId)
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "해당 주문을 찾을 수 없습니다."));

		Long memberCompanyId = principal.getMember().getCompany().getId();
		Long orderCompanyId = order.getTask().getRequestedBy().getCompany().getId();

		if (!memberCompanyId.equals(orderCompanyId)) {
			throw new ResponseStatusException(HttpStatus.FORBIDDEN, "해당 주문에 접근할 수 없습니다.");
		}

		prepareOrderOptionMap(order);

		model.addAttribute("order", order);
		var summary = customerListViewService.buildTaskListRow(order.getTask());
        model.addAttribute("taskSummary", summary);
        var orderSummary = customerListViewService.buildTaskOrderSummary(order);
        orderSummary.setChanges(summary.getChanges().stream().filter(c -> order.getId().equals(c.getOrderId())).toList());
        model.addAttribute("orderSummary", orderSummary);
        model.addAttribute("orderChanges", summary.getChanges().stream().filter(c -> order.getId().equals(c.getOrderId())).toList());
		return "front/customer/task/orderDetail";
	}

	@GetMapping("/asList")
	public String asList(@AuthenticationPrincipal PrincipalDetails principal,
			@ModelAttribute AsListFilter filter,
			Model model) {

		Long companyId = principal.getMember().getCompany().getId();
		filter.setPage(customerListViewService.normalizePage(filter.getPage()));
		filter.setSize(customerListViewService.normalizePageSize(filter.getSize()));

		Page<AsListRow> asTaskPage = customerListViewService.searchAsList(companyId, filter);

		model.addAttribute("asTaskPage", asTaskPage);
		model.addAttribute("filter", filter);
		model.addAttribute("billingTargets", AsBillingTarget.values());
		model.addAttribute("asStatuses", AsStatus.values());
		addPaginationModel(model, asTaskPage);
		addRegionSelectionModel(model, filter.getProvinceId(), filter.getCityId());

		return "front/customer/task/asList";
	}

	@GetMapping("/asList/excel")
	@ResponseBody
	public ResponseEntity<byte[]> asListExcel(@AuthenticationPrincipal PrincipalDetails principal,
			@ModelAttribute AsListFilter filter) {

		Long companyId = principal.getMember().getCompany().getId();
		filter.setPage(0);
		filter.setSize(customerListViewService.normalizePageSize(filter.getSize()));

		List<AsListRow> rows = customerListViewService.searchAsListAll(companyId, filter);
		List<String> filterDescriptions = customerListViewService.describeAsFilters(filter, rows.size());
		byte[] workbook = customerExcelExportService.buildAsListWorkbook(rows, filterDescriptions);

		return excelResponse("as_list_" + LocalDate.now() + ".xlsx", workbook);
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

	private void prepareOrderOptionMap(Order order) {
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

	@PostMapping("/asUpdate/{id}")
	@ResponseBody
	public ResponseEntity<Map<String, Object>> updateAsTask(@PathVariable Long id,
			@AuthenticationPrincipal PrincipalDetails principal, @ModelAttribute CustomerAsUpdateRequest req,
			@RequestParam(value = "newImages", required = false) List<MultipartFile> newImages,
			@RequestParam(value = "deleteImageIds", required = false) List<Long> deleteImageIds,
			@RequestParam(value = "newVideos", required = false) List<MultipartFile> newVideos,
			@RequestParam(value = "deleteVideoIds", required = false) List<Long> deleteVideoIds) {

		try {
			Member loginMember = principal.getMember();

			asTaskService.updateCustomerAsTask(id, req, newImages, deleteImageIds, newVideos, deleteVideoIds,
					loginMember);

			return ResponseEntity.ok(Map.of("success", true, "message", "AS 신청이 정상적으로 수정되었습니다."));
		} catch (IllegalArgumentException | IllegalStateException e) {
			return ResponseEntity.badRequest().body(Map.of("success", false, "message", e.getMessage()));
		} catch (Exception e) {
			e.printStackTrace();
			return ResponseEntity.internalServerError()
					.body(Map.of("success", false, "message", "AS 수정 중 서버 오류가 발생했습니다."));
		}
	}

	private String resolveHandlerName(Member member) {
		if (member == null) {
			return "담당자 배정 전";
		}

		String name = safeText(member.getName());
		if (name != null) {
			return name;
		}

		String username = safeText(member.getUsername());
		if (username != null) {
			return username;
		}

		return "이름 미등록";
	}

	private String resolveContact(Member member) {
		if (member == null) {
			return "-";
		}

		String phone = safeText(member.getPhone());
		if (phone != null) {
			return phone;
		}

		String telephone = safeText(member.getTelephone());
		if (telephone != null) {
			return telephone;
		}

		return "-";
	}

	private String safeText(String s) {
		if (s == null)
			return null;
		String t = s.trim();
		return t.isEmpty() ? null : t;
	}

	@PostMapping("/asDelete/{id}")
	@ResponseBody
	public ResponseEntity<Map<String, Object>> deleteAsTask(
	        @PathVariable Long id,
	        @AuthenticationPrincipal PrincipalDetails principal) {

	    Map<String, Object> result = new HashMap<>();

	    try {
	        if (principal == null || principal.getMember() == null) {
	            result.put("success", false);
	            result.put("message", "로그인이 필요합니다.");
	            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(result);
	        }

	        asTaskService.deleteCustomerAsTask(id, principal.getMember());

	        result.put("success", true);
	        result.put("message", "AS 신청이 삭제되었습니다.");
	        return ResponseEntity.ok(result);

	    } catch (IllegalArgumentException e) {
	        result.put("success", false);
	        result.put("message", e.getMessage());
	        return ResponseEntity.badRequest().body(result);

	    } catch (Exception e) {
	        result.put("success", false);
	        result.put("message", "AS 삭제 중 서버 오류가 발생했습니다.");
	        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(result);
	    }
	}	
	
	@GetMapping("/asRequest")
	public String asRequest(@AuthenticationPrincipal(expression = "member") Member loginMember, Model model) {
		String mainAddress = "";
		String detailAddress = "";
		String doName = "";
		String siName = "";
		String guName = "";
		String zipCode = "";

		if (loginMember != null && loginMember.getCompany() != null) {
			mainAddress = safeText(loginMember.getCompany().getRoadAddress());
			detailAddress = safeText(loginMember.getCompany().getDetailAddress());
			doName = safeText(loginMember.getCompany().getDoName());
			siName = safeText(loginMember.getCompany().getSiName());
			guName = safeText(loginMember.getCompany().getGuName());
			zipCode = safeText(loginMember.getCompany().getZipCode());
		}

		model.addAttribute("mainAddress", mainAddress);
		model.addAttribute("detailAddress", detailAddress);
		model.addAttribute("doName", doName);
		model.addAttribute("siName", siName);
		model.addAttribute("guName", guName);
		model.addAttribute("zipCode", zipCode);

		model.addAttribute("memberName", loginMember != null ? safeText(loginMember.getName()) : "");
		model.addAttribute("memberPhone", loginMember != null ? safeText(loginMember.getPhone()) : "");
		model.addAttribute("memberEmail", loginMember != null ? safeText(loginMember.getEmail()) : "");

		return "front/customer/as/asRequest";
	}

	@PostMapping("/asSubmit")
	@ResponseBody
	public ResponseEntity<Map<String, Object>> submitAsTask(AsTask task,
			@RequestParam(value = "attachments", required = false) List<MultipartFile> attachments,
			@RequestParam(value = "imageFile", required = false) List<MultipartFile> legacyImages,
			@AuthenticationPrincipal(expression = "member") Member loginMember) {
		Map<String, Object> result = new HashMap<>();

		try {
			List<MultipartFile> mergedAttachments = new ArrayList<>();

			if (attachments != null) {
				mergedAttachments.addAll(attachments);
			}

			if (legacyImages != null) {
				mergedAttachments.addAll(legacyImages);
			}

			AsTask savedTask = asTaskService.submitAsTask(task, mergedAttachments, loginMember);

			result.put("success", true);
			result.put("message", "AS 신청이 정상적으로 접수되었습니다.");
			result.put("redirectUrl", "/customer/asList");
			result.put("asTaskId", savedTask.getId());

			return ResponseEntity.ok(result);

		} catch (Exception e) {
			result.put("success", false);
			result.put("message", e.getMessage() != null ? e.getMessage() : "AS 신청 중 오류가 발생했습니다.");
			return ResponseEntity.badRequest().body(result);
		}
	}

	@GetMapping("/myInfo")
	public String myInfoPage(@AuthenticationPrincipal PrincipalDetails principal, Model model) {

		Long memberId = principal.getMember().getId();

		Member freshMember = memberRepository.findById(memberId)
				.orElseThrow(() -> new IllegalArgumentException("사용자를 찾을 수 없습니다."));

		Company company = freshMember.getCompany();
		if (company == null) {
			throw new IllegalStateException("회사 정보가 없습니다.");
		}

		// ✅ 배송지 목록 DTO 변환(엔티티 직접 노출 방지)
		List<CompanyDeliveryAddressDto> deliveryAddresses = company.getDeliveryAddresses() == null ? new ArrayList<>()
				: company.getDeliveryAddresses().stream()
						.sorted(Comparator.comparing(CompanyDeliveryAddress::getId,
								Comparator.nullsLast(Long::compareTo)))
						.map(CompanyDeliveryAddressDto::from).collect(Collectors.toList());

		model.addAttribute("member", freshMember);
		model.addAttribute("company", company);
		model.addAttribute("deliveryAddresses", deliveryAddresses);
		model.addAttribute("ordererInfos", customerOrdererInfoService.getOrdererInfosForCompany(company.getId()));

		model.addAttribute("isRepresentative", freshMember.getRole() == MemberRole.CUSTOMER_REPRESENTATIVE);

		return "front/customer/info/myInfo";
	}

	// =========================
	// ✅ 중복체크 API (휴대폰)
	// =========================
	@GetMapping("/api/dup-check/phone")
	public ResponseEntity<?> checkPhoneDup(@AuthenticationPrincipal PrincipalDetails principal,
			@RequestParam(required = false) String phone) {
		Member me = memberRepository.findById(principal.getMember().getId())
				.orElseThrow(() -> new IllegalArgumentException("사용자를 찾을 수 없습니다."));

		String normalized = normalizePhone(phone);
		Map<String, Object> body = new HashMap<>();

		if (normalized.isEmpty() || normalized.length() < 12) { // 010-1234-5678 = 13, 010-123-4567 = 12
			body.put("ok", false);
			body.put("duplicate", false);
			body.put("message", "휴대폰 번호 형식이 올바르지 않습니다.");
			return ResponseEntity.ok(body);
		}

		// 본인 값이면 중복 아님으로 처리
		String myPhone = normalizePhone(me.getPhone());
		if (!myPhone.isEmpty() && myPhone.equals(normalized)) {
			body.put("ok", true);
			body.put("duplicate", false);
			body.put("message", "중복 아님");
			return ResponseEntity.ok(body);
		}

		boolean dup = memberRepository.existsByPhoneAndIdNot(normalized, me.getId());
		body.put("ok", true);
		body.put("duplicate", dup);
		body.put("message", dup ? "중복임" : "중복 아님");
		return ResponseEntity.ok(body);
	}

	// =========================
	// ✅ 중복체크 API (사업자등록번호)
	// =========================
	@GetMapping("/api/dup-check/business-number")
	public ResponseEntity<?> checkBusinessNumberDup(@AuthenticationPrincipal PrincipalDetails principal,
			@RequestParam(required = false) String businessNumber) {
		Member me = memberRepository.findById(principal.getMember().getId())
				.orElseThrow(() -> new IllegalArgumentException("사용자를 찾을 수 없습니다."));

		Company company = me.getCompany();
		if (company == null) {
			throw new IllegalStateException("회사 정보가 없습니다.");
		}

		String digits = onlyDigits(businessNumber); // DB에는 숫자 10자리만 저장 전제로
		Map<String, Object> body = new HashMap<>();

		if (digits.length() != 10) {
			body.put("ok", false);
			body.put("duplicate", false);
			body.put("message", "사업자등록번호는 숫자 10자리여야 합니다.");
			return ResponseEntity.ok(body);
		}

		// 본인 회사 값이면 중복 아님
		String my = onlyDigits(company.getBusinessNumber());
		if (!my.isEmpty() && my.equals(digits)) {
			body.put("ok", true);
			body.put("duplicate", false);
			body.put("message", "중복 아님");
			return ResponseEntity.ok(body);
		}

		boolean dup = companyRepository.existsByBusinessNumberAndIdNot(digits, company.getId());
		body.put("ok", true);
		body.put("duplicate", dup);
		body.put("message", dup ? "중복임" : "중복 아님");
		return ResponseEntity.ok(body);
	}

	// =========================
	// ✅ 헬퍼: 숫자만
	// =========================
	private String onlyDigits(String v) {
		if (v == null)
			return "";
		return v.replaceAll("[^0-9]", "");
	}

	// =========================
	// ✅ 헬퍼: 휴대폰 정규화 (010-1234-5678 / 010-123-4567)
	// - 숫자만 받은 뒤 일반 포맷으로 변환
	// =========================
	private String normalizePhone(String phone) {
		String digits = onlyDigits(phone);
		if (digits.isEmpty())
			return "";

		// 02 지역번호 케이스까지 완벽히 하려면 규칙이 더 필요하지만,
		// 현재 요구는 휴대폰 중심이므로 010/011/016/017/018/019 등을 우선 지원합니다.
		if (digits.length() == 11) {
			return digits.substring(0, 3) + "-" + digits.substring(3, 7) + "-" + digits.substring(7);
		}
		if (digits.length() == 10) {
			return digits.substring(0, 3) + "-" + digits.substring(3, 6) + "-" + digits.substring(6);
		}
		return ""; // 형식 불가
	}

	// =========================
	// ✅ /myInfoUpdate (POST) - 변경(전체 교체 권장)
	// =========================
	@PostMapping("/myInfoUpdate")
	public String updateMyInfo(@AuthenticationPrincipal PrincipalDetails principal, @RequestParam String name,
			@RequestParam String phone, @RequestParam String email,

			@RequestParam(required = false) String companyName, @RequestParam(required = false) String businessNumber, // ✅
																														// 수정
																														// 가능하도록
																														// 받기
			@RequestParam String roadAddress, @RequestParam(required = false) String jibunAddress,
			@RequestParam String detailAddress, @RequestParam String doName,
			@RequestParam String siName, @RequestParam String guName, @RequestParam String zipCode,

			@RequestParam(required = false) String companyDeliveryAddressesJson,

			@RequestParam(defaultValue = "false") boolean removeBusinessLicense,
			@RequestParam(required = false) MultipartFile businessLicenseFile,

			RedirectAttributes ra) {
		Long memberId = principal.getMember().getId();

		Member member = memberRepository.findById(memberId)
				.orElseThrow(() -> new IllegalArgumentException("사용자를 찾을 수 없습니다."));

		Company company = member.getCompany();
		if (company == null) {
			throw new IllegalStateException("회사 정보가 없습니다.");
		}

		// ===== 0) 입력값 정규화 =====
		String normalizedPhone = normalizePhone(phone);
		if (normalizedPhone.isEmpty()) {
			ra.addFlashAttribute("myInfoError", "휴대폰 번호 형식이 올바르지 않습니다.");
			return "redirect:/customer/myInfo";
		}
		String normalizedBizDigits = (businessNumber == null) ? "" : onlyDigits(businessNumber);

		// ===== 1) 멤버 정보 =====
		member.setName(name);
		member.setPhone(normalizedPhone);
		member.setEmail(email);
		member.setUpdatedAt(LocalDateTime.now());

		// ✅ 휴대폰 중복 최종 방어(동시성 대비)
		if (memberRepository.existsByPhoneAndIdNot(normalizedPhone, member.getId())) {
			ra.addFlashAttribute("myInfoError", "휴대폰 번호가 이미 사용 중입니다.");
			return "redirect:/customer/myInfo";
		}

		// ===== 2) 추가 배송지: 대표/직원 공통 회사 반영 =====
		try {
			applyCompanyDeliveryAddresses(company, companyDeliveryAddressesJson);
		} catch (IllegalArgumentException e) {
			ra.addFlashAttribute("myInfoError", e.getMessage());
			return "redirect:/customer/myInfo";
		}

		boolean isRepresentative = (member.getRole() == MemberRole.CUSTOMER_REPRESENTATIVE);

		// ===== 3) 회사 기본 정보: 대표만 수정 가능 =====
		if (isRepresentative) {

			if (companyName != null) {
				company.setCompanyName(companyName);
			}

			// ✅ 사업자등록번호 수정 가능
			if (normalizedBizDigits.length() != 10) {
				ra.addFlashAttribute("myInfoError", "사업자등록번호는 숫자 10자리여야 합니다.");
				return "redirect:/customer/myInfo";
			}

			// 중복 최종 방어
			if (companyRepository.existsByBusinessNumberAndIdNot(normalizedBizDigits, company.getId())) {
				ra.addFlashAttribute("myInfoError", "사업자등록번호가 이미 등록되어 있습니다.");
				return "redirect:/customer/myInfo";
			}

			company.setBusinessNumber(normalizedBizDigits);

			final AddressRegionResolver.ResolvedRegion normalizedRegion;
			try {
				normalizedRegion = addressRegionResolver.resolve(
						doName,
						siName,
						guName,
						roadAddress
				);
			} catch (IllegalArgumentException e) {
				ra.addFlashAttribute("myInfoError", e.getMessage());
				return "redirect:/customer/myInfo";
			}

			if (jibunAddress != null || !nvl(roadAddress).equals(nvl(company.getRoadAddress()))) {
				company.setJibunAddress(nvl(jibunAddress));
			}
			company.setRoadAddress(nvl(roadAddress));
			company.setDetailAddress(nvl(detailAddress));
			company.setDoName(normalizedRegion.doName());
			company.setSiName(normalizedRegion.siName());
			company.setGuName(normalizedRegion.guName());
			company.setZipCode(nvl(zipCode));
			company.setUpdatedAt(LocalDateTime.now());

			// ===== 4) 사업자등록증 파일 =====
			// 케이스 A) 새 파일 업로드: 기존 파일 삭제 후 교체
			if (businessLicenseFile != null && !businessLicenseFile.isEmpty()) {
				FileUtil.deleteIfExists(company.getBusinessLicensePath());

				String originalName = businessLicenseFile.getOriginalFilename();
				String username = member.getUsername();

				String relativePath = username + "/signUp/licence";
				String saveDir = java.nio.file.Paths.get(uploadPath, relativePath).toString();
				FileUtil.createDirIfNotExists(saveDir);

				java.nio.file.Path filePath = java.nio.file.Paths.get(saveDir, originalName);
				try {
					businessLicenseFile.transferTo(filePath.toFile());

					company.setBusinessLicenseFilename(originalName);
					company.setBusinessLicensePath(filePath.toString());
					company.setBusinessLicenseUrl("/upload/" + relativePath + "/" + originalName);
				} catch (java.io.IOException e) {
					throw new RuntimeException("파일 저장 실패", e);
				}
			}

			// 케이스 B) 삭제 요청(removeBusinessLicense=true)인데 새 파일이 없으면 => 업데이트 불가(필수)
			if (removeBusinessLicense) {
				boolean hasNewUpload = (businessLicenseFile != null && !businessLicenseFile.isEmpty());
				if (!hasNewUpload) {
					ra.addFlashAttribute("myInfoError", "사업자등록증은 필수입니다. 삭제 후에는 새 파일을 업로드해 주세요.");
					return "redirect:/customer/myInfo";
				}
				// hasNewUpload=true 인 경우는 위에서 교체 저장되므로 별도 삭제 처리 불필요(이미 교체됨)
			}

			companyRepository.save(company);

		} else {
			// 대표 아니어도 배송지 변경은 회사에 반영 -> 저장 필요
			companyRepository.save(company);
		}

		// ===== 5) 사업자등록증 최종 필수 방어(대표/직원 공통) =====
		// 혹시라도 회사에 등록증이 없는 상태라면 업데이트 불가
		// (정상 운영이라면 거의 발생하지 않지만, 데이터 꼬임 방지용)
		Company savedCompany = companyRepository.findById(company.getId())
				.orElseThrow(() -> new IllegalStateException("회사 저장 실패"));
		if (savedCompany.getBusinessLicensePath() == null || savedCompany.getBusinessLicensePath().trim().isEmpty()) {
			ra.addFlashAttribute("myInfoError", "사업자등록증은 필수입니다. 사업자등록증을 등록해 주세요.");
			return "redirect:/customer/myInfo";
		}

		try {
			memberRepository.save(member);
		} catch (DataIntegrityViolationException e) {
			// unique 제약 등 최종 방어
			ra.addFlashAttribute("myInfoError", "저장 중 오류가 발생했습니다. 중복 여부를 확인해 주세요.");
			return "redirect:/customer/myInfo";
		}

		ra.addFlashAttribute("myInfoSuccess", "변경사항이 저장되었습니다.");
		return "redirect:/customer/myInfo";
	}

	/**
	 * ✅ 회사 배송지 목록을 JSON 기반으로 "추가/삭제/수정" 동기화합니다. - 기존 id가 있으면 업데이트 - id가 없으면 신규 추가 -
	 * 요청에 없는 기존 항목은 제거(orphanRemoval로 DB 삭제)
	 */
	private void applyCompanyDeliveryAddresses(Company company, String json) {
		// 프런트 스크립트 오류 등으로 payload 자체가 비어 있으면 기존 주소를 보존합니다.
		// 사용자가 전부 삭제한 정상 요청은 JSON 배열 "[]"로 전달됩니다.
		if (json == null || json.isBlank()) {
			return;
		}

		List<CompanyDeliveryAddressInput> incoming = normalizeDeliveryInputs(parseDeliveryJson(json));

		if (company.getDeliveryAddresses() == null) {
			company.setDeliveryAddresses(new ArrayList<>());
		}

		Map<Long, CompanyDeliveryAddress> existingById = company.getDeliveryAddresses().stream()
				.filter(item -> item.getId() != null)
				.collect(Collectors.toMap(
						CompanyDeliveryAddress::getId,
						Function.identity(),
						(left, right) -> left
				));

		Set<Long> incomingIds = incoming.stream()
				.map(CompanyDeliveryAddressInput::getId)
				.filter(Objects::nonNull)
				.filter(existingById::containsKey)
				.collect(Collectors.toSet());

		// 요청에 없는 기존 주소는 orphanRemoval=true에 의해 삭제됩니다.
		company.getDeliveryAddresses().removeIf(address ->
				address.getId() != null && !incomingIds.contains(address.getId()));

		for (CompanyDeliveryAddressInput input : incoming) {
			CompanyDeliveryAddress target = input.getId() != null
					? existingById.get(input.getId())
					: null;

			if (target == null) {
				target = new CompanyDeliveryAddress();
				target.setCompany(company);
				target.setCreatedAt(LocalDateTime.now());
				company.getDeliveryAddresses().add(target);
			} else {
				target.setUpdatedAt(LocalDateTime.now());
			}

			target.setZipCode(nvl(input.getZipCode()));
			target.setDoName(nvl(input.getDoName()));
			target.setSiName(nvl(input.getSiName()));
			target.setGuName(nvl(input.getGuName()));
			// Old clients omit jibunAddress. Retain the existing parcel number only for the same base address.
			if (input.getJibunAddress() != null || !nvl(input.getRoadAddress()).equals(nvl(target.getRoadAddress()))) {
				target.setJibunAddress(input.getJibunAddress());
			}
			target.setRoadAddress(nvl(input.getRoadAddress()));
			target.setDetailAddress(nvl(input.getDetailAddress()));
		}

		company.setUpdatedAt(LocalDateTime.now());
	}

	private List<CompanyDeliveryAddressInput> normalizeDeliveryInputs(
			List<CompanyDeliveryAddressInput> incoming
	) {
		if (incoming == null || incoming.isEmpty()) {
			return new ArrayList<>();
		}

		List<CompanyDeliveryAddressInput> normalized = new ArrayList<>();
		Set<String> duplicateKeys = new java.util.LinkedHashSet<>();

		for (CompanyDeliveryAddressInput input : incoming) {
			if (input == null) {
				continue;
			}

			String roadAddress = nvl(input.getRoadAddress());
			String detailAddress = nvl(input.getDetailAddress());
			if (roadAddress.isBlank()) {
				continue;
			}

			String duplicateKey = roadAddress + "||" + detailAddress;
			if (!duplicateKeys.add(duplicateKey)) {
				continue;
			}

			AddressRegionResolver.ResolvedRegion region = addressRegionResolver.resolve(
					input.getDoName(),
					input.getSiName(),
					input.getGuName(),
					roadAddress
			);

			CompanyDeliveryAddressInput value = new CompanyDeliveryAddressInput();
			value.setId(input.getId());
			value.setZipCode(nvl(input.getZipCode()));
			value.setDoName(region.doName());
			value.setSiName(region.siName());
			value.setGuName(region.guName());
			value.setRoadAddress(roadAddress);
			value.setJibunAddress(input.getJibunAddress());
			value.setDetailAddress(detailAddress);
			normalized.add(value);
		}

		return normalized;
	}

	private List<CompanyDeliveryAddressInput> parseDeliveryJson(String json) {
		if (json == null || json.trim().isEmpty()) {
			return new ArrayList<>();
		}
		try {
			return objectMapper.readValue(json, new TypeReference<List<CompanyDeliveryAddressInput>>() {
			});
		} catch (Exception e) {
			throw new IllegalArgumentException("추가 배송지 JSON 파싱 실패", e);
		}
	}

	private String nvl(String v) {
		return v == null ? "" : v.trim().replaceAll("\\s+", " ");
	}

	// =========================
	// DTO들
	// =========================
	@Data
	public static class CompanyDeliveryAddressDto {
		private Long id;
		private String zipCode;
		private String doName;
		private String siName;
		private String guName;
		private String roadAddress;
		private String detailAddress;
		private String jibunAddress;

		public static CompanyDeliveryAddressDto from(CompanyDeliveryAddress e) {
			CompanyDeliveryAddressDto d = new CompanyDeliveryAddressDto();
			d.setId(e.getId());
			d.setZipCode(e.getZipCode());
			d.setDoName(e.getDoName());
			d.setSiName(e.getSiName());
			d.setGuName(e.getGuName());
			d.setRoadAddress(e.getRoadAddress());
			d.setJibunAddress(e.getJibunAddress());
			d.setDetailAddress(e.getDetailAddress());
			return d;
		}
	}

	@Data
	public static class CompanyDeliveryAddressInput {
		private Long id; // 기존 항목은 id 포함, 신규는 null
		private String zipCode;
		private String doName;
		private String siName;
		private String guName;
		private String roadAddress;
		private String detailAddress;
		private String jibunAddress;
	}

	@PostMapping("/generateRegistrationKey")
	@ResponseBody
	public Map<String, String> generateRegistrationKey(@AuthenticationPrincipal PrincipalDetails principal) {
		Member member = principal.getMember();
		if (member.getRole() != MemberRole.CUSTOMER_REPRESENTATIVE) {
			throw new AccessDeniedException("권한 없음");
		}

		Company company = member.getCompany();
		String newKey = UUID.randomUUID().toString().substring(0, 8); // 혹은 원하는 규칙
		company.setRegistrationKey(newKey);
		companyRepository.save(company);

		return Map.of("key", newKey);
	}

	@PostMapping("/changePassword")
	public String changePassword(@AuthenticationPrincipal PrincipalDetails principal,
			@RequestParam String newPassword) {
		Member member = principal.getMember();
		String encoded = passwordEncoder.encode(newPassword);
		member.setPassword(encoded);
		memberRepository.save(member);

		return "redirect:/customer/myInfo";
	}

	@PreAuthorize("hasAuthority('ROLE_CUSTOMER_REPRESENTATIVE')")
	@GetMapping("/memberList")
	public String memberList(
			@AuthenticationPrincipal PrincipalDetails principal,
			@RequestParam(required = false) Long focusMemberId,
			Model model) {

		Member loginMember = principal.getMember();
		Company loginCompany = loginMember.getCompany();

		if (loginCompany == null || loginCompany.getId() == null) {
			throw new IllegalStateException("회사 정보가 없습니다.");
		}

		List<Member> employees = memberService.getCompanyEmployees(loginCompany).stream()
				.sorted(Comparator
						.comparing(Member::getName, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER))
						.thenComparing(Member::getId, Comparator.nullsLast(Long::compareTo)))
				.toList();

		long activeEmployeeCount = employees.stream()
				.filter(Member::isEnabled)
				.count();

		Long validatedFocusMemberId = null;
		if (focusMemberId != null
				&& employees.stream().anyMatch(member -> Objects.equals(member.getId(), focusMemberId))) {
			validatedFocusMemberId = focusMemberId;
		}

		model.addAttribute("company", loginCompany);
		model.addAttribute("employees", employees);
		model.addAttribute("employeeCount", employees.size());
		model.addAttribute("activeEmployeeCount", activeEmployeeCount);
		model.addAttribute("inactiveEmployeeCount", employees.size() - activeEmployeeCount);
		model.addAttribute("focusMemberId", validatedFocusMemberId);

		return "front/customer/member/memberList";
	}

	/**
	 * 기존 상세 URL 호환용입니다.
	 *
	 * 직원 관리 기능을 memberList 한 페이지로 통합했으므로
	 * 기존 /memberManager/{id} 접근은 동일 회사 소속 여부를 검증한 뒤
	 * 통합 직원관리 페이지의 해당 직원 상세영역으로 이동시킵니다.
	 */
	@PreAuthorize("hasAuthority('ROLE_CUSTOMER_REPRESENTATIVE')")
	@GetMapping("/memberManager/{id}")
	public String memberManager(
			@PathVariable Long id,
			@AuthenticationPrincipal PrincipalDetails principal) {

		Member loginMember = principal.getMember();
		Member targetMember = memberService.getMemberById(id);

		if (loginMember.getCompany() == null
				|| targetMember.getCompany() == null
				|| !Objects.equals(loginMember.getCompany().getId(), targetMember.getCompany().getId())) {
			throw new AccessDeniedException("해당 직원은 당신 회사 소속이 아닙니다.");
		}

		return "redirect:/customer/memberList?focusMemberId=" + targetMember.getId();
	}

	@PostMapping("/toggleMemberEnabled")
	@ResponseBody
	@PreAuthorize("hasAuthority('ROLE_CUSTOMER_REPRESENTATIVE')")
	public Map<String, String> toggleMemberEnabled(@RequestBody Map<String, Object> payload,
			@AuthenticationPrincipal PrincipalDetails principal) {

		if (payload == null || payload.get("memberId") == null || payload.get("enabled") == null) {
			throw new IllegalArgumentException("직원 상태 변경 요청값이 올바르지 않습니다.");
		}

		Long memberId = Long.valueOf(payload.get("memberId").toString());
		Boolean enabled = Boolean.valueOf(payload.get("enabled").toString());

		Member loginMember = principal.getMember();
		Member member = memberService.getMemberById(memberId);

		if (loginMember.getCompany() == null
				|| member.getCompany() == null
				|| !Objects.equals(member.getCompany().getId(), loginMember.getCompany().getId())) {
			throw new AccessDeniedException("해당 직원은 당신 회사 소속이 아닙니다.");
		}

		member.setEnabled(enabled);
		member.setUpdatedAt(LocalDateTime.now());
		memberRepository.save(member);

		return Map.of(
				"message", enabled ? "접속이 허용되었습니다." : "접속이 차단되었습니다.",
				"enabled", enabled.toString()
		);
	}

}
