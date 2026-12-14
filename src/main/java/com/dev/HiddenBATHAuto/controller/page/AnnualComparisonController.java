package com.dev.HiddenBATHAuto.controller.page;

import java.util.Map;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.server.ResponseStatusException;
import com.dev.HiddenBATHAuto.model.auth.PrincipalDetails;
import com.dev.HiddenBATHAuto.dto.analytics.AnnualComparisonRequest;
import com.dev.HiddenBATHAuto.dto.analytics.AnnualComparisonResponse;
import com.dev.HiddenBATHAuto.dto.analytics.AnnualComparisonResponse.DetailRequest;
import com.dev.HiddenBATHAuto.service.analytics.AnnualComparisonService;
import com.dev.HiddenBATHAuto.service.analytics.AnnualComparisonExportService;

@Controller
@RequestMapping({"/analytics/annual", "/as-analytics/annual"})
public class AnnualComparisonController {
    private final com.dev.HiddenBATHAuto.service.analytics.ExploreExportService exploreExports;
    private final AnnualComparisonService service;
    private final AnnualComparisonExportService export;
    public AnnualComparisonController(AnnualComparisonService service, AnnualComparisonExportService export, com.dev.HiddenBATHAuto.service.analytics.ExploreExportService exploreExports) {
        this.service = service; this.export = export; this.exploreExports=exploreExports;
    }
    private String domain(HttpServletRequest request) {
        return request.getServletPath().startsWith("/as-analytics/") ? "AS" : "SALES";
    }
    private long owner(PrincipalDetails principal) {
        if (principal == null || principal.getMember() == null || principal.getMember().getId() == null)
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "로그인 후 이용해 주세요.");
        return principal.getMember().getId();
    }
    @GetMapping
    public String page(HttpServletRequest request, Model model) {
        String domain = domain(request); model.addAttribute("annualDomain", domain);
        model.addAttribute("annualTitle", "AS".equals(domain) ? "연간 AS 비교" : "연간 매출 비교");
        model.addAttribute("annualBase", "AS".equals(domain) ? "/as-analytics/annual" : "/analytics/annual");
        return "administration/analytics/annualComparison";
    }
    @GetMapping("/api/options") @ResponseBody
    public Map<String, Object> options(HttpServletRequest request) { return service.options(domain(request)); }
    @PostMapping("/api/query") @ResponseBody
    public AnnualComparisonResponse query(HttpServletRequest request, @AuthenticationPrincipal PrincipalDetails principal,
            @RequestBody AnnualComparisonRequest body) { return service.query(domain(request), owner(principal), body); }
    @PostMapping("/api/explore") @ResponseBody
    public Map<String,Object> explore(HttpServletRequest request, @AuthenticationPrincipal PrincipalDetails principal,
            @RequestBody AnnualComparisonRequest body) {
        long id=owner(principal);
        return exploreExports.annual(id,domain(request),service.explore(domain(request),body));
    }
    @GetMapping("/api/snapshot/{token}") @ResponseBody
    public AnnualComparisonResponse rows(HttpServletRequest request, @AuthenticationPrincipal PrincipalDetails principal,
            @PathVariable String token, @RequestParam(defaultValue="0") int page, @RequestParam(defaultValue="50") int size) {
        return service.page(domain(request), owner(principal), token, page, size);
    }
    @PostMapping("/api/details") @ResponseBody
    public AnnualComparisonResponse.Details details(HttpServletRequest request, @AuthenticationPrincipal PrincipalDetails principal,
            @RequestBody DetailRequest body) { return service.details(domain(request), owner(principal), body); }
    @PostMapping("/api/export/{token}/excel")
    public ResponseEntity<byte[]> excel(HttpServletRequest request, @AuthenticationPrincipal PrincipalDetails principal, @PathVariable String token) {
        var result = service.snapshot(domain(request), owner(principal), token);
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"annual-" + result.domain().toLowerCase(java.util.Locale.ROOT) + ".xlsx\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(export.excel(result));
    }
    @PostMapping("/api/export/{token}/a4")
    public String report(HttpServletRequest request, @AuthenticationPrincipal PrincipalDetails principal, @PathVariable String token, Model model) {
        var result = service.snapshot(domain(request), owner(principal), token);
        model.addAttribute("data", result); model.addAttribute("format", export); model.addAttribute("conditions", export.conditions(result)); model.addAttribute("reportPanels", export.reportPanels(result));
        return "administration/analytics/annualComparisonReport";
    }
    @ExceptionHandler(ResponseStatusException.class) @ResponseBody
    public ResponseEntity<Map<String, String>> invalid(ResponseStatusException e) {
        return ResponseEntity.status(e.getStatusCode()).body(Map.of("message", e.getReason() == null ? "연간 비교 조건을 확인해 주세요." : e.getReason()));
    }
    @ExceptionHandler(ArithmeticException.class) @ResponseBody
    public ResponseEntity<Map<String, String>> overflow(ArithmeticException e) {
        return ResponseEntity.badRequest().body(Map.of("message", "집계 수치가 계산 가능한 범위를 넘었습니다. 기간이나 대상을 좁혀 주세요."));
    }
}
