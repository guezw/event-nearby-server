package ru.eventnearby.model

import kotlinx.serialization.Serializable

@Serializable
data class ErrorResponse(val message: String)

@Serializable
data class RegisterRequest(
    val email: String,
    val displayName: String,
    val password: String
)

@Serializable
data class LoginRequest(val email: String, val password: String)

@Serializable
data class UpdateProfileRequest(
    val displayName: String? = null,
    val password: String? = null
)

@Serializable
data class UserDto(
    val id: Int,
    val email: String,
    val displayName: String,
    val role: String,
    val isBlocked: Boolean,
    val createdAt: String,
    val eventCount: Int = 0,
    val avatar: String? = null,
    )

@Serializable
data class AuthResponse(val token: String, val user: UserDto)

@Serializable
data class CategoryDto(
    val id: Int,
    val name: String,
    val colorHex: String,
    val iconName: String
)

@Serializable
data class EventDto(
    val id: Int,
    val title: String,
    val description: String,
    val categoryId: Int,
    val categoryName: String,
    val latitude: Double,
    val longitude: Double,
    val status: String,
    val expiresAt: String,
    val createdAt: String,
    val authorId: Int,
    val authorName: String,
    val distanceMeters: Int? = null,
    val isFavorite: Boolean = false,
    val commentCount: Int = 0
)

@Serializable
data class CreateEventRequest(
    val title: String,
    val description: String,
    val categoryId: Int,
    val latitude: Double,
    val longitude: Double,
    val expiresAt: String
)

@Serializable
data class UpdateEventRequest(
    val title: String? = null,
    val description: String? = null,
    val categoryId: Int? = null,
    val expiresAt: String? = null
)