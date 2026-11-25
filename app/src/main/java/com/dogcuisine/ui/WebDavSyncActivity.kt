package com.dogcuisine.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.dogcuisine.App
import com.dogcuisine.R
import com.dogcuisine.sync.WebDavSyncConfig
import com.dogcuisine.sync.WebDavSyncManager
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * 单条配置的上传结果，用于在页面逐条展示并行上传的状态。
 */
private data class AccountUploadResult(
    val accountName: String,
    val url: String,
    val success: Boolean,
    val message: String
)

class WebDavSyncActivity : AppCompatActivity() {

    companion object {
        fun createIntent(context: Context): Intent {
            return Intent(context, WebDavSyncActivity::class.java)
        }
    }

    private lateinit var ioExecutor: ExecutorService
    private lateinit var loadingDialogHelper: LoadingDialogHelper

    private var isSyncing by mutableStateOf(false)
    private var isVerifying by mutableStateOf(false)
    private var syncStatus by mutableStateOf("")
    private var verifyResult by mutableStateOf<WebDavSyncManager.VerifyResult?>(null)

    private var configs by mutableStateOf<List<WebDavSyncConfig>>(emptyList())
    private var selectedId by mutableStateOf("")
    private var uploadResults by mutableStateOf<List<AccountUploadResult>>(emptyList())

