package com.dev.HiddenBATHAuto.controller.api.productmaster;

import com.dev.HiddenBATHAuto.service.productmaster.ValidationProgress;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.ResponseEntity;
import org.springframework.http.CacheControl;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@RestController
public class StudioValidationProgressController {
  @PreAuthorize("hasRole('ADMIN')")
  @GetMapping("/admin/api/product-master/studio/validation-progress")
  public ResponseEntity<ValidationProgress.Status> status(HttpServletRequest request,
      @RequestParam("ticket") String ticket) {
    var session=request.getSession(false);
    var value=session==null?null:ValidationProgress.read(session.getId(),ticket);
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(value);
  }
}

@Configuration(proxyBeanMethods=false)
class StudioValidationProgressConfig implements WebMvcConfigurer {
  @Override public void addInterceptors(InterceptorRegistry registry) {
    String base="/admin/api/product-master/studio/products/*/";
    registry.addInterceptor(new HandlerInterceptor(){
      @Override public boolean preHandle(HttpServletRequest request,HttpServletResponse response,Object handler){
        if("POST".equals(request.getMethod()) || "PUT".equals(request.getMethod())){
          var session=request.getSession(false);
          if(session!=null)ValidationProgress.start(session.getId(),request.getHeader("X-Studio-Validation"));
        }
        return true;
      }
      @Override public void afterCompletion(HttpServletRequest request,HttpServletResponse response,
          Object handler,Exception error){ValidationProgress.finish();}
    }).addPathPatterns(base+"validate",base+"pricing/diagnose",base+"pricing",base+"process");
  }
}
