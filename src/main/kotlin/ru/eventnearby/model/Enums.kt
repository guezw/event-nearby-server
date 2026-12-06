package ru.eventnearby.model

enum class Role { USER, ADMIN }

enum class Status { ACTIVE, ARCHIVED, HIDDEN, DELETED }

enum class ReportReason { FALSE_INFO, OBSCENE, SPAM, OTHER }

enum class ReportStatus { NEW, RESOLVED, REJECTED }