    private var showConfigDialog by mutableStateOf(false)
    private var editingConfig by mutableStateOf<WebDavSyncConfig?>(null)
    private var formName by mutableStateOf("")
    private var formUrl by mutableStateOf("")
    private var formUser by mutableStateOf("")
    private var formPass by mutableStateOf("")
    private var formPasswordVisible by mutableStateOf(false)
    private var deleteTarget by mutableStateOf<WebDavSyncConfig?>(null)
    private var showRestoreConfirm by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ComposeSystemBarDelegate.install(this)
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (!isSyncing && !isVerifying) {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                    isEnabled = true
                }
            }
        })

        val app = App.getInstance()
        ioExecutor = app.ioExecutor()
        loadingDialogHelper = LoadingDialogHelper(this)
        syncStatus = getString(R.string.webdav_sync_info)
        refreshConfigs()

        setContent {
            DogCuisineTheme {
                WebDavSyncScreen(
                    isSyncing = isSyncing,
                    isVerifying = isVerifying,
                    configs = configs,
                    selectedId = selectedId,
                    uploadResults = uploadResults,
                    syncStatus = syncStatus,
                    verifyResult = verifyResult,
                    showConfigDialog = showConfigDialog,
                    isEditing = editingConfig != null,
                    formName = formName,
                    formUrl = formUrl,
                    formUser = formUser,
                    formPass = formPass,
                    formPasswordVisible = formPasswordVisible,
                    deleteTarget = deleteTarget,
                    showRestoreConfirm = showRestoreConfirm,
                    selectedConfig = selectedConfig(),
                    onBack = {
                        if (!isSyncing && !isVerifying) {
                            finish()
                        }
                    },
                    onSelectConfig = { selectConfig(it) },
                    onAddClick = { openAddDialog() },
                    onEditClick = { openEditDialog(it) },
                    onDeleteClick = { deleteTarget = it },
                    onDismissDelete = { deleteTarget = null },
                    onConfirmDelete = { confirmDelete() },
                    onUploadClick = { startUploadAll() },
                    onRestoreClick = { startRestore() },
                    onVerifyClick = { startVerify() },
                    onDismissRestore = { showRestoreConfirm = false },
                    onConfirmRestore = {
                        showRestoreConfirm = false
                        selectedConfig()?.let { performRestore(it) }
                    },
                    onDismissConfigDialog = {
                        showConfigDialog = false
                        editingConfig = null
                    },
                    onConfirmConfig = { saveConfigForm() },
                    onFormNameChange = { formName = it },
                    onFormUrlChange = { formUrl = it },
                    onFormUserChange = { formUser = it },
                    onFormPassChange = { formPass = it },
                    onFormPasswordVisibleChange = { formPasswordVisible = it }
                )
            }
        }
    }

    private fun refreshConfigs() {
        configs = WebDavSyncConfig.loadAll(this)
        selectedId = WebDavSyncConfig.getSelectedId(this)
    }

    private fun selectedConfig(): WebDavSyncConfig? {
        return configs.firstOrNull { it.id == selectedId } ?: configs.firstOrNull()
    }

    private fun clearOperationResults() {
        uploadResults = emptyList()
        verifyResult = null
    }

    private fun selectConfig(id: String) {
        if (isSyncing || isVerifying || selectedId == id) {
            return
        }
        WebDavSyncConfig.setSelectedId(this, id)
        selectedId = id
        verifyResult = null
    }

    private fun openAddDialog() {
        if (isSyncing || isVerifying) {
            return
        }
        editingConfig = null
        formName = ""
        formUrl = ""
        formUser = ""
        formPass = ""
        formPasswordVisible = false
        showConfigDialog = true
    }

    private fun openEditDialog(config: WebDavSyncConfig) {
        if (isSyncing || isVerifying) {
            return
        }
        editingConfig = config
        formName = config.name
        formUrl = config.url
        formUser = config.user
        formPass = config.pass
        formPasswordVisible = false
        showConfigDialog = true
    }

    private fun saveConfigForm() {
        val name = formName.trim()
        val rawUrl = formUrl.trim()
        val user = formUser.trim()
        val pass = formPass
        if (rawUrl.isEmpty()) {
            Toast.makeText(this, getString(R.string.webdav_url_required_toast), Toast.LENGTH_SHORT).show()
            return
        }
        if (WebDavSyncConfig.containsEmbeddedUserInfo(rawUrl)) {
            Toast.makeText(this, getString(R.string.webdav_url_userinfo_not_supported), Toast.LENGTH_SHORT).show()
            return
        }
        val normalizedUrl = WebDavSyncConfig.normalizeServerUrl(rawUrl)
        if (normalizedUrl == null) {
            Toast.makeText(this, getString(R.string.webdav_url_invalid_toast), Toast.LENGTH_SHORT).show()
            return
        }
        val editing = editingConfig
        if (editing == null) {
            WebDavSyncConfig.add(this, name, normalizedUrl, user, pass)
        } else {
            WebDavSyncConfig.update(this, editing.id, name, normalizedUrl, user, pass)
        }
        showConfigDialog = false
        editingConfig = null
        clearOperationResults()
        syncStatus = getString(R.string.webdav_sync_info)
        refreshConfigs()
    }

    private fun confirmDelete() {
        val target = deleteTarget ?: return
        deleteTarget = null
        WebDavSyncConfig.delete(this, target.id)
        refreshConfigs()
        clearOperationResults()
        syncStatus = getString(R.string.webdav_sync_info)
    }

    private fun startUploadAll() {
        if (App.getInstance().isAutoWebDavUploading()) {
            Toast.makeText(this, getString(R.string.webdav_uploading_background_toast), Toast.LENGTH_SHORT).show()
            return
        }
        if (isSyncing || isVerifying) {
            return
        }
        val snapshot = configs.toList()
        if (snapshot.isEmpty()) {
            Toast.makeText(this, getString(R.string.webdav_no_config_toast), Toast.LENGTH_SHORT).show()
            return
        }
        clearOperationResults()
        setLoading(true, getString(R.string.webdav_uploading))
        ioExecutor.execute {
            if (!App.getInstance().acquireUserTransferLock(true)) {
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    setLoading(false, getString(R.string.webdav_sync_info))
                    Toast.makeText(this, getString(R.string.webdav_uploading_background_toast), Toast.LENGTH_SHORT).show()
                }
                return@execute
            }
            try {
                val results = arrayOfNulls<AccountUploadResult>(snapshot.size)
                WebDavSyncManager(this).prepareLocalSnapshot().use { localSnapshot ->
                    val pool = Executors.newFixedThreadPool(snapshot.size)
                    val latch = CountDownLatch(snapshot.size)
                    snapshot.forEachIndexed { index, config ->
                        pool.execute {
                            val displayName = config.name.ifBlank { getString(R.string.webdav_config_unnamed) }
                            val effectiveSyncUrl = WebDavSyncConfig.resolveSyncDirUrl(config.url)
                            try {
                                WebDavSyncManager(this).upload(config.url, config.user, config.pass, localSnapshot)
                                WebDavSyncConfig.removePendingAccount(this, config.id)
                                results[index] = AccountUploadResult(displayName, effectiveSyncUrl, true, "")
                            } catch (e: Exception) {
                                e.printStackTrace()
                                results[index] = AccountUploadResult(displayName, effectiveSyncUrl, false, e.message.orEmpty())
                            } finally {
                                latch.countDown()
                            }
                        }
                    }
                    try {
                        latch.await()
                    } catch (e: InterruptedException) {
                        e.printStackTrace()
                    }
                    pool.shutdown()
                }
                val finalResults = results.filterNotNull()
                val successCount = finalResults.count { it.success }
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    uploadResults = finalResults
                    setLoading(false, getString(R.string.webdav_upload_done))
                    val toastMessage = when {
                        successCount == snapshot.size -> getString(R.string.webdav_upload_success)
                        successCount == 0 -> getString(R.string.webdav_upload_failed)
                        else -> getString(R.string.webdav_upload_partial_failed, successCount, snapshot.size)
                    }
                    Toast.makeText(this, toastMessage, Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                e.printStackTrace()
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    setLoading(false, getString(R.string.webdav_upload_failed))
                    Toast.makeText(
                        this,
                        getString(R.string.webdav_upload_failed_with_reason, e.message),
                        Toast.LENGTH_LONG
                    ).show()
                }
            } finally {
                App.getInstance().releaseUserTransferLock()
            }
        }
    }

    private fun startRestore() {
        if (isSyncing || isVerifying) {
            return
        }
        if (App.getInstance().isAutoWebDavUploading()) {
            Toast.makeText(this, getString(R.string.webdav_uploading_background_toast), Toast.LENGTH_SHORT).show()
            return
        }
        val config = selectedConfig()
        if (config == null) {
            val messageRes = if (configs.isEmpty()) {
                R.string.webdav_no_config_toast
            } else {
                R.string.webdav_no_selected_toast
            }
            Toast.makeText(this, getString(messageRes), Toast.LENGTH_SHORT).show()
            return
        }
        showRestoreConfirm = true
    }

    private fun performRestore(config: WebDavSyncConfig) {
        if (isSyncing || isVerifying) {
            return
        }
        if (App.getInstance().isAutoWebDavUploading()) {
            Toast.makeText(this, getString(R.string.webdav_uploading_background_toast), Toast.LENGTH_SHORT).show()
            return
        }
        clearOperationResults()
        setLoading(true, getString(R.string.webdav_restoring))
        ioExecutor.execute {
            if (!App.getInstance().acquireUserTransferLock(true)) {
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    setLoading(false, getString(R.string.webdav_sync_info))
                    Toast.makeText(this, getString(R.string.webdav_uploading_background_toast), Toast.LENGTH_SHORT).show()
                }
                return@execute
            }
            try {
                WebDavSyncManager(this).downloadAndRestore(config.url, config.user, config.pass)
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    setLoading(false, getString(R.string.webdav_restore_done))
                    setResult(RESULT_OK)
                    Toast.makeText(this, getString(R.string.webdav_restore_success), Toast.LENGTH_SHORT).show()
                    finish()
                }
            } catch (e: Exception) {
                e.printStackTrace()
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    setLoading(false, getString(R.string.webdav_restore_failed))
                    Toast.makeText(
                        this,
                        getString(R.string.webdav_restore_failed_with_reason, e.message),
                        Toast.LENGTH_LONG
                    ).show()
                }
            } finally {
                App.getInstance().releaseUserTransferLock()
            }
        }
    }

    private fun startVerify() {
        if (App.getInstance().isAutoWebDavUploading()) {
            Toast.makeText(this, getString(R.string.webdav_uploading_background_toast), Toast.LENGTH_SHORT).show()
            return
        }
        if (isSyncing || isVerifying) {
            return
        }
        val config = selectedConfig()
        if (config == null) {
            val messageRes = if (configs.isEmpty()) {
                R.string.webdav_no_config_toast
            } else {
                R.string.webdav_no_selected_toast
            }
            Toast.makeText(this, getString(messageRes), Toast.LENGTH_SHORT).show()
            return
        }
        isVerifying = true
        clearOperationResults()
        syncStatus = getString(R.string.webdav_verifying)
        ioExecutor.execute {
            if (!App.getInstance().acquireUserTransferLock(true)) {
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    isVerifying = false
                    syncStatus = getString(R.string.webdav_sync_info)
                    Toast.makeText(this, getString(R.string.webdav_uploading_background_toast), Toast.LENGTH_SHORT).show()
                }
                return@execute
            }
            try {
                val result = WebDavSyncManager(this).verify(config.url, config.user, config.pass)
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    isVerifying = false
                    verifyResult = result
                    syncStatus = getString(R.string.webdav_verify_done)
                }
            } catch (e: Exception) {
                e.printStackTrace()
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    isVerifying = false
                    syncStatus = getString(R.string.webdav_verify_failed)
                    Toast.makeText(
                        this,
                        getString(R.string.webdav_verify_failed_with_reason, e.message),
                        Toast.LENGTH_LONG
                    ).show()
                }
            } finally {
                App.getInstance().releaseUserTransferLock()
            }
        }
    }

    private fun setLoading(loading: Boolean, status: String) {
        isSyncing = loading
        syncStatus = status
        if (loading) {
            loadingDialogHelper.show()
        } else {
            loadingDialogHelper.dismiss()
        }
    }

    override fun onDestroy() {
        loadingDialogHelper.dismiss()
        super.onDestroy()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WebDavSyncScreen(
    isSyncing: Boolean,
    isVerifying: Boolean,
    configs: List<WebDavSyncConfig>,
    selectedId: String,
    uploadResults: List<AccountUploadResult>,
    syncStatus: String,
    verifyResult: WebDavSyncManager.VerifyResult?,
    showConfigDialog: Boolean,
    isEditing: Boolean,
    formName: String,
    formUrl: String,
    formUser: String,
    formPass: String,
    formPasswordVisible: Boolean,
    deleteTarget: WebDavSyncConfig?,
    showRestoreConfirm: Boolean,
    selectedConfig: WebDavSyncConfig?,
    onBack: () -> Unit,
    onSelectConfig: (String) -> Unit,
    onAddClick: () -> Unit,
    onEditClick: (WebDavSyncConfig) -> Unit,
    onDeleteClick: (WebDavSyncConfig) -> Unit,
    onDismissDelete: () -> Unit,
    onConfirmDelete: () -> Unit,
    onUploadClick: () -> Unit,
    onRestoreClick: () -> Unit,
    onVerifyClick: () -> Unit,
    onDismissRestore: () -> Unit,
    onConfirmRestore: () -> Unit,
    onDismissConfigDialog: () -> Unit,
    onConfirmConfig: () -> Unit,
    onFormNameChange: (String) -> Unit,
    onFormUrlChange: (String) -> Unit,
    onFormUserChange: (String) -> Unit,
    onFormPassChange: (String) -> Unit,
    onFormPasswordVisibleChange: (Boolean) -> Unit
) {
    val hasConfigs = configs.isNotEmpty()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(dogCuisineBackgroundBrush())
    ) {
        Scaffold(
            containerColor = DogCuisineColors.Transparent,
            topBar = {
                TopAppBar(
                    title = {
                        Column {
                            Text(stringResource(R.string.webdav_title), fontWeight = FontWeight.SemiBold)
                            Text(
                                text = stringResource(R.string.webdav_subtitle),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.72f)
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_back_gold),
                                contentDescription = stringResource(R.string.common_back),
                                tint = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        titleContentColor = MaterialTheme.colorScheme.onPrimary
                    )
                )
            }
        ) { paddingValues ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = stringResource(R.string.webdav_config_list_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = DogCuisineColors.TextPrimary
                )

                if (hasConfigs) {
                    configs.forEach { config ->
                        WebDavConfigCard(
                            config = config,
                            selected = config.id == selectedId,
                            enabled = !isSyncing && !isVerifying,
                            onSelect = { onSelectConfig(config.id) },
                            onEdit = { onEditClick(config) },
                            onDelete = { onDeleteClick(config) }
                        )
                    }
                } else {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.webdav_config_empty_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.webdav_config_empty_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                OutlinedButton(
                    onClick = onAddClick,
                    enabled = !isSyncing && !isVerifying,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.secondary
                    )
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_add_gold),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.secondary
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text(stringResource(R.string.webdav_config_add))
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = onUploadClick,
                        enabled = hasConfigs && !isSyncing && !isVerifying,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.secondary
                        )
                    ) {
                        Text(
                            text = stringResource(R.string.webdav_upload_button),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    OutlinedButton(
                        onClick = onRestoreClick,
                        enabled = hasConfigs && !isSyncing && !isVerifying,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = MaterialTheme.colorScheme.secondary
                        )
                    ) {
                        Text(
                            text = stringResource(R.string.webdav_restore_button),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                OutlinedButton(
                    onClick = onVerifyClick,
                    enabled = hasConfigs && !isSyncing && !isVerifying,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.secondary
                    )
                ) {
                    if (isVerifying) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.secondary
                        )
                        Spacer(modifier = Modifier.size(8.dp))
                    }
                    Text(stringResource(R.string.webdav_verify_button))
                }

                if (uploadResults.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.webdav_upload_result_title),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = DogCuisineColors.TextPrimary
                    )
                    uploadResults.forEach { result ->
                        UploadResultCard(result = result)
                    }
                }

                if (verifyResult != null) {
                    VerifyResultCard(verifyResult = verifyResult)
                }

                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = syncStatus,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
            }
        }

        if (showConfigDialog) {
            ConfigEditDialog(
                isEditing = isEditing,
                name = formName,
                url = formUrl,
                user = formUser,
                pass = formPass,
                passwordVisible = formPasswordVisible,
                onNameChange = onFormNameChange,
                onUrlChange = onFormUrlChange,
                onUserChange = onFormUserChange,
                onPassChange = onFormPassChange,
                onPasswordVisibleChange = onFormPasswordVisibleChange,
                onDismiss = onDismissConfigDialog,
                onConfirm = onConfirmConfig
            )
        }

        deleteTarget?.let { target ->
            AppAlertDialog(
                onDismissRequest = onDismissDelete,
                title = stringResource(R.string.webdav_config_delete_title),
                message = stringResource(
                    R.string.webdav_config_delete_message,
                    target.name.ifBlank { stringResource(R.string.webdav_config_unnamed) }
                ),
                confirmText = stringResource(R.string.common_delete),
                onConfirm = onConfirmDelete
            )
        }

        if (showRestoreConfirm && selectedConfig != null) {
            AppAlertDialog(
                onDismissRequest = onDismissRestore,
                title = stringResource(R.string.webdav_restore_confirm_title),
                message = stringResource(
                    R.string.webdav_restore_confirm_message,
                    selectedConfig.name.ifBlank { stringResource(R.string.webdav_config_unnamed) },
                    WebDavSyncConfig.resolveSyncDirUrl(selectedConfig.url)
                ),
                confirmText = stringResource(R.string.webdav_restore_confirm_action),
                onConfirm = onConfirmRestore
            )
        }
    }
}

