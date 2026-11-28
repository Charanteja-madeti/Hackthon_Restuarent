package com.restaurant.orders;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

public interface OrderRepository extends JpaRepository<OrderEntity, String> {
    List<OrderEntity> findByUserId(String userId, Sort sort);
    List<OrderEntity> findByDeliveryAgentId(String deliveryAgentId, Sort sort);
    List<OrderEntity> findByStatusAndDeliveryAgentIdIsNull(String status, Sort sort);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select order from OrderEntity order where order.id = :id")
    Optional<OrderEntity> findByIdForUpdate(@Param("id") String id);
}
