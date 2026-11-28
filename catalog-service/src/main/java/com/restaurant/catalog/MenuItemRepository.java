package com.restaurant.catalog;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface MenuItemRepository extends JpaRepository<MenuItem, Integer> {
    @Query("select coalesce(max(item.id), 0) from MenuItem item")
    Integer findMaximumId();
}