@Composable
private fun WebDavConfigCard(
    config: WebDavSyncConfig,
    selected: Boolean,
    enabled: Boolean,
    onSelect: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled) { onSelect() },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        border = if (selected) {
            BorderStroke(1.5.dp, MaterialTheme.colorScheme.secondary)
        } else {
            null
        }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = config.name.ifBlank { stringResource(R.string.webdav_config_unnamed) },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (selected) {
                        Text(
                            text = stringResource(R.string.webdav_config_selected),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier
                                .background(
                                    MaterialTheme.colorScheme.secondary.copy(alpha = 0.16f),
                                    RoundedCornerShape(50)
                                )
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    text = config.url,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onEdit,
                enabled = enabled,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_edit_gold),
                    contentDescription = stringResource(R.string.common_edit),
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(
                onClick = onDelete,
                enabled = enabled,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_delete_gold),
                    contentDescription = stringResource(R.string.common_delete),
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun UploadResultCard(result: AccountUploadResult) {
    val containerColor = if (result.success) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.errorContainer
    }
    val contentColor = if (result.success) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onErrorContainer
    }

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = result.accountName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Text(
                    text = if (result.success) {
                        stringResource(R.string.webdav_upload_result_success)
                    } else {
                        stringResource(R.string.webdav_upload_result_failed)
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = contentColor
                )
            }
            Text(
                text = result.url,
                style = MaterialTheme.typography.bodySmall,
                color = contentColor.copy(alpha = 0.8f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!result.success && result.message.isNotBlank()) {
                Text(
                    text = stringResource(R.string.webdav_upload_failed_with_reason, result.message),
                    style = MaterialTheme.typography.bodySmall,
                    color = contentColor
                )
            }
        }
    }
}

