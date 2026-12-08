package com.yszln.android.androidkit.emulator.service

import com.yszln.android.androidkit.console.service.LogBus
import com.yszln.android.androidkit.emulator.model.SystemImageSpec
import com.yszln.android.androidkit.environment.service.SdkToolLocator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class SystemImageScanner(
    private val toolLocator: SdkToolLocator,
    private val logBus: LogBus,
    private val sdkRootOverride: File? = null
) {
    private fun resolveSdkRoot(): File? = sdkRootOverride ?: toolLocator.resolveAndroidSdkRoot()

    suspend fun listInstalledImages(): List<SystemImageSpec> = withContext(Dispatchers.IO) {
        val sdk = resolveSdkRoot() ?: return@withContext emptyList()
        val sysImgRoot = File(sdk, "system-images")
        if (!sysImgRoot.isDirectory) return@withContext emptyList()

        val result = mutableListOf<SystemImageSpec>()
        sysImgRoot.listFiles()?.filter { it.isDirectory && it.name.startsWith("android-") }?.forEach { apiDir ->
            val apiNum = Regex("""android-(\d+)""").find(apiDir.name)?.groupValues?.getOrNull(1)?.toIntOrNull()
                ?: return@forEach
            val verName = SystemImageSpec.apiToAndroidVersion(apiNum)

            apiDir.listFiles()?.filter { it.isDirectory }?.forEach { tagDir ->
                tagDir.listFiles()?.filter { it.isDirectory }?.forEach { abiDir ->
                    val valid = File(abiDir, "source.properties").isFile ||
                        File(abiDir, "system.img").isFile ||
                        File(abiDir, "kernel-ranchu").isFile ||
                        File(abiDir, "kernel-ranchu-64").isFile
                    if (valid) {
                        result.add(
                            SystemImageSpec(
                                sdkId = "system-images;${apiDir.name};${tagDir.name};${abiDir.name}",
                                apiLevel = apiNum,
                                androidVersionName = verName,
                                tagId = tagDir.name,
                                abi = abiDir.name,
                                relativeSysDir = "system-images/${apiDir.name}/${tagDir.name}/${abiDir.name}/"
                            )
                        )
                    }
                }
            }
        }

        result.sortedWith(
            compareByDescending<SystemImageSpec> { it.apiLevel }
                .thenBy {
                    when {
                        it.tagId.contains("playstore") -> 0
                        it.tagId.contains("google_apis") -> 1
                        else -> 2
                    }
                }
                .thenBy { it.abi }
        )
    }
}
