package com.restaurant.catalog;

import java.util.List;

import com.restaurant.security.ResourceNotFoundException;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CatalogService {
    private final RestaurantRepository restaurantRepository;
    private final MenuItemRepository menuItemRepository;

    public CatalogService(RestaurantRepository restaurantRepository, MenuItemRepository menuItemRepository) {
        this.restaurantRepository = restaurantRepository;
        this.menuItemRepository = menuItemRepository;
    }

    @Transactional(readOnly = true)
    public List<RestaurantResponse> getRestaurants() {
        return restaurantRepository.findAll(Sort.by("name")).stream()
                .map(RestaurantResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public Restaurant requireRestaurant(String id) {
        return restaurantRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Restaurant not found."));
    }

    @Transactional
    public Restaurant createRestaurant(RestaurantRequest request) {
        Restaurant restaurant = new Restaurant();
        restaurant.setName(request.name().trim());
        restaurant.setAddress(request.address() == null ? "" : request.address().trim());
        return restaurantRepository.save(restaurant);
    }

    @Transactional
    public Restaurant updateRestaurant(String id, RestaurantRequest request) {
        Restaurant restaurant = requireRestaurant(id);
        restaurant.setName(request.name().trim());
        restaurant.setAddress(request.address() == null ? "" : request.address().trim());
        return restaurantRepository.save(restaurant);
    }

    @Transactional
    public void deleteRestaurant(String id) {
        restaurantRepository.delete(requireRestaurant(id));
    }

    @Transactional(readOnly = true)
    public List<MenuItemResponse> getMenu() {
        return menuItemRepository.findAll(Sort.by("id")).stream()
                .map(MenuItemResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public MenuItem requireMenuItem(Integer id) {
        return menuItemRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Menu item not found."));
    }

    @Transactional
    public MenuItem createMenuItem(MenuItemRequest request) {
        MenuItem item = new MenuItem();
        item.setId(menuItemRepository.findMaximumId() + 1);
        applyMenuRequest(item, request);
        return menuItemRepository.save(item);
    }

    @Transactional
    public MenuItem updateMenuItem(Integer id, MenuItemRequest request) {
        MenuItem item = requireMenuItem(id);
        applyMenuRequest(item, request);
        return menuItemRepository.save(item);
    }

    @Transactional
    public void deleteMenuItem(Integer id) {
        menuItemRepository.delete(requireMenuItem(id));
    }

    private void applyMenuRequest(MenuItem item, MenuItemRequest request) {
        item.setName(request.name().trim());
        item.setDescription(request.description() == null ? "" : request.description().trim());
        item.setPrice(request.price());
        item.setCategory(request.category() == null || request.category().isBlank()
                ? "Mains"
                : request.category().trim());
    }
}
