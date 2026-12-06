package ru.eventnearby.model

import kotlinx.serialization.Serializable

@Serializable
data class CommentDto(
    val id: Int,
    val eventId: Int,
    val authorId: Int,
    val authorName: String,
    val text: String,
    val createdAt: String
)

@Serializable
data class CreateCommentRequest(val text: String)

@Serializable
data class CreateReportRequest(
    val reason: String,
    val comment: String? = null
)

@Serializable
data class ReportDto(
    val id: Int,
    val eventId: Int,
    val eventTitle: String,
    val reporterId: Int,
    val reporterName: String,
    val reason: String,
    val comment: String? = null,
    val status: String,
    val createdAt: String
)

@Serializable
data class UpdateReportRequest(val status: String)

@Serializable
data class UpdateEventStatusRequest(
    val status: String,
    val reason: String? = null
)

@Serializable
data class AdminUserDto(
    val id: Int,
    val email: String,
    val displayName: String,
    val role: String,
    val isBlocked: Boolean,
    val createdAt: String,
    val eventCount: Int,
    val reportCount: Int
)

@Serializable
data class BlockUserRequest(val blocked: Boolean)

@Serializable
data class SearchHistoryDto(
    val id: Int,
    val query: String,
    val createdAt: String
)