package com.dev.HiddenBATHAuto.orderv2.repository.order;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.dev.HiddenBATHAuto.orderv2.model.task.OrderImage;

@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "hiddenauto.order-v2.enabled", havingValue = "true")
@org.springframework.context.annotation.Conditional(com.dev.HiddenBATHAuto.orderv2.V2DevDatabase.class)
@Repository
public interface V2OrderImageRepository extends JpaRepository<OrderImage, Long>{
	List<OrderImage> findByOrderIsNullAndTypeAndPathContaining(String type, String pathKeyword);
	
	List<OrderImage> findByOrder_IdInAndTypeIgnoreCase(Collection<Long> orderIds, String type);

    Optional<OrderImage> findByIdAndOrder_IdAndTypeIgnoreCase(Long id, Long orderId, String type);
}
