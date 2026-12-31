package com.dev.HiddenBATHAuto.orderv2;

import com.dev.HiddenBATHAuto.model.auth.PrincipalDetails;
import com.dev.HiddenBATHAuto.orderv2.model.auth.Member;
import com.dev.HiddenBATHAuto.orderv2.repository.catalog.auth.V2MemberRepository;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name="hiddenauto.order-v2.enabled",havingValue="true")
@org.springframework.context.annotation.Conditional(com.dev.HiddenBATHAuto.orderv2.V2DevDatabase.class)
public class V2Identity {
    private final V2MemberRepository members;
    public V2Identity(V2MemberRepository members) { this.members=members; }
    public Member member(PrincipalDetails principal) {
        if (principal==null || principal.getId()==null) return null;
        return members.findById(principal.getId())
                .filter(m -> m.isEnabled() && m.getRole()!=null && m.getRole().name().equals(principal.getRole())
                        && java.util.Objects.equals(m.getUsername(),principal.getUsername()))
                .orElseThrow(() -> new AccessDeniedException("회원 권한을 다시 확인해 주세요."));
    }
}