@Composable
private fun ConfigEditDialog(
    isEditing: Boolean,
    name: String,
    url: String,
    user: String,
    pass: String,
    passwordVisible: Boolean,
    onNameChange: (String) -> Unit,
    onUrlChange: (String) -> Unit,
    onUserChange: (String) -> Unit,
    onPassChange: (String) -> Unit,
    onPasswordVisibleChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val actionColor = MaterialTheme.colorScheme.secondary
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(
                    if (isEditing) {
                        R.string.webdav_config_edit_title
                    } else {
                        R.string.webdav_config_add_title
                    }
                )
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = onNameChange,
                    singleLine = true,
                    label = { Text(stringResource(R.string.webdav_name_label)) },
                    placeholder = { Text(stringResource(R.string.webdav_name_placeholder)) },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = onUrlChange,
                    singleLine = true,
                    label = { Text(stringResource(R.string.webdav_url_label)) },
                    placeholder = { Text(stringResource(R.string.webdav_url_placeholder)) },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = user,
                    onValueChange = onUserChange,
                    singleLine = true,
                    label = { Text(stringResource(R.string.webdav_username_label)) },
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = pass,
                    onValueChange = onPassChange,
                    singleLine = true,
                    label = { Text(stringResource(R.string.webdav_password_label)) },
                    visualTransformation = if (passwordVisible) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    trailingIcon = {
                        TextButton(
                            onClick = { onPasswordVisibleChange(!passwordVisible) },
                            colors = ButtonDefaults.textButtonColors(contentColor = actionColor)
                        ) {
                            Text(
                                if (passwordVisible) {
                                    stringResource(R.string.common_hide)
                                } else {
                                    stringResource(R.string.common_show)
                                }
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(contentColor = actionColor)
            ) {
                Text(stringResource(R.string.common_save))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(contentColor = actionColor)
            ) {
                Text(stringResource(R.string.common_cancel))
            }
        }
    )
}

