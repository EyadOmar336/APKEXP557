package com.example.data.model

import java.io.File

enum class FileCategory {
    CACHE,
    DUPLICATE,
    EMPTY_FOLDER
}

data class CleanableFile(
    val id: String,
    val file: File,
    val name: String,
    val path: String,
    val size: Long,
    val category: FileCategory,
    val isChecked: Boolean = true,
    val duplicateReferencePath: String? = null // For duplicate category
) {
    val sizeString: String
        get() = formatSize(size)

    companion object {
        fun formatSize(bytes: Long): String {
            if (bytes <= 0) return "0 B"
            val units = arrayOf("B", "KB", "MB", "GB", "TB")
            val digitGroups = (Math.log10(bytes.toDouble()) / Math.log10(1024.0)).toInt()
            return String.format("%.2f %s", bytes / Math.pow(1024.0, digitGroups.toDouble()), units[digitGroups])
        }
    }
}
