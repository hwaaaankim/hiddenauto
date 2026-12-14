package com.dev.HiddenBATHAuto.controller.page;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import com.dev.HiddenBATHAuto.model.auth.PrincipalDetails;
import com.dev.HiddenBATHAuto.service.analytics.ExploreExportService;

@Controller
@RequestMapping({"/analytics/explore-export","/as-analytics/explore-export"})
public class ExploreExportController {
    private final ExploreExportService exports;
    public ExploreExportController(ExploreExportService exports){this.exports=exports;}
    public static long owner(PrincipalDetails p){if(p==null||p.getMember()==null||p.getMember().getId()==null)throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"로그인 후 이용해 주세요.");return p.getMember().getId();}
    private String domain(HttpServletRequest r){return r.getServletPath().startsWith("/as-analytics/")?"AS":"SALES";}
    @PostMapping("/{token}/excel")
    public ResponseEntity<byte[]> excel(HttpServletRequest request,@AuthenticationPrincipal PrincipalDetails p,@PathVariable String token,@RequestParam(defaultValue="0") int metric){
        var s=exports.ordered(exports.get(owner(p),domain(request),token),metric);
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=\"analysis-details.xlsx\"").contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")).body(exports.excel(s));
    }
    @PostMapping("/{token}/report")
    public ResponseEntity<byte[]> report(HttpServletRequest request,@AuthenticationPrincipal PrincipalDetails p,@PathVariable String token,@RequestParam(defaultValue="0") int metric){
        var s=exports.ordered(exports.get(owner(p),domain(request),token),metric);
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=\"analysis-details-report.html\"").contentType(MediaType.parseMediaType("text/html;charset=UTF-8")).body(exports.report(s,metric).getBytes(StandardCharsets.UTF_8));
    }
    @ExceptionHandler(ResponseStatusException.class) @ResponseBody
    public ResponseEntity<Map<String,String>> invalid(ResponseStatusException e){return ResponseEntity.status(e.getStatusCode()).body(Map.of("message",e.getReason()==null?"조회 조건을 확인해 주세요.":e.getReason()));}
}
