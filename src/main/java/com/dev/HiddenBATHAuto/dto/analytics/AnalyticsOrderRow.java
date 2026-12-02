package com.dev.HiddenBATHAuto.dto.analytics;

import java.time.LocalDateTime;
import com.dev.HiddenBATHAuto.model.auth.Company;
import com.dev.HiddenBATHAuto.model.auth.Member;
import com.dev.HiddenBATHAuto.model.caculate.DeliveryMethod;
import com.dev.HiddenBATHAuto.model.task.Order;
import com.dev.HiddenBATHAuto.model.task.OrderItem;
import com.dev.HiddenBATHAuto.model.task.OrderStatus;
import com.dev.HiddenBATHAuto.model.task.Task;

/** Scalar database row. toOrder creates detached read values, never managed entities. */
public record AnalyticsOrderRow(
        Long id, LocalDateTime createdAt, OrderStatus status, int quantity, int totalAmount, int supplyPrice, boolean standard,
        Long taskId, Long requesterId, String requesterName,
        Long companyId, String companyName, String companyProvince, String companyCity, String companyDistrict,
        String productName, String optionJson, Long methodId, String methodName, Long handlerId, String handlerName,
        LocalDateTime preferredDeliveryDate,
        String siteZipCode, String siteDoName, String siteSiName, String siteGuName, String siteRoadAddress, String siteDetailAddress,
        String zipCode, String doName, String siName, String guName, String roadAddress, String detailAddress) {
    public Order toOrder() {
        Order order=new Order();order.setId(id);order.setCreatedAt(createdAt);order.setStatus(status);order.setQuantity(quantity);
        order.setTotalAmount(totalAmount);order.setSupplyPrice(supplyPrice);order.setStandard(standard);
        if(taskId!=null){
            Task task=new Task();task.setId(taskId);
            if(requesterId!=null){
                Member member=new Member();member.setId(requesterId);member.setName(requesterName);
                if(companyId!=null){Company company=new Company();company.setId(companyId);company.setCompanyName(companyName);company.setDoName(companyProvince);company.setSiName(companyCity);company.setGuName(companyDistrict);member.setCompany(company);}
                task.setRequestedBy(member);
            }
            order.setTask(task);
        }
        OrderItem item=new OrderItem();item.setProductName(productName);item.setOptionJson(optionJson);order.setOrderItem(item);
        if(methodId!=null){DeliveryMethod method=new DeliveryMethod();method.setId(methodId);method.setMethodName(methodName);order.setDeliveryMethod(method);}
        if(handlerId!=null){Member handler=new Member();handler.setId(handlerId);handler.setName(handlerName);order.setAssignedDeliveryHandler(handler);}
        order.setPreferredDeliveryDate(preferredDeliveryDate);
        order.setSiteZipCode(siteZipCode);order.setSiteDoName(siteDoName);order.setSiteSiName(siteSiName);order.setSiteGuName(siteGuName);order.setSiteRoadAddress(siteRoadAddress);order.setSiteDetailAddress(siteDetailAddress);
        order.setZipCode(zipCode);order.setDoName(doName);order.setSiName(siName);order.setGuName(guName);order.setRoadAddress(roadAddress);order.setDetailAddress(detailAddress);
        return order;
    }
}
