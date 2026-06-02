package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.db.CleanHistoryDatabase
import com.example.data.db.CleanHistoryEntity
import com.example.data.model.CleanableFile
import com.example.data.model.FileCategory
import com.example.data.repository.CleanRepository
import com.example.data.scanner.CleanResult
import com.example.data.scanner.StorageScanner
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed class UiState {
    object Idle : UiState()
    data class Scanning(val progress: Float, val currentPath: String) : UiState()
    data class ScanResults(
        val cacheFiles: List<CleanableFile>,
        val duplicateFiles: List<CleanableFile>,
        val emptyFolders: List<CleanableFile>,
        val totalSize: Long,
        val appCacheCount: Int,
        val duplicatesCount: Int,
        val emptyFoldersCount: Int
    ) : UiState()
    data class CleanSuccess(
        val freedBytes: Long,
        val cleanedFilesCount: Int,
        val cacheFreed: Long,
        val duplicatesFreed: Long,
        val emptyFoldersCleanedCount: Int
    ) : UiState()
}

class CleanViewModel(
    application: Application,
    private val repository: CleanRepository,
    private val scanner: StorageScanner
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow<UiState>(UiState.Idle)
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    // Observe historical cleanup data
    val cleaningHistory: StateFlow<List<CleanHistoryEntity>> = repository.allHistory
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val totalLifetimeCleanedSpace: StateFlow<Long?> = repository.totalSpaceCleaned
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = 0L
        )

    // Current lists of found files (for UI manipulation prior to cleaning)
    private var currentCacheList = mutableListOf<CleanableFile>()
    private var currentDuplicatesList = mutableListOf<CleanableFile>()
    private var currentEmptyFoldersList = mutableListOf<CleanableFile>()

    fun startScan() {
        viewModelScope.launch {
            scanner.startScan().collect { status ->
                when (status) {
                    is StorageScanner.ScanStatus.Progress -> {
                        _uiState.value = UiState.Scanning(status.percentage, status.currentDirectory)
                    }
                    is StorageScanner.ScanStatus.Finished -> {
                        currentCacheList = status.cacheFiles.toMutableList()
                        currentDuplicatesList = status.duplicateFiles.toMutableList()
                        currentEmptyFoldersList = status.emptyFolders.toMutableList()

                        updateResultsState()
                    }
                }
            }
        }
    }

    private fun updateResultsState() {
        val totalSize = currentCacheList.filter { it.isChecked }.sumOf { it.size } +
                currentDuplicatesList.filter { it.isChecked }.sumOf { it.size }

        _uiState.value = UiState.ScanResults(
            cacheFiles = currentCacheList.toList(),
            duplicateFiles = currentDuplicatesList.toList(),
            emptyFolders = currentEmptyFoldersList.toList(),
            totalSize = totalSize,
            appCacheCount = currentCacheList.size,
            duplicatesCount = currentDuplicatesList.size,
            emptyFoldersCount = currentEmptyFoldersList.size
        )
    }

    fun toggleItemChecked(id: String, category: FileCategory) {
        when (category) {
            FileCategory.CACHE -> {
                val index = currentCacheList.indexOfFirst { it.id == id }
                if (index != -1) {
                    val item = currentCacheList[index]
                    currentCacheList[index] = item.copy(isChecked = !item.isChecked)
                }
            }
            FileCategory.DUPLICATE -> {
                val index = currentDuplicatesList.indexOfFirst { it.id == id }
                if (index != -1) {
                    val item = currentDuplicatesList[index]
                    currentDuplicatesList[index] = item.copy(isChecked = !item.isChecked)
                }
            }
            FileCategory.EMPTY_FOLDER -> {
                val index = currentEmptyFoldersList.indexOfFirst { it.id == id }
                if (index != -1) {
                    val item = currentEmptyFoldersList[index]
                    currentEmptyFoldersList[index] = item.copy(isChecked = !item.isChecked)
                }
            }
        }
        updateResultsState()
    }

    fun toggleCategoryAll(category: FileCategory, isChecked: Boolean) {
        when (category) {
            FileCategory.CACHE -> {
                currentCacheList = currentCacheList.map { it.copy(isChecked = isChecked) }.toMutableList()
            }
            FileCategory.DUPLICATE -> {
                currentDuplicatesList = currentDuplicatesList.map { it.copy(isChecked = isChecked) }.toMutableList()
            }
            FileCategory.EMPTY_FOLDER -> {
                currentEmptyFoldersList = currentEmptyFoldersList.map { it.copy(isChecked = isChecked) }.toMutableList()
            }
        }
        updateResultsState()
    }

    fun startClean() {
        val results = _uiState.value as? UiState.ScanResults ?: return
        viewModelScope.launch {
            val itemsToClean = mutableListOf<CleanableFile>().apply {
                addAll(results.cacheFiles)
                addAll(results.duplicateFiles)
                addAll(results.emptyFolders)
            }

            // Perform actual physical removal of checked items
            val cleanResult = scanner.cleanFiles(itemsToClean)

            // Log details in Room Database for future progress screens
            if (cleanResult.freedBytes > 0 || cleanResult.emptyFoldersCleanedCount > 0) {
                repository.insertHistory(
                    CleanHistoryEntity(
                        totalSizeCleaned = cleanResult.freedBytes,
                        filesCountCleaned = cleanResult.cleanedFilesCount,
                        cacheCleaned = cleanResult.cleanCacheBytes,
                        duplicatesCleaned = cleanResult.cleanDupeBytes,
                        emptyFoldersCleaned = cleanResult.emptyFoldersCleanedCount
                    )
                )
            }

            // Reset list state
            currentCacheList.clear()
            currentDuplicatesList.clear()
            currentEmptyFoldersList.clear()

            // Update state
            _uiState.value = UiState.CleanSuccess(
                freedBytes = cleanResult.freedBytes,
                cleanedFilesCount = cleanResult.cleanedFilesCount,
                cacheFreed = cleanResult.cleanCacheBytes,
                duplicatesFreed = cleanResult.cleanDupeBytes,
                emptyFoldersCleanedCount = cleanResult.emptyFoldersCleanedCount
            )
        }
    }

    fun handleBackPressed() {
        _uiState.value = UiState.Idle
    }

    fun clearLogHistory() {
        viewModelScope.launch {
            repository.clearHistory()
        }
    }

    class Factory(private val application: Application) : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(CleanViewModel::class.java)) {
                val db = CleanHistoryDatabase.getDatabase(application)
                val repository = CleanRepository(db.cleanHistoryDao())
                val scanner = StorageScanner(application)
                @Suppress("UNCHECKED_CAST")
                return CleanViewModel(application, repository, scanner) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class")
        }
    }
}
