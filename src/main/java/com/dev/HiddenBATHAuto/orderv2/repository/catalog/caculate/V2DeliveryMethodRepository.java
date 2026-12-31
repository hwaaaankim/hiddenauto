package com.dev.HiddenBATHAuto.orderv2.repository.catalog.caculate;

import java.util.List;

import com.dev.HiddenBATHAuto.orderv2.model.caculate.DeliveryMethod;

public interface V2DeliveryMethodRepository extends com.dev.HiddenBATHAuto.orderv2.repository.catalog.V2ReadRepository<DeliveryMethod> {

	List<DeliveryMethod> findAllByOrderByMethodNameAsc();
}
