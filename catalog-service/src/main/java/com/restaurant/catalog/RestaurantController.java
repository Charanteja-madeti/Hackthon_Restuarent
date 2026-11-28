package com.restaurant.catalog;

import java.net.URI;
import java.util.List;

import com.restaurant.security.ResourceNotFoundException;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class RestaurantController {
    private final CatalogService catalogService;

    public RestaurantController(CatalogService catalogService) {
        this.catalogService = catalogService;
    }

    @GetMapping("/restaurants")
    public List<RestaurantResponse> getRestaurants() {
        return catalogService.getRestaurants();
    }

    @GetMapping("/restaurants/{id}")
    public RestaurantResponse getRestaurant(@PathVariable String id) {
        return RestaurantResponse.from(catalogService.requireRestaurant(id));
    }

    @PostMapping({"/restaurants", "/admin/restaurants"})
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<RestaurantResponse> createRestaurant(@Valid @RequestBody RestaurantRequest request) {
        Restaurant restaurant = catalogService.createRestaurant(request);
        return ResponseEntity.created(URI.create("/api/restaurants/" + restaurant.getId()))
                .body(RestaurantResponse.from(restaurant));
    }

    @PutMapping({"/restaurants/{id}", "/admin/restaurants/{id}"})
    @PreAuthorize("hasRole('ADMIN')")
    public RestaurantResponse updateRestaurant(
            @PathVariable String id,
            @Valid @RequestBody RestaurantRequest request) {
        return RestaurantResponse.from(catalogService.updateRestaurant(id, request));
    }

    @DeleteMapping({"/restaurants/{id}", "/admin/restaurants/{id}"})
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> deleteRestaurant(@PathVariable String id) {
        catalogService.deleteRestaurant(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/menu")
    public List<MenuItemResponse> getMenu() {
        return catalogService.getMenu();
    }

    @GetMapping("/menu/{id}")
    public MenuItemResponse getMenuItem(@PathVariable Integer id) {
        return MenuItemResponse.from(catalogService.requireMenuItem(id));
    }

    @PostMapping({"/menu", "/admin/menu"})
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<MenuItemResponse> createMenuItem(@Valid @RequestBody MenuItemRequest request) {
        MenuItem item = catalogService.createMenuItem(request);
        return ResponseEntity.created(URI.create("/api/menu/" + item.getId()))
                .body(MenuItemResponse.from(item));
    }

    @PutMapping({"/menu/{id}", "/admin/menu/{id}"})
    @PreAuthorize("hasRole('ADMIN')")
    public MenuItemResponse updateMenuItem(
            @PathVariable Integer id,
            @Valid @RequestBody MenuItemRequest request) {
        return MenuItemResponse.from(catalogService.updateMenuItem(id, request));
    }

    @DeleteMapping({"/menu/{id}", "/admin/menu/{id}"})
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> deleteMenuItem(@PathVariable Integer id) {
        catalogService.deleteMenuItem(id);
        return ResponseEntity.noContent().build();
    }
}