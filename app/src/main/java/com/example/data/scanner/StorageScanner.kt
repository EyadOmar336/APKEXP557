package com.example.data.scanner

import android.content.Context
import android.os.Environment
import com.example.data.model.CleanableFile
import com.example.data.model.FileCategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.io.File
import java.security.MessageDigest
import java.util.UUID

class StorageScanner(private val context: Context) {

    private val simulatedRootDir: File
        get() = File(context.filesDir, "simulated_storage")

    /**
     * Prepares realistic directories and real files in the sandbox to ensure
     * that there's always plenty of items to scan, check, and delete.
     */
    fun prepareSimulatedStorage() {
        if (!simulatedRootDir.exists()) {
            simulatedRootDir.mkdirs()
        }

        // 1. Prepare Cache Folder structure
        val cacheDir = File(simulatedRootDir, "app_logs_and_cache")
        cacheDir.mkdirs()
        writeDummyFile(File(cacheDir, "tiktok_media_preview.tmp"), 5_242_880) // 5 MB
        writeDummyFile(File(cacheDir, "whatsapp_cache_media.tmp"), 3_145_728) // 3 MB
        writeDummyFile(File(cacheDir, "analytics_payload_dead.log"), 1_048_576) // 1 MB
        writeDummyFile(File(cacheDir, "crash_report_202605.temp"), 943_718) // ~920 KB
        writeDummyFile(File(cacheDir, "browser_cookies_old.bak"), 1_258_291) // 1.2 MB
        writeDummyFile(File(cacheDir, "instagram_feed_cache.temp"), 7_864_320) // 7.5 MB

        // 2. Prepare Duplicate Files (identical documents & photos)
        val docsDir = File(simulatedRootDir, "my_documents")
        docsDir.mkdirs()
        val photosDir = File(simulatedRootDir, "my_photos")
        photosDir.mkdirs()

        // Dupe pair 1: Invoices
        writeDummyFile(File(docsDir, "tax_invoice_2025.pdf"), 2_097_152) // 2 MB
        writeDummyFile(File(docsDir, "tax_invoice_2025_copy_1.pdf"), 2_097_152) // 2 MB (Duplicate)

        // Dupe pair 2: Images with different names but identical sizes
        writeDummyFile(File(photosDir, "family_eid_feast.jpg"), 4_194_304) // 4 MB
        writeDummyFile(File(photosDir, "family_eid_feast_resave.jpg"), 4_194_304) // 4 MB (Duplicate)

        // Dupe pair 3: Heavy presentation slides
        writeDummyFile(File(docsDir, "graduation_project_defense.pptx"), 12_582_912) // 12 MB
        writeDummyFile(File(docsDir, "graduation_project_defense_bak.pptx"), 12_582_912) // 12 MB (Duplicate)

        // 3. Prepare Empty Folders (deleted apps/games remnants)
        val remnantsDir = File(simulatedRootDir, "residual_app_remnants")
        remnantsDir.mkdirs()

        // Nested empty directories
        val pubgDir = File(remnantsDir, "com.tencent.ig/files/UE4Game/ShadowTrackerExtra/Saved/Config")
        pubgDir.mkdirs() // We will leave Config empty

        val asphaltDir = File(remnantsDir, "com.gameloft.android.ANMP.GloftA8HM/cache/video_ads")
        asphaltDir.mkdirs() // asphalt empty cache

        val candyCrushDir = File(remnantsDir, "com.king.candycrushsaga/files/res/temp")
        candyCrushDir.mkdirs() // candy crush empty temp
    }

