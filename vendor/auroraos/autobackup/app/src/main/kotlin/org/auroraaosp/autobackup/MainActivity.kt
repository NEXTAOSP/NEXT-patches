// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.autobackup

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.text.DateFormat
import java.util.Date
import javax.net.ssl.SSLException
import org.auroraaosp.autobackup.service.ScheduleManager
import org.auroraaosp.autobackup.service.SyncService
import org.json.JSONObject

class MainActivity : Activity() {
    private lateinit var editHost: EditText
    private lateinit var editPort: EditText
    private lateinit var editToken: EditText
    private lateinit var editFingerprint: EditText
    private lateinit var editDevice: EditText
    private lateinit var switchTls: Switch
    private lateinit var switchRequireZeroTier: Switch
    private lateinit var switchBackupApps: Switch
    private lateinit var switchExcludeCache: Switch
    private lateinit var switchBackupSystemData: Switch
    private lateinit var switchBackupContactsSettings: Switch
    private lateinit var editArchivePassphrase: EditText
    private lateinit var textAppsSummary: TextView
    private lateinit var buttonSelectApps: Button
    private lateinit var buttonManageArchives: Button
    private lateinit var textZeroTier: TextView
    private lateinit var textTest: TextView
    private lateinit var textLast: TextView
    private lateinit var textSyncStatus: TextView
    private lateinit var dirContainer: LinearLayout
    private lateinit var textDirsEmpty: TextView
    private lateinit var spinnerInterval: Spinner
    private lateinit var buttonTest: Button
    private lateinit var buttonRun: Button

    private val directories = mutableListOf<BackupDirectory>()
    private val selectedPackages = linkedSetOf<String>()
    private var loadedConfig = BackupConfig()
    private val handler = Handler(Looper.getMainLooper())
    private var wasRunning = false
    private var polling = false

