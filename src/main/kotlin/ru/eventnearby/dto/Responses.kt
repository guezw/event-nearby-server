package ru.eventnearby.dto

import kotlinx.serialization.Serializable

@Serializable
data class BlockUserResponse(
    val id: Int,
    val isBlocked: Boolean
)

@Serializable
data class ReportCreatedResponse(
    val id: Int,
    val status: String
)