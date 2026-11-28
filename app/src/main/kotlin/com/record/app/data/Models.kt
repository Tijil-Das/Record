package com.record.app.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class StudentListFile(
    @SerialName("version") val version: Int = 1,
    @SerialName("updatedAt") val updatedAt: String = "",
    @SerialName("students") val students: List<StudentEntry> = emptyList()
)

@Serializable
data class StudentEntry(
    @SerialName("name") val name: String
)

@Serializable
data class StudentData(
    @SerialName("version") val version: Int = 1,
    @SerialName("name") val name: String = "",
    @SerialName("mobile") val mobile: String = "",
    @SerialName("email") val email: String = "",
    @SerialName("notes") val notes: String = "",
    @SerialName("photos") val photos: List<String> = emptyList(),
    @SerialName("completed") val completed: Boolean = false,
    @SerialName("createdAt") val createdAt: String = "",
    @SerialName("updatedAt") val updatedAt: String = ""
)
