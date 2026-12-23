package com.dev.HiddenBATHAuto.storefront.checkout;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import com.dev.HiddenBATHAuto.model.auth.PrincipalDetails;

@Component
public class StorePreviewAccess {
    private final JdbcTemplate db;
    public StorePreviewAccess(JdbcTemplate db) {
        this.db = db;
    }

    public boolean allowed(Object principal) {
        if (!(principal instanceof PrincipalDetails account) || account.getId() == null
                || !account.isEnabled() || !"3921201385".equals(account.getUsername())
                || account.getCompany() == null || account.getCompany().getId() == null) return false;
        boolean customer = account.getAuthorities().stream().anyMatch(authority ->
                "ROLE_CUSTOMER_REPRESENTATIVE".equals(authority.getAuthority())
                        || "ROLE_CUSTOMER_EMPLOYEE".equals(authority.getAuthority()));
        if (!customer) return false;
        // Recheck a long-lived login against the live account once per HTTP request.
        var attrs = RequestContextHolder.getRequestAttributes();
        var request = attrs instanceof ServletRequestAttributes s ? s.getRequest() : null;
        String key = StorePreviewAccess.class.getName()+".allowed."+account.getId()+"."+account.getCompany().getId();
        if (request != null && request.getAttribute(key) instanceof Boolean checked) return checked;
        boolean match = db.queryForList("""
            SELECT username FROM tb_member WHERE id=? AND company_id=? AND enabled=1
            AND role IN ('CUSTOMER_REPRESENTATIVE','CUSTOMER_EMPLOYEE')
            """,String.class,account.getId(),account.getCompany().getId()).equals(java.util.List.of(account.getUsername()));
        if (request != null) request.setAttribute(key,match);
        return match;
    }

    public long company(PrincipalDetails principal) {
        if (!allowed(principal)) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return principal.getCompany().getId();
    }

    public String token(HttpSession session) {
        synchronized (session) {
            String key = StorePreviewAccess.class.getName();
            if (session.getAttribute(key) == null) session.setAttribute(key, UUID.randomUUID().toString());
            return (String) session.getAttribute(key);
        }
    }

    public void check(HttpSession session, String presented) {
        if (!token(session).equals(presented)) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
    }
}