    private val pollTask = object : Runnable {
        override fun run() {
            if (!polling) return
            val running = SyncService.running
            if (running) {
                textSyncStatus.text = getString(R.string.status_running)
            } else if (wasRunning) {
                textSyncStatus.text = ""
                updateLast()
            }
            wasRunning = running
            handler.postDelayed(this, 2_000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        bindViews()
        setupSpinner()
        loadConfig()
        setupListeners()
        requestNotificationPermission()
        refreshZeroTier()
        updateLast()
    }

    override fun onResume() {
        super.onResume()
        refreshZeroTier()
        updateLast()
        wasRunning = SyncService.running
        if (!wasRunning) textSyncStatus.text = ""
        polling = true
        handler.removeCallbacks(pollTask)
        handler.postDelayed(pollTask, 1_000)
    }

    override fun onPause() {
        polling = false
        handler.removeCallbacks(pollTask)
        super.onPause()
    }

    private fun bindViews() {
        editHost = findViewById(R.id.edit_host)
        editPort = findViewById(R.id.edit_port)
        editToken = findViewById(R.id.edit_token)
        editFingerprint = findViewById(R.id.edit_fingerprint)
        editDevice = findViewById(R.id.edit_device)
        switchTls = findViewById(R.id.switch_tls)
        switchRequireZeroTier = findViewById(R.id.switch_require_zt)
        switchBackupApps = findViewById(R.id.switch_backup_apps)
        switchExcludeCache = findViewById(R.id.switch_exclude_cache)
        switchBackupSystemData = findViewById(R.id.switch_backup_system_data)
        switchBackupContactsSettings = findViewById(R.id.switch_backup_contacts_settings)
        editArchivePassphrase = findViewById(R.id.edit_archive_passphrase)
        textAppsSummary = findViewById(R.id.text_apps_summary)
        buttonSelectApps = findViewById(R.id.btn_select_apps)
        buttonManageArchives = findViewById(R.id.btn_manage_archives)
        textZeroTier = findViewById(R.id.text_zt_status)
        textTest = findViewById(R.id.text_test)
        textLast = findViewById(R.id.text_last)
        textSyncStatus = findViewById(R.id.text_sync_status)
        dirContainer = findViewById(R.id.dir_container)
        textDirsEmpty = findViewById(R.id.text_dirs_empty)
        spinnerInterval = findViewById(R.id.spinner_interval)
        buttonTest = findViewById(R.id.btn_test)
        buttonRun = findViewById(R.id.btn_run)
    }

    private fun setupSpinner() {
        val labels = BackupConfig.intervalOptions.map { hours ->
            when (hours) {
                1 -> getString(R.string.interval_1h)
                6 -> getString(R.string.interval_6h)
                12 -> getString(R.string.interval_12h)
                72 -> getString(R.string.interval_72h)
                else -> getString(R.string.interval_24h)
            }
        }
        spinnerInterval.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            labels,
        ).also { it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
    }

    private fun loadConfig() {
        loadedConfig = ConfigStore.load(this)
        directories.clear()
        directories.addAll(loadedConfig.directories)
        selectedPackages.clear()
        selectedPackages.addAll(loadedConfig.selectedPackages)
        editHost.setText(loadedConfig.host)
        editPort.setText(loadedConfig.port.toString())
        editToken.setText(loadedConfig.token)
        editFingerprint.setText(loadedConfig.fingerprint)
        editDevice.setText(loadedConfig.deviceName.ifBlank { Build.MODEL.orEmpty() })
        switchTls.isChecked = loadedConfig.tls
        switchRequireZeroTier.isChecked = loadedConfig.requireZeroTier
        switchBackupApps.isChecked = loadedConfig.backupApps
        switchExcludeCache.isChecked = loadedConfig.excludeAppCache
        switchBackupSystemData.isChecked = loadedConfig.backupSystemData
        switchBackupContactsSettings.isChecked = loadedConfig.backupContactsAndSettings
        editArchivePassphrase.setText(loadedConfig.archivePassphrase)
        updateAppsSummary()
        editFingerprint.isEnabled = loadedConfig.tls
        editFingerprint.alpha = if (loadedConfig.tls) 1f else 0.5f
        val selected = BackupConfig.intervalOptions.indexOf(loadedConfig.intervalHours)
        spinnerInterval.setSelection(if (selected >= 0) selected else BackupConfig.intervalOptions.indexOf(24), false)
        renderDirectories()
    }

    private fun setupListeners() {
        findViewById<Button>(R.id.btn_refresh).setOnClickListener { refreshZeroTier() }
        findViewById<Button>(R.id.btn_add_dir).setOnClickListener { pickDirectory() }
        findViewById<Button>(R.id.btn_save).setOnClickListener {
            saveConfig(showToast = true)
        }
        buttonRun.setOnClickListener {
            if (SyncService.running) {
                Toast.makeText(this, R.string.toast_running, Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            if (!saveConfig(showToast = true)) {
                return@setOnClickListener
            }
            try {
                startForegroundService(Intent(this, SyncService::class.java).putExtra(SyncService.EXTRA_MANUAL, true))
                Toast.makeText(this, R.string.toast_started, Toast.LENGTH_SHORT).show()
                textSyncStatus.text = getString(R.string.status_running)
            } catch (error: Exception) {
                Toast.makeText(
                    this,
                    getString(R.string.sync_failed, error.message ?: "cannot start"),
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
        buttonTest.setOnClickListener { testConnection() }
        findViewById<Button>(R.id.btn_import_pairing).setOnClickListener { importPairing() }
        switchTls.setOnCheckedChangeListener { _, checked ->
            editFingerprint.isEnabled = checked
            editFingerprint.alpha = if (checked) 1f else 0.5f
        }
        switchBackupApps.setOnCheckedChangeListener { _, checked ->
            if (checked) ensureAllFilesAccessIfNeeded()
        }
        switchBackupSystemData.setOnCheckedChangeListener { _, checked ->
            if (checked) ensureAllFilesAccessIfNeeded()
        }
        switchBackupContactsSettings.setOnCheckedChangeListener { _, checked ->
            if (checked && checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS), REQUEST_CONTACTS)
            }
        }
        buttonSelectApps.setOnClickListener { showSelectAppsDialog() }
        buttonManageArchives.setOnClickListener { openRestoreManager() }
    }

    private fun updateAppsSummary() {
        textAppsSummary.text = if (selectedPackages.isEmpty()) {
            getString(R.string.apps_summary_all)
        } else {
            getString(R.string.apps_summary_selected, selectedPackages.size)
        }
    }

    private fun ensureAllFilesAccessIfNeeded() {
        if (!Environment.isExternalStorageManager()) {
            Toast.makeText(this, R.string.toast_grant_all_files, Toast.LENGTH_LONG).show()
            runCatching {
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:$packageName"),
                    ),
                )
            }
        }
    }

    private fun showSelectAppsDialog() {
        buttonSelectApps.isEnabled = false
        val appContext = applicationContext
        Thread({
            val apps = SystemAndAppBackupEngine.listEligibleApps(appContext)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                buttonSelectApps.isEnabled = true
                if (apps.isEmpty()) {
                    Toast.makeText(this, R.string.err_no_app_backup_service, Toast.LENGTH_LONG).show()
                    return@runOnUiThread
                }
                val labels = apps.map { info ->
                    val label = info.label?.takeIf { it.isNotBlank() } ?: info.packageName
                    "$label (${info.packageName})"
                }.toTypedArray()
                val checked = BooleanArray(apps.size) { index ->
                    apps[index].packageName in selectedPackages
                }
                AlertDialog.Builder(this)
                    .setTitle(R.string.dialog_select_apps_title)
                    .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                        checked[which] = isChecked
                    }
                    .setPositiveButton(R.string.dialog_ok) { _, _ ->
                        selectedPackages.clear()
                        for (i in apps.indices) {
                            if (checked[i]) selectedPackages += apps[i].packageName
                        }
                        updateAppsSummary()
                        autoSave()
                    }
                    .setNeutralButton(R.string.dialog_select_all_default) { _, _ ->
                        selectedPackages.clear()
                        updateAppsSummary()
                        autoSave()
                    }
                    .setNegativeButton(R.string.dialog_cancel, null)
                    .show()
            }
        }, "aurora-backup-apps").start()
    }

    private fun openRestoreManager() {
        runCatching {
            startActivity(Intent("android.settings.APP_DATA_BACKUP_SETTINGS"))
        }.onFailure {
            Toast.makeText(this, R.string.err_open_restore_manager, Toast.LENGTH_LONG).show()
        }
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST_NOTIFICATIONS)
        }
    }

    private fun pickDirectory() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION,
            )
        }
        startActivityForResult(intent, REQUEST_TREE)
    }

    private fun importPairing() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/json"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/json", "text/plain"))
        }
        startActivityForResult(intent, REQUEST_PAIRING)
    }

    @Deprecated("The platform activity result API is used to keep the app free of AndroidX.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        if (requestCode == REQUEST_PAIRING) {
            applyPairing(data?.data ?: return)
            return
        }
        if (requestCode != REQUEST_TREE) return
        val uri = data?.data ?: return
        try {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        } catch (_: Exception) {
            Toast.makeText(this, R.string.err_persist, Toast.LENGTH_LONG).show()
            return
        }
        if (directories.any { it.uri == uri.toString() }) {
            Toast.makeText(this, R.string.dir_duplicate, Toast.LENGTH_SHORT).show()
            return
        }
        val label = TreeScanner.displayName(this, uri)
        directories += BackupDirectory(uri.toString(), label)
        renderDirectories()
        autoSave()
        Toast.makeText(this, getString(R.string.dir_added, label), Toast.LENGTH_SHORT).show()
    }

    private fun applyPairing(uri: Uri) {
        val text = try {
            contentResolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
                val value = reader.readText()
                if (value.length > 64 * 1024) null else value
            }
        } catch (_: Exception) {
            null
        }
        val pairing = text?.let { runCatching { JSONObject(it) }.getOrNull() }
        if (pairing == null || pairing.optInt("protocol", 0) != 1) {
            Toast.makeText(this, R.string.pairing_invalid, Toast.LENGTH_LONG).show()
            return
        }
        val host = pairing.optString("host")
        val port = pairing.optInt("port", 0)
        val token = pairing.optString("token")
        if (host.isBlank() || port !in 1..65535 || token.isBlank()) {
            Toast.makeText(this, R.string.pairing_invalid, Toast.LENGTH_LONG).show()
            return
        }
        editHost.setText(host)
        editPort.setText(port.toString())
        editToken.setText(token)
        switchTls.isChecked = pairing.optBoolean("tls", false)
        editFingerprint.setText(pairing.optString("fingerprint"))
        editFingerprint.isEnabled = switchTls.isChecked
        editFingerprint.alpha = if (switchTls.isChecked) 1f else 0.5f
        Toast.makeText(this, R.string.pairing_imported, Toast.LENGTH_LONG).show()
    }

    private fun renderDirectories() {
        dirContainer.removeAllViews()
        textDirsEmpty.visibility = if (directories.isEmpty()) View.VISIBLE else View.GONE
        for (directory in directories) {
            val row = layoutInflater.inflate(R.layout.item_directory, dirContainer, false)
            row.findViewById<TextView>(R.id.dir_label).text = directory.label
            row.findViewById<ImageButton>(R.id.dir_remove).setOnClickListener {
                removeDirectory(directory)
            }
            dirContainer.addView(row)
        }
    }

    private fun removeDirectory(directory: BackupDirectory) {
        directories.removeAll { it.uri == directory.uri }
        runCatching {
            contentResolver.releasePersistableUriPermission(
                Uri.parse(directory.uri),
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
        renderDirectories()
        autoSave()
        Toast.makeText(this, getString(R.string.dir_removed, directory.label), Toast.LENGTH_SHORT).show()
    }

    private fun loadUiConfig(requireDirectories: Boolean): BackupConfig? {
        val host = BackupConfig.parseHost(editHost.text.toString())
        if (host == null) {
            Toast.makeText(this, R.string.err_host_invalid, Toast.LENGTH_LONG).show()
            editHost.requestFocus()
            return null
        }
        val port = editPort.text.toString().trim().toIntOrNull()
        if (port == null || port !in 1..65535) {
            Toast.makeText(this, R.string.err_bad_port, Toast.LENGTH_LONG).show()
            editPort.requestFocus()
            return null
        }
        val token = editToken.text.toString().trim()
        if (token.isEmpty()) {
            Toast.makeText(this, R.string.err_no_token, Toast.LENGTH_LONG).show()
            editToken.requestFocus()
            return null
        }
        val device = editDevice.text.toString().trim()
        if (device.isEmpty()) {
            Toast.makeText(this, R.string.err_no_device, Toast.LENGTH_LONG).show()
            editDevice.requestFocus()
            return null
        }
        val fingerprint = editFingerprint.text.toString().trim()
        val tls = switchTls.isChecked
        if (tls && fingerprint.isNotBlank()) {
            val normalized = fingerprint.replace(":", "").replace(" ", "").lowercase()
            if (normalized.length != 64 || normalized.any { it !in "0123456789abcdef" }) {
                Toast.makeText(this, R.string.err_bad_fingerprint, Toast.LENGTH_LONG).show()
                editFingerprint.requestFocus()
                return null
            }
        }
        val selected = spinnerInterval.selectedItemPosition
        val interval = BackupConfig.intervalOptions.getOrElse(selected) { 24 }
        val config = BackupConfig(
            host = host,
            port = port,
            token = token,
            tls = tls,
            fingerprint = fingerprint,
            deviceName = device,
            directories = directories.toList(),
            intervalHours = interval,
            requireZeroTier = switchRequireZeroTier.isChecked,
            backupApps = switchBackupApps.isChecked,
            selectedPackages = selectedPackages.toList(),
            backupSystemData = switchBackupSystemData.isChecked,
            backupContactsAndSettings = switchBackupContactsSettings.isChecked,
            archivePassphrase = editArchivePassphrase.text.toString(),
            excludeAppCache = switchExcludeCache.isChecked,
            keepArchiveVersions = loadedConfig.keepArchiveVersions.coerceIn(1, 10),
        )
        if (requireDirectories && !config.hasAnyBackupTarget()) {
            Toast.makeText(this, R.string.err_no_dirs, Toast.LENGTH_LONG).show()
            return null
        }
        return config
    }

    private fun autoSave() {
        val config = loadUiConfig(requireDirectories = false) ?: return
        runCatching {
            ConfigStore.save(this, config)
            loadedConfig = config
            ScheduleManager.ensureScheduled(this)
        }
    }

    private fun saveConfig(showToast: Boolean): Boolean {
        val config = loadUiConfig(requireDirectories = true) ?: return false
        return try {
            ConfigStore.save(this, config)
            loadedConfig = config
            ScheduleManager.ensureScheduled(this)
            if (showToast) Toast.makeText(this, R.string.toast_saved, Toast.LENGTH_SHORT).show()
            true
        } catch (error: Exception) {
            if (showToast) {
                Toast.makeText(
                    this,
                    getString(R.string.toast_save_failed, error.message ?: "unknown error"),
                    Toast.LENGTH_LONG,
                ).show()
            }
            false
        }
    }

    private fun testConnection() {
        val config = loadUiConfig(requireDirectories = false) ?: return
        if (config.requireZeroTier) {
            val status = ZeroTierNetwork.inspect(config.host)
            if (!status.usable()) {
                textTest.text = getString(R.string.test_failed, zeroTierProblem(status))
                textTest.setTextColor(getColor(R.color.danger))
                return
            }
        }
        buttonTest.isEnabled = false
        textTest.text = getString(R.string.test_running)
        textTest.setTextColor(getColor(R.color.text_secondary))
        Thread({
            var success = false
            val message = try {
                val info = HostClient(config).info()
                success = true
                getString(
                    R.string.test_ok,
                    info.protocol,
                    SyncEngine.formatBytes(info.maxFileBytes),
                    SyncEngine.formatBytes(info.freeBytes),
                )
            } catch (error: Exception) {
                getString(R.string.test_failed, describe(error))
            }
            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    textTest.text = message
                    textTest.setTextColor(getColor(if (success) R.color.success else R.color.danger))
                    buttonTest.isEnabled = true
                }
            }
        }, "aurora-backup-test").start()
    }

    private fun refreshZeroTier() {
        val host = BackupConfig.parseHost(editHost.text.toString())
        if (host.isNullOrBlank()) {
            textZeroTier.text = getString(R.string.zt_enter_host)
            textZeroTier.setTextColor(getColor(R.color.text_secondary))
            return
        }
        val status = ZeroTierNetwork.inspect(host)
        val text = when {
            !status.present -> getString(R.string.zt_missing)
            !status.up -> getString(R.string.zt_down)
            !status.hasRoutableAddress() -> getString(R.string.zt_no_address)
            status.target == null -> getString(R.string.zt_target_not_ip)
            !status.containsTarget() -> getString(
                R.string.zt_target_outside,
                host,
                status.addressSummary(),
            )
            else -> getString(R.string.zt_ok, status.addressSummary()) + "\n" +
                getString(R.string.zt_target_ok, host)
        }
        textZeroTier.text = text
        val usable = status.present && status.up && status.hasRoutableAddress() &&
            (!switchRequireZeroTier.isChecked || status.containsTarget())
        textZeroTier.setTextColor(getColor(if (usable) R.color.success else R.color.danger))
    }

    private fun zeroTierProblem(status: ZeroTierStatus): String = when {
        !status.present -> getString(R.string.zt_missing)
        !status.up -> getString(R.string.zt_down)
        !status.hasRoutableAddress() -> getString(R.string.zt_no_address)
        status.target == null -> getString(R.string.zt_target_not_ip)
        !status.containsTarget() -> getString(
            R.string.zt_target_outside,
            editHost.text.toString(),
            status.addressSummary(),
        )
        else -> getString(R.string.zt_no_address)
    }

    private fun updateLast() {
        val appContext = applicationContext
        Thread({
            val last = runCatching { SyncStore(appContext).lastSuccess() }.getOrDefault(0L)
            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    textLast.text = if (last > 0) {
                        getString(R.string.last_success, DateFormat.getDateTimeInstance().format(Date(last)))
                    } else {
                        getString(R.string.last_never)
                    }
                }
            }
        }, "aurora-backup-last").start()
    }

    private fun describe(error: Throwable): String = when {
        error is HostException && error.code == "unauthorized" -> getString(R.string.err_bad_token)
        error is HostException -> error.message ?: error.code
        error is SSLException -> getString(R.string.err_tls, error.message ?: "certificate verification failed")
        error is ConnectException || error is SocketTimeoutException || error is UnknownHostException ->
            getString(R.string.err_network, error.message ?: error.javaClass.simpleName)
        else -> error.message ?: error.javaClass.simpleName
    }

    companion object {
        private const val REQUEST_TREE = 0x2001
        private const val REQUEST_NOTIFICATIONS = 0x2002
        private const val REQUEST_PAIRING = 0x2003
        private const val REQUEST_CONTACTS = 0x2004
    }
}
