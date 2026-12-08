package com.yszln.android.androidkit.keystore.service

import com.yszln.android.androidkit.core.service.ConfigRepository
import com.yszln.android.androidkit.core.service.NotificationCenter
import com.yszln.android.androidkit.keystore.model.AabSigningDraft
import com.yszln.android.androidkit.keystore.model.KeystoreProfile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

data class KeystoreUiState(
    val draft: AabSigningDraft = AabSigningDraft(),
    val showPackageSigningDialog: Boolean = false,
    val showDialog: Boolean = false,
    val editingProfile: KeystoreProfile? = null,
    val showManageListDialog: Boolean = false
)

class KeystoreController(
    val keystoreService: KeystoreService,
    private val configRepository: ConfigRepository,
    private val notifications: NotificationCenter,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
) {
    private val _state = MutableStateFlow(KeystoreUiState())
    val state: StateFlow<KeystoreUiState> = _state.asStateFlow()

    private var aliasProbeJob: Job? = null

    val keystoresDir: File
        get() = configRepository.keystoresDir

    val configuredJavaPath: String
        get() = configRepository.config.value.javaPath

    /**
     * 按照 Android Studio 签名规则一键随机生成 `.jks` 签名，自动与目标包名绑定并持久化保存到数据库。
     */
    fun generateAndBindRandomKeystore(fallbackPackageName: String = "") {
        if (_state.value.draft.isGeneratingRandom) return
        val targetPkg = _state.value.draft.packageName.trim().ifBlank { fallbackPackageName.trim() }
        val existingForPkg = configRepository.findKeystoreForPackage(targetPkg)

        scope.launch {
            _state.update { s ->
                s.copy(
                    draft = s.draft.copy(
                        isGeneratingRandom = true,
                        statusMessage = "正在按 Android Studio 规则自动生成 2048-bit RSA 签名 (Alias: key0)...",
                        isStatusError = false
                    )
                )
            }

            keystoreService.generateAndroidStudioKeystore(
                outputDir = configRepository.keystoresDir,
                packageName = targetPkg,
                existingId = existingForPkg?.id,
                configuredJavaPath = configRepository.config.value.javaPath
            ).onSuccess { generated ->
                val saved = configRepository.upsertKeystoreProfile(generated, selectIt = true)
                _state.update { s ->
                    s.copy(
                        draft = AabSigningDraft(
                            matchedProfileId = saved.id,
                            packageName = saved.packageName,
                            name = saved.name,
                            keystorePath = saved.keystorePath,
                            storePassword = saved.storePassword,
                            keyAlias = saved.keyAlias,
                            keyPassword = saved.keyPassword,
                            discoveredAliases = listOf(saved.keyAlias),
                            isAutoMatched = saved.packageName.isNotBlank(),
                            isLoadingAliases = false,
                            isGeneratingRandom = false,
                            statusMessage = if (saved.packageName.isNotBlank()) {
                                "已按 Android Studio 规则生成随机签名并绑定包名 [${saved.packageName}] (Alias: ${saved.keyAlias})"
                            } else {
                                "已按 Android Studio 规则生成随机签名并保存到签名库 (Alias: ${saved.keyAlias})"
                            },
                            isStatusError = false
                        )
                    )
                }
                val targetLabel = saved.packageName.ifBlank { File(saved.keystorePath).name }
                notifications.show("已生成随机签名并自动绑定: $targetLabel")
            }.onFailure { e ->
                val errMsg = e.message ?: "自动生成随机签名失败"
                _state.update { s ->
                    s.copy(
                        draft = s.draft.copy(
                            isGeneratingRandom = false,
                            statusMessage = errMsg,
                            isStatusError = true
                        )
                    )
                }
                notifications.show(errMsg, isError = true)
            }
        }
    }

    /**
     * 当加载新的安装包后，以新包为准：按包名在「包名-签名-密码」数据库中查找已保存配置并填充，无匹配则重置旧包残留。
     */
    fun onPackageLoaded(packageName: String): KeystoreProfile? {
        val cleanPkg = packageName.trim()
        val matched = configRepository.findKeystoreForPackage(cleanPkg)
        if (matched != null) {
            configRepository.selectKeystoreProfile(matched.id)
            _state.update { s ->
                s.copy(
                    draft = AabSigningDraft(
                        matchedProfileId = matched.id,
                        packageName = cleanPkg,
                        name = matched.name,
                        keystorePath = matched.keystorePath,
                        storePassword = matched.storePassword,
                        keyAlias = matched.keyAlias,
                        keyPassword = matched.keyPassword.ifEmpty { matched.storePassword },
                        discoveredAliases = listOfNotNull(matched.keyAlias.takeIf { it.isNotBlank() }),
                        isAutoMatched = true,
                        statusMessage = "已自动加载包名 [$cleanPkg] 的默认签名配置",
                        isStatusError = false
                    )
                )
            }
            triggerAutoAliasDiscovery()
            return matched
        } else {
            _state.update { s ->
                val cur = s.draft
                val keepSimultaneousDrop = !cur.isAutoMatched && cur.matchedProfileId == null && cur.packageName.isBlank() &&
                    (cur.keystorePath.isNotBlank() || cur.storePassword.isNotEmpty())
                s.copy(
                    draft = if (keepSimultaneousDrop) {
                        cur.copy(
                            packageName = cleanPkg,
                            statusMessage = if (cleanPkg.isNotBlank()) "首次配置 [$cleanPkg]，安装后将自动保存" else null,
                            isStatusError = false
                        )
                    } else {
                        AabSigningDraft(
                            packageName = cleanPkg,
                            statusMessage = if (cleanPkg.isNotBlank()) "尚未配置 [$cleanPkg] 签名，请选择已有签名、自定义或随机生成签名" else null,
                            isStatusError = false
                        )
                    }
                )
            }
            return null
        }
    }

    fun updateDraft(transform: (AabSigningDraft) -> AabSigningDraft) {
        val prev = _state.value.draft
        _state.update { s ->
            val next = transform(s.draft).copy(statusMessage = null, isStatusError = false)
            s.copy(draft = next)
        }
        val current = _state.value.draft
        if (prev.keystorePath != current.keystorePath || prev.storePassword != current.storePassword) {
            triggerAutoAliasDiscovery()
        }
    }

    fun refreshDraftAliasesManually() {
        val cur = _state.value.draft
        if (cur.keystorePath.isBlank() || cur.storePassword.isEmpty()) return
        aliasProbeJob?.cancel()
        aliasProbeJob = scope.launch {
            _state.update { it.copy(draft = it.draft.copy(isLoadingAliases = true)) }
            keystoreService.loadKeyAliases(cur.keystorePath, cur.storePassword)
                .onSuccess { aliases ->
                    _state.update { s ->
                        val d = s.draft
                        val resolvedAlias = if (d.keyAlias.isBlank() || d.keyAlias !in aliases) aliases.first() else d.keyAlias
                        s.copy(
                            draft = d.copy(
                                keyAlias = resolvedAlias,
                                keyPassword = d.keyPassword.ifEmpty { d.storePassword },
                                discoveredAliases = aliases,
                                isLoadingAliases = false,
                                statusMessage = "已读取密钥别名: ${aliases.joinToString()}",
                                isStatusError = false
                            )
                        )
                    }
                }
                .onFailure { e ->
                    _state.update { s ->
                        s.copy(
                            draft = s.draft.copy(
                                isLoadingAliases = false,
                                statusMessage = e.message ?: "读取密钥别名失败",
                                isStatusError = true
                            )
                        )
                    }
                }
        }
    }

    private fun triggerAutoAliasDiscovery() {
        aliasProbeJob?.cancel()
        val snapshot = _state.value.draft
        val path = snapshot.keystorePath.trim()
        val storePass = snapshot.storePassword
        if (path.isEmpty() || storePass.isEmpty() || !File(path).isFile) return

        aliasProbeJob = scope.launch {
            delay(220L)
            keystoreService.loadKeyAliases(path, storePass)
                .onSuccess { aliases ->
                    _state.update { s ->
                        val d = s.draft
                        if (d.keystorePath.trim() != path || d.storePassword != storePass) return@update s
                        val resolvedAlias = if (d.keyAlias.isBlank() || d.keyAlias !in aliases) aliases.first() else d.keyAlias
                        s.copy(
                            draft = d.copy(
                                keyAlias = resolvedAlias,
                                keyPassword = d.keyPassword.ifEmpty { d.storePassword },
                                discoveredAliases = aliases,
                                isLoadingAliases = false,
                                statusMessage = if (d.isStatusError) null else d.statusMessage,
                                isStatusError = false
                            )
                        )
                    }
                }
        }
    }

    /**
     * 处理拖入签名文件（Keystore）。
     */
    fun applyDroppedKeystoreFile(file: File) {
        val absPath = file.absolutePath
        _state.update { s ->
            val d = s.draft
            s.copy(
                draft = d.copy(
                    keystorePath = absPath,
                    name = d.name.ifBlank { file.nameWithoutExtension },
                    isAutoMatched = false,
                    statusMessage = "已拖入签名文件: ${file.name}",
                    isStatusError = false
                )
            )
        }
        triggerAutoAliasDiscovery()
    }

    /**
     * 处理拖入密码文本/配置文件，自动解析填充签名密码（及文件中附带的别名/密钥密码）。
     */
    fun applyDroppedPasswordFile(file: File, targetKeyPasswordOnly: Boolean = false) {
        KeystoreDropHelper.parsePasswordFile(file)
            .onSuccess { parsed ->
                _state.update { s ->
                    val d = s.draft
                    val nextDraft = if (targetKeyPasswordOnly) {
                        d.copy(
                            keyPassword = parsed.keyPassword,
                            statusMessage = "已从 ${file.name} 填入密钥密码",
                            isStatusError = false
                        )
                    } else {
                        d.copy(
                            storePassword = parsed.storePassword,
                            keyPassword = parsed.keyPassword,
                            keyAlias = if (parsed.keyAlias.isNotBlank() && d.keyAlias.isBlank()) parsed.keyAlias else d.keyAlias,
                            keystorePath = if (parsed.keystorePath.isNotBlank() && d.keystorePath.isBlank()) parsed.keystorePath else d.keystorePath,
                            statusMessage = "已从文件 ${file.name} 读取签名密码",
                            isStatusError = false
                        )
                    }
                    s.copy(draft = nextDraft)
                }
                triggerAutoAliasDiscovery()
            }
            .onFailure { e ->
                val errMsg = e.message ?: "无法读取密码文件"
                _state.update { s -> s.copy(draft = s.draft.copy(statusMessage = errMsg, isStatusError = true)) }
                notifications.show(errMsg, isError = true)
            }
    }

    /**
     * 从数据库列表中点选某条已保存记录，应用到当前 AAB。
     */
    fun selectProfile(id: String) {
        val profile = configRepository.config.value.keystoreProfiles.firstOrNull { it.id == id } ?: return
        configRepository.selectKeystoreProfile(id)
        _state.update { s ->
            val currentPkg = s.draft.packageName
            // 若当前已加载 AAB 包名与所选模板不同，保留当前 AAB 的包名以便安装时也为新包名自动关联保存
            val effectivePkg = currentPkg.ifBlank { profile.packageName }
            val samePkg = profile.packageName.isNotBlank() && profile.packageName == effectivePkg
            s.copy(
                draft = AabSigningDraft(
                    matchedProfileId = if (samePkg || effectivePkg.isBlank()) profile.id else null,
                    packageName = effectivePkg,
                    name = profile.name,
                    keystorePath = profile.keystorePath,
                    storePassword = profile.storePassword,
                    keyAlias = profile.keyAlias,
                    keyPassword = profile.keyPassword.ifEmpty { profile.storePassword },
                    discoveredAliases = listOfNotNull(profile.keyAlias.takeIf { it.isNotBlank() }),
                    isAutoMatched = samePkg,
                    statusMessage = "已选用签名配置: ${profile.displayTitle}",
                    isStatusError = false
                )
            )
        }
        triggerAutoAliasDiscovery()
    }

    /**
     * 安装前校验当前草稿签名信息，若别名未填则自动读取唯一别名，校验通过后自动保存到「包名-签名-密码」数据库。
     */
    suspend fun resolveAndSaveProfileForInstall(fallbackPackageName: String): Result<KeystoreProfile> = runCatching {
        val d = _state.value.draft
        val ksPath = d.keystorePath.trim()
        require(ksPath.isNotEmpty()) { "请先选择或拖入自定义签名文件 (.jks / .keystore / .p12)" }
        require(d.storePassword.isNotEmpty()) { "请输入签名密码，或直接将密码文本文件拖入密码框" }

        var resolvedAlias = d.keyAlias.trim()
        if (resolvedAlias.isEmpty()) {
            val aliases = keystoreService.loadKeyAliases(ksPath, d.storePassword).getOrThrow()
            resolvedAlias = aliases.first()
        }

        val effectivePkg = d.packageName.trim().ifBlank { fallbackPackageName.trim() }
        val existingForPkg = configRepository.findKeystoreForPackage(effectivePkg)
        val profileId = d.matchedProfileId
            ?.takeIf { id ->
                val existing = configRepository.config.value.keystoreProfiles.firstOrNull { it.id == id }
                existing != null && (existing.packageName.isBlank() || existing.packageName == effectivePkg || effectivePkg.isBlank())
            }
            ?: existingForPkg?.id
            ?: UUID.randomUUID().toString()

        val candidate = KeystoreProfile(
            id = profileId,
            packageName = effectivePkg,
            name = d.name.trim().ifBlank {
                effectivePkg.ifBlank { File(ksPath).nameWithoutExtension.ifBlank { "自定义签名" } }
            },
            keystorePath = ksPath,
            storePassword = d.storePassword,
            keyAlias = resolvedAlias,
            keyPassword = d.keyPassword.ifEmpty { d.storePassword },
            updatedAt = System.currentTimeMillis()
        )

        keystoreService.validateProfile(candidate).getOrThrow()
        val saved = configRepository.upsertKeystoreProfile(candidate, selectIt = true)

        _state.update { s ->
            s.copy(
                draft = s.draft.copy(
                    matchedProfileId = saved.id,
                    packageName = saved.packageName,
                    name = saved.name,
                    keyAlias = saved.keyAlias,
                    keyPassword = saved.keyPassword,
                    isAutoMatched = saved.packageName.isNotBlank(),
                    statusMessage = if (saved.packageName.isNotBlank()) "已验证并保存 [${saved.packageName}] 的默认签名配置" else "已验证并保存签名配置",
                    isStatusError = false
                )
            )
        }
        saved
    }

    fun saveDraftExplicitly(fallbackPackageName: String = "", onSaved: ((KeystoreProfile) -> Unit)? = null) {
        scope.launch {
            resolveAndSaveProfileForInstall(fallbackPackageName)
                .onSuccess { saved ->
                    _state.update { it.copy(showPackageSigningDialog = false) }
                    val label = saved.packageName.ifBlank { saved.name }
                    notifications.show("已保存签名与密码配置: $label")
                    onSaved?.invoke(saved)
                }
                .onFailure { e ->
                    val errMsg = e.message ?: "签名校验失败"
                    _state.update { s -> s.copy(draft = s.draft.copy(statusMessage = errMsg, isStatusError = true)) }
                    notifications.show(errMsg, isError = true)
                }
        }
    }

    fun openPackageSigningDialog(packageName: String = "") {
        val cleanPkg = packageName.trim()
        if (cleanPkg.isNotEmpty() && _state.value.draft.packageName != cleanPkg) {
            onPackageLoaded(cleanPkg)
        }
        _state.update { it.copy(showPackageSigningDialog = true) }
    }

    fun closePackageSigningDialog() {
        _state.update { it.copy(showPackageSigningDialog = false) }
    }

    fun openDialog(profile: KeystoreProfile? = null, defaultPackageName: String = "") {
        val initial = profile ?: if (defaultPackageName.isNotBlank()) {
            KeystoreProfile(
                id = UUID.randomUUID().toString(),
                packageName = defaultPackageName,
                name = defaultPackageName,
                keystorePath = "",
                storePassword = "",
                keyAlias = "",
                keyPassword = ""
            )
        } else null
        _state.update { it.copy(showDialog = true, editingProfile = initial) }
    }

    fun closeDialog() {
        _state.update { it.copy(showDialog = false, editingProfile = null) }
    }

    fun openManageListDialog() {
        _state.update { it.copy(showManageListDialog = true) }
    }

    fun closeManageListDialog() {
        _state.update { it.copy(showManageListDialog = false) }
    }

    fun saveProfile(profile: KeystoreProfile) {
        val saved = configRepository.upsertKeystoreProfile(profile, selectIt = true)
        closeDialog()
        // 若当前草稿为空或正对应此包名/记录，则同步刷新草稿
        val curDraft = _state.value.draft
        if (curDraft.matchedProfileId == saved.id ||
            (saved.packageName.isNotBlank() && curDraft.packageName == saved.packageName) ||
            curDraft.keystorePath.isBlank()
        ) {
            selectProfile(saved.id)
        }
        notifications.show("已保存签名配置: ${saved.displayTitle}")
    }

    fun deleteProfile(id: String) {
        configRepository.deleteKeystoreProfile(id)
        _state.update { s ->
            if (s.draft.matchedProfileId == id) {
                s.copy(draft = s.draft.copy(matchedProfileId = null, isAutoMatched = false))
            } else s
        }
        notifications.show("已删除签名配置")
    }

    fun activeProfileOrNull(): KeystoreProfile? {
        val cfg = configRepository.config.value
        val curPkg = _state.value.draft.packageName.trim()
        if (curPkg.isNotEmpty()) {
            configRepository.findKeystoreForPackage(curPkg)?.let { return it }
        }
        return cfg.keystoreProfiles.firstOrNull { it.id == cfg.selectedKeystoreId }
            ?: cfg.keystoreProfiles.firstOrNull()
    }
}
