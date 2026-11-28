package com.restaurant.user;

import jakarta.validation.constraints.Size;

public record ProfileUpdateRequest(
        @Size(max = 40) String phone,
        @Size(max = 200) String location) {
}
