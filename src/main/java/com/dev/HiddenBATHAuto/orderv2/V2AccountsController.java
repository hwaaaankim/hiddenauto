package com.dev.HiddenBATHAuto.orderv2;

import java.time.LocalDate;
import java.util.List;
import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import com.dev.HiddenBATHAuto.model.auth.PrincipalDetails;
import com.dev.HiddenBATHAuto.orderv2.V2StorePreviewAccess;

@Controller
@RequiredArgsConstructor
@ConditionalOnProperty(name="hiddenauto.order-v2.enabled",havingValue="true")
@org.springframework.context.annotation.Conditional(com.dev.HiddenBATHAuto.orderv2.V2DevDatabase.class)
@RequestMapping("/management/v2/accounts")
@PreAuthorize("hasAuthority('ROLE_ADMIN') or (hasAuthority('ROLE_MANAGEMENT') and principal.teamName == '관리팀')")
public class V2AccountsController {
    private final V2Accounts accounts;
    private final V2CustomerChange changes;
    private final V2Billing billing;
    private final V2StorePreviewAccess access;

    @GetMapping
    public String page(@RequestParam(required=false) Long company,@RequestParam(required=false) Long task,
            @RequestParam(defaultValue="") String search,@RequestParam(required=false) LocalDate date,
            @RequestParam(required=false) String period,@RequestParam(defaultValue="0") int page,
            Model model,HttpSession session,HttpServletResponse response) {
        response.setHeader("Cache-Control","private,no-store");
        model.addAttribute("token",access.token(session));
        model.addAttribute("sim",billing.simulation());
        try{accounts.page(model,company,task,search.strip(),date,period,Math.max(page,0));}
        catch(IllegalArgumentException | org.springframework.dao.EmptyResultDataAccessException e){
            model.addAttribute("error","거래처와 Task 번호를 확인해 주세요.");
        }
        return "administration/v2/management/accounts";
    }

    private static long needed(Long value){V2Billing.require(value!=null,"필수값을 입력해 주세요.");return value;}
    @PostMapping
    public String command(@AuthenticationPrincipal PrincipalDetails principal,HttpSession session,RedirectAttributes flash,
            @RequestParam String token,@RequestParam long company,@RequestParam String action,
            @RequestParam(required=false) Long task,@RequestParam(required=false) List<Long> ids,
            @RequestParam(required=false) Long order,@RequestParam(required=false) Long amount,
            @RequestParam(required=false) String reference,@RequestParam(required=false) String payer,
            @RequestParam(required=false) String kind,@RequestParam(required=false) String cycle,
            @RequestParam(required=false) Long intent,@RequestParam(required=false) Long target,
            @RequestParam(required=false) String reason,
            @RequestParam(required=false) Integer delivery,@RequestParam(required=false) Integer packing) {
        access.check(session,token);
        long actor=principal.getId();
        String message="저장했습니다.";
        try {
            switch(action) {
                case "policy" -> billing.policy("SELECT".equals(kind),actor);
                case "opening" -> billing.opening(company,needed(amount),actor);
                case "refund","move" -> billing.pool(company,needed(task),"move".equals(action)?needed(target):null,needed(amount),reference,actor);
                case "reallocate" -> billing.reallocate(company,needed(order),needed(target),needed(amount),actor);
                case "adjust" -> billing.correction(company,needed(order),needed(amount),reason,reference,actor);
                case "adminCancel","cancelReview","done","reject" -> changes.review(company,needed(order),principal,action);
                case "terms" -> {V2Billing.require(kind!=null && cycle!=null,"거래 조건을 선택해 주세요.");billing.terms(company,kind,cycle,actor);}
                case "success","failure" -> {
                    V2Billing.require(amount!=null,"입금액을 입력해 주세요.");
                    message=billing.payment(company,task,amount,reference,payer,"success".equals(action),actor,intent);
                }
                case "manual" -> {
                    V2Billing.require(task!=null,"Task를 선택해 주세요.");
                    billing.manual(company,task,ids,actor);
                    message="선택한 품목에 입금을 배분했습니다. 발주관리에서 담당자를 확인하고 승인해 주세요.";
                }
                case "fees" -> {
                    V2Billing.require(order!=null && delivery!=null && packing!=null,"배송비와 포장비를 확인해 주세요.");
                    billing.fees(company,order,delivery,packing,actor);
                }
                default -> throw new IllegalArgumentException("지원하지 않는 작업입니다.");
            }
            flash.addFlashAttribute("message",message);
        } catch(IllegalArgumentException e) {flash.addFlashAttribute("error",e.getMessage());}
        catch(org.springframework.dao.DataAccessException e){flash.addFlashAttribute("error","저장하지 못했습니다. 거래번호와 처리 내역을 확인해 주세요.");}
        return "redirect:/management/v2/accounts?company="+company+(task==null?"":"&task="+task);
    }
}