@Composable
private fun VerifyResultCard(verifyResult: WebDavSyncManager.VerifyResult) {
    val containerColor = if (verifyResult.consistent) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.errorContainer
    }
    val contentColor = if (verifyResult.consistent) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onErrorContainer
    }

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = if (verifyResult.consistent) {
                    stringResource(R.string.webdav_verify_consistent)
                } else {
                    stringResource(R.string.webdav_verify_inconsistent)
                },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = contentColor
            )

            if (!verifyResult.consistent) {
                if (verifyResult.localOnlyFiles.isNotEmpty()) {
                    val dbCount = verifyResult.localOnlyFiles.count { it.startsWith("db/") }
                    val imageCount = verifyResult.localOnlyFiles.count { it.startsWith("images/") }
                    if (dbCount > 0) {
                        Text(
                            text = stringResource(R.string.webdav_verify_local_only, dbCount) +
                                    " (${stringResource(R.string.webdav_verify_db_label)})",
                            style = MaterialTheme.typography.bodySmall,
                            color = contentColor
                        )
                    }
                    if (imageCount > 0) {
                        Text(
                            text = stringResource(R.string.webdav_verify_local_only, imageCount) +
                                    " (${stringResource(R.string.webdav_verify_image_label)})",
                            style = MaterialTheme.typography.bodySmall,
                            color = contentColor
                        )
                    }
                }

                if (verifyResult.remoteOnlyFiles.isNotEmpty()) {
                    val dbCount = verifyResult.remoteOnlyFiles.count { it.startsWith("db/") }
                    val imageCount = verifyResult.remoteOnlyFiles.count { it.startsWith("images/") }
                    if (dbCount > 0) {
                        Text(
                            text = stringResource(R.string.webdav_verify_remote_only, dbCount) +
                                    " (${stringResource(R.string.webdav_verify_db_label)})",
                            style = MaterialTheme.typography.bodySmall,
                            color = contentColor
                        )
                    }
                    if (imageCount > 0) {
                        Text(
                            text = stringResource(R.string.webdav_verify_remote_only, imageCount) +
                                    " (${stringResource(R.string.webdav_verify_image_label)})",
                            style = MaterialTheme.typography.bodySmall,
                            color = contentColor
                        )
                    }
                }

                if (verifyResult.modifiedFiles.isNotEmpty()) {
                    val dbCount = verifyResult.modifiedFiles.count { it.startsWith("db/") }
                    val imageCount = verifyResult.modifiedFiles.count { it.startsWith("images/") }
                    if (dbCount > 0) {
                        Text(
                            text = stringResource(R.string.webdav_verify_modified, dbCount) +
                                    " (${stringResource(R.string.webdav_verify_db_label)})",
                            style = MaterialTheme.typography.bodySmall,
                            color = contentColor
                        )
                    }
                    if (imageCount > 0) {
                        Text(
                            text = stringResource(R.string.webdav_verify_modified, imageCount) +
                                    " (${stringResource(R.string.webdav_verify_image_label)})",
                            style = MaterialTheme.typography.bodySmall,
                            color = contentColor
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                Text(
                    text = verifyResult.suggestion,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = contentColor
                )
            }
        }
    }
}
