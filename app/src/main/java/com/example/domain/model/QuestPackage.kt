package com.example.domain.model

data class QuestPackage(
    val packageName: String,
    val isSystemApp: Boolean = false,
    val isSelected: Boolean = false
) {
    val simpleName: String
        get() = packageName.substringAfterLast('.')
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
}