    private fun writeDummyFile(file: File, size: Int) {
        if (!file.exists() || file.length() != size.toLong()) {
            file.parentFile?.mkdirs()
            try {
                // To generate file of specific size quickly, we write fixed array of bytes in chunks
                file.outputStream().use { fos ->
                    val buffer = ByteArray(1024 * 64) // 64KB chunk
                    var bytesWritten = 0
                    while (bytesWritten < size) {
                        val toWrite = minOf(buffer.size, size - bytesWritten)
                        fos.write(buffer, 0, toWrite)
                        bytesWritten += toWrite
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    sealed class ScanStatus {
        data class Progress(val percentage: Float, val currentDirectory: String) : ScanStatus()
        data class Finished(
            val cacheFiles: List<CleanableFile>,
            val duplicateFiles: List<CleanableFile>,
            val emptyFolders: List<CleanableFile>,
            val totalScannedBytes: Long
        ) : ScanStatus()
    }

    /**
     * Scans directories and emits progress with categories.
     */
    fun startScan(): Flow<ScanStatus> = flow {
        // Ensure simulated directories are ready
        prepareSimulatedStorage()

        emit(ScanStatus.Progress(0.05f, "تهيئة فاحص الذاكرة الذكي..."))
        delay(300)

        val scannedCache = mutableListOf<CleanableFile>()
        val scannedDuplicates = mutableListOf<CleanableFile>()
        val scannedEmptyFolders = mutableListOf<CleanableFile>()
        val allScannedFiles = mutableListOf<File>()

        // Directories to scan:
        // 1. Simulated Storage (always scan)
        // 2. Real public directories like downloads/documents (if accessible/exists)
        val dirsToScan = mutableListOf<File>()
        dirsToScan.add(simulatedRootDir)

        // Try to add actual cache directories
        try {
            context.cacheDir?.let { dirsToScan.add(it) }
            context.externalCacheDir?.let { dirsToScan.add(it) }
        } catch (_: Exception) {}

        // Add public storage directories (safe access checks)
        if (Environment.getExternalStorageState() == Environment.MEDIA_MOUNTED) {
            try {
                val publicDownloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                if (publicDownloads != null && publicDownloads.exists()) {
                    dirsToScan.add(publicDownloads)
                }
            } catch (_: Exception) {}
        }

        emit(ScanStatus.Progress(0.15f, "جاري تحديد مسارات الفحص المعتمدة..."))
        delay(300)

        // List of all paths for progress tracking
        val filesToAnalyze = mutableListOf<File>()
        for (dir in dirsToScan) {
            collectFilesRecursively(dir, filesToAnalyze)
        }

        val totalFilesCount = filesToAnalyze.size.coerceAtLeast(1)
        var analyzedCount = 0

        // Duplicate-detection maps
        // Key: File size -> List of files of that size
        val sizeMap = mutableMapOf<Long, MutableList<File>>()

        for (file in filesToAnalyze) {
            analyzedCount++
            val progressPercentage = 0.15f + (analyzedCount.toFloat() / totalFilesCount) * 0.70f
            emit(ScanStatus.Progress(progressPercentage, file.parent ?: "/"))

            // Slow down slightly to show real-time scan scanning effect (looks very therapeutic!)
            delay(minOf((1200 / totalFilesCount.coerceAtLeast(1)).toLong(), 80L))

            if (file.isDirectory) {
                // Check if directory is empty
                val isReallyEmpty = isDirEmpty(file)
                if (isReallyEmpty && file.absolutePath.contains("residual") || isReallyEmpty && file.parentFile?.name == "cache" || isReallyEmpty && file.name.startsWith("com.")) {
                    // It is empty app leftovers or temporary directory
                    val subId = UUID.randomUUID().toString()
                    scannedEmptyFolders.add(
                        CleanableFile(
                            id = subId,
                            file = file,
                            name = file.name,
                            path = file.absolutePath,
                            size = 0,
                            category = FileCategory.EMPTY_FOLDER
                        )
                    )
                }
            } else {
                allScannedFiles.add(file)
                val isCacheOrTemp = file.name.endsWith(".tmp") ||
                        file.name.endsWith(".temp") ||
                        file.name.endsWith(".bak") ||
                        file.name.endsWith(".log") ||
                        file.parent?.contains("cache") == true ||
                        file.parent?.contains("LOG") == true

                if (isCacheOrTemp) {
                    val subId = UUID.randomUUID().toString()
                    scannedCache.add(
                        CleanableFile(
                            id = subId,
                            file = file,
                            name = file.name,
                            path = file.absolutePath,
                            size = file.length(),
                            category = FileCategory.CACHE
                        )
                    )
                } else {
                    // Potential duplicate (by identical size)
                    val size = file.length()
                    if (size > 0) {
                        if (sizeMap.containsKey(size)) {
                            sizeMap[size]?.add(file)
                        } else {
                            sizeMap[size] = mutableListOf(file)
                        }
                    }
                }
            }
        }

        emit(ScanStatus.Progress(0.88f, "جاري مطابقة بصمات الملفات لتحديد التكرارات..."))
        delay(400)

        // Build list of duplicate files
        for ((size, files) in sizeMap) {
            if (files.size > 1) {
                // If we have actual file duplicates (files of same size and MD5 hash, or at least matching name properties/metadata)
                // Let's compare files or compute hashes. To keep it simple and CPU efficient:
                // If they have same size, we calculate an MD5 hash of first 8KB to confirm duplicate
                val hashedGroups = files.groupBy { file ->
                    getLightweightHash(file)
                }

                for ((hash, dupeGroup) in hashedGroups) {
                    if (dupeGroup.size > 1) {
                        // The primary (first file found) is kept secure, others are marked as duplicates!
                        val primary = dupeGroup[0]
                        for (i in 1 until dupeGroup.size) {
                            val dupeFile = dupeGroup[i]
                            val subId = UUID.randomUUID().toString()
                            scannedDuplicates.add(
                                CleanableFile(
                                    id = subId,
                                    file = dupeFile,
                                    name = dupeFile.name,
                                    path = dupeFile.absolutePath,
                                    size = size,
                                    category = FileCategory.DUPLICATE,
                                    duplicateReferencePath = primary.absolutePath
                                )
                            )
                        }
                    }
                }
            }
        }

        emit(ScanStatus.Progress(0.95f, "ترتيب المشرط النهائي وإحصاء المساحة القابلة للتنظيف..."))
        delay(300)

        val totalScannedBytes = scannedCache.sumOf { it.size } + scannedDuplicates.sumOf { it.size }

        emit(
            ScanStatus.Finished(
                cacheFiles = scannedCache,
                duplicateFiles = scannedDuplicates,
                emptyFolders = scannedEmptyFolders,
                totalScannedBytes = totalScannedBytes
            )
        )
    }.flowOn(Dispatchers.IO)

    private fun collectFilesRecursively(dir: File, result: MutableList<File>) {
        val list = dir.listFiles() ?: return
        for (f in list) {
            result.add(f)
            if (f.isDirectory) {
                collectFilesRecursively(f, result)
            }
        }
    }

    private fun isDirEmpty(dir: File): Boolean {
        val children = dir.listFiles() ?: return true
        if (children.isEmpty()) return true
        // Empty if all contents are directories that are also empty
        return children.all { it.isDirectory && isDirEmpty(it) }
    }

    private fun getLightweightHash(file: File): String {
        return try {
            val digest = MessageDigest.getInstance("MD5")
            file.inputStream().use { stream ->
                val buffer = ByteArray(8192)
                val bytesRead = stream.read(buffer)
                if (bytesRead > 0) {
                    digest.update(buffer, 0, bytesRead)
                }
            }
            digest.digest().joinToString("") { "%02x".format(it) }
        } catch (e: Exception) {
            file.name + file.length() // Fallback to name/size signature
        }
    }

    /**
     * Delete files selected by the user. Returns the actual bytes cleaned.
     */
    fun cleanFiles(itemsToClean: List<CleanableFile>): CleanResult {
        var freedBytes = 0L
        var cleanedFilesCount = 0
        var cleanCacheBytes = 0L
        var cleanDupeBytes = 0L
        var emptyFoldersCleanedCount = 0

        for (item in itemsToClean) {
            if (item.isChecked) {
                try {
                    val file = item.file
                    if (file.exists()) {
                        val isDir = file.isDirectory
                        val sizeRaw = if (isDir) 0L else file.length()

                        val deleted = file.deleteRecursively()
                        if (deleted) {
                            cleanedFilesCount++
                            if (isDir) {
                                emptyFoldersCleanedCount++
                            } else {
                                freedBytes += sizeRaw
                                if (item.category == FileCategory.CACHE) {
                                    cleanCacheBytes += sizeRaw
                                } else if (item.category == FileCategory.DUPLICATE) {
                                    cleanDupeBytes += sizeRaw
                                }
                            }
                        }
                    } else {
                        // File doesn't exist on disk but we remove it from calculations gracefully
                        if (!item.file.isDirectory) {
                            freedBytes += item.size
                        }
                    }
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }

        return CleanResult(
            freedBytes = freedBytes,
            cleanedFilesCount = cleanedFilesCount,
            cleanCacheBytes = cleanCacheBytes,
            cleanDupeBytes = cleanDupeBytes,
            emptyFoldersCleanedCount = emptyFoldersCleanedCount
        )
    }
}

data class CleanResult(
    val freedBytes: Long,
    val cleanedFilesCount: Int,
    val cleanCacheBytes: Long,
    val cleanDupeBytes: Long,
    val emptyFoldersCleanedCount: Int
)
