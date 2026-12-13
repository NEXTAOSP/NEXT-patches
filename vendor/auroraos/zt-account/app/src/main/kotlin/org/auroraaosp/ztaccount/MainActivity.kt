// SPDX-License-Identifier: Apache-2.0
package org.auroraaosp.ztaccount

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import java.security.cert.CertificateException
import java.util.concurrent.Executors
import javax.net.ssl.SSLException
import org.auroraaosp.interconnect.system.IZeroTierSystem
import org.json.JSONObject

class MainActivity : Activity() {
    private lateinit var prefs: Prefs
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var busy = false

    private lateinit var textStatus: TextView
    private lateinit var textDetail: TextView
    private lateinit var textIds: TextView
    private lateinit var textAccount: TextView
    private lateinit var textQuota: TextView
    private lateinit var textAuthError: TextView
    private lateinit var cardAccount: View
    private lateinit var editPairing: EditText
    private lateinit var editServer: EditText
    private lateinit var editFingerprint: EditText
    private lateinit var editDevice: EditText
    private lateinit var editUsername: EditText
    private lateinit var editPassword: EditText
    private lateinit var editNetwork: EditText
    private lateinit var switchAutoJoin: Switch
    private lateinit var btnJoin: Button
    private lateinit var btnRefresh: Button
    private lateinit var btnSavePairing: Button
    private lateinit var btnPastePairing: Button
    private lateinit var btnRegister: Button
    private lateinit var btnLogin: Button
    private lateinit var btnWeb: Button
    private lateinit var btnLogout: Button
    private lateinit var btnDeleteDevice: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        setContentView(R.layout.activity_main)
        prefs = Prefs(this)
        bindViews()
        populateFields()
        setupListeners()
        if (hasPhonePermission()) {
            refreshIds()
        } else {
            requestPermissions(arrayOf(Manifest.permission.READ_PHONE_STATE), REQUEST_PHONE_STATE)
        }
        refreshStatus()
        JoinScheduler.schedule(this)
        restoreSavedIfNeeded()
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    override fun onDestroy() {
        worker.shutdownNow()
        super.onDestroy()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQUEST_PHONE_STATE) return
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            refreshIds()
        } else {
            showErrorText(getString(R.string.error_permission))
        }
    }

    private fun bindViews() {
        textStatus = findViewById(R.id.text_status)
        textDetail = findViewById(R.id.text_detail)
        textIds = findViewById(R.id.text_ids)
        textAccount = findViewById(R.id.text_account)
        textQuota = findViewById(R.id.text_quota)
        textAuthError = findViewById(R.id.text_auth_error)
        cardAccount = findViewById(R.id.card_account)
        editPairing = findViewById(R.id.edit_pairing)
        editServer = findViewById(R.id.edit_server)
        editFingerprint = findViewById(R.id.edit_fingerprint)
        editDevice = findViewById(R.id.edit_device)
        editUsername = findViewById(R.id.edit_username)
        editPassword = findViewById(R.id.edit_password)
        editNetwork = findViewById(R.id.edit_network)
        switchAutoJoin = findViewById(R.id.switch_auto_join)
        btnJoin = findViewById(R.id.btn_join)
        btnRefresh = findViewById(R.id.btn_refresh)
        btnSavePairing = findViewById(R.id.btn_save_pairing)
        btnPastePairing = findViewById(R.id.btn_paste_pairing)
        btnRegister = findViewById(R.id.btn_register)
        btnLogin = findViewById(R.id.btn_login)
        btnWeb = findViewById(R.id.btn_web)
        btnLogout = findViewById(R.id.btn_logout)
        btnDeleteDevice = findViewById(R.id.btn_delete_device)
    }

    private fun populateFields() {
        editServer.setText(prefs.serverUrl)
        editFingerprint.setText(prefs.fingerprint)
        editDevice.setText(prefs.deviceName)
        editUsername.setText(prefs.accountName)
        switchAutoJoin.isChecked = prefs.autoJoin
        textAuthError.text = ""
    }

    private fun setupListeners() {
        btnJoin.setOnClickListener {
            if (busy) return@setOnClickListener
            if (applyPairingFields(toastOnSuccess = false)) detectAndJoin()
        }
        btnRefresh.setOnClickListener {
            refreshIds()
            refreshStatus()
            restoreSavedIfNeeded()
        }
        btnSavePairing.setOnClickListener {
            applyPairingFields(toastOnSuccess = true)
        }
        btnPastePairing.setOnClickListener { pastePairing() }
        btnRegister.setOnClickListener { register() }
        btnLogin.setOnClickListener { login() }
        btnLogout.setOnClickListener { logout() }
        btnDeleteDevice.setOnClickListener { confirmDeleteDevice() }
        btnWeb.setOnClickListener { openWebPage() }
        switchAutoJoin.setOnCheckedChangeListener { _, checked ->
            prefs.autoJoin = checked
            if (checked) JoinScheduler.schedule(this) else JoinScheduler.cancel(this)
        }
    }

    private fun populateIds(ids: DeviceIds.Ids) {
        textIds.text = getString(R.string.detail_ids, ids.imeiMasked, ids.serialMasked)
        textIds.visibility = View.VISIBLE
    }

    private fun refreshIds() {
        if (!hasPhonePermission()) {
            textIds.visibility = View.GONE
            return
        }
        runCatching { DeviceIds.read(this) }
            .onSuccess { populateIds(it) }
            .onFailure { textIds.visibility = View.GONE }
    }

    private fun refreshStatus() {
        if (busy) return
        val status = ZeroTierBridge.status()
        if (!status.available) {
            textStatus.text = getString(R.string.status_service_missing)
        } else {
            textStatus.text = when (status.state) {
                IZeroTierSystem.ONLINE -> getString(R.string.status_online, ZeroTierBridge.nodeHex(status.nodeId))
                IZeroTierSystem.CONNECTING -> getString(R.string.status_connecting)
                IZeroTierSystem.RETRYING -> getString(R.string.status_retrying)
                IZeroTierSystem.FAILED -> getString(R.string.status_failed)
                else -> {
                    if (prefs.config != null) getString(R.string.status_idle)
                    else getString(R.string.status_no_config)
                }
            }
        }

        val config = prefs.config
        textDetail.text = when {
            prefs.session.isNotBlank() -> getString(
                R.string.detail_account,
                prefs.accountName,
                prefs.deviceCount,
                prefs.maxDevices,
            )
            config != null -> getString(R.string.detail_network, config.networkHex())
            else -> getString(R.string.status_no_config)
        }
        cardAccount.visibility = if (prefs.session.isNotBlank()) View.VISIBLE else View.GONE
        if (prefs.session.isNotBlank()) {
            textAccount.text = getString(R.string.account_line, prefs.accountName)
            textQuota.text = getString(R.string.quota_line, prefs.deviceCount, prefs.maxDevices)
        }
    }

    private fun restoreSavedIfNeeded() {
        val config = prefs.config ?: return
        val status = ZeroTierBridge.status()
        if (status.available &&
            status.state == IZeroTierSystem.ONLINE &&
            status.nodeId == config.nodeId
        ) {
            return
        }
        runTask(getString(R.string.msg_restoring)) {
            ZeroTierBridge.restore(config)
            post {
                setBusy(false)
                refreshStatus()
            }
        }
    }

    private fun detectAndJoin() {
        runTask(getString(R.string.msg_looking_up)) {
            val ids = readIds()
            val publicKey = DeviceKey.publicKeyBase64()
            val api = ApiClient(this, prefs)
            val result = api.lookup(ids, publicKey)
            when (result.optString("status")) {
                "registered" -> {
                    val config = ZtConfig.fromApi(result.getJSONObject("zerotier"))
                    prefs.saveConfig(config)
                    result.optJSONObject("device")?.optString("id")
                        ?.takeIf { it.isNotBlank() }
                        ?.let { prefs.saveDeviceId(it) }
                    ZeroTierBridge.restore(config)
                    prefs.lastStatus = "online"
                    JoinScheduler.schedule(this)
                    post {
                        setBusy(false)
                        refreshStatus()
                        toast(getString(R.string.msg_saved))
                    }
                }
                "reauth_required" -> throw ApiException("reauth_required")
                "unregistered" -> throw ApiException("unregistered")
                else -> throw ApiException("bad_envelope")
            }
        }
    }

    private fun register() {
        if (!applyPairingFields(toastOnSuccess = false)) return
        val username = editUsername.text.toString().trim()
        val password = editPassword.text.toString()
        val network = ZtConfig.parseNetworkId(editNetwork.text.toString().trim())
        if (username.length !in 2..32) {
            showErrorText(getString(R.string.error_username))
            return
        }
        if (password.length < 8) {
            showErrorText(getString(R.string.error_password))
            return
        }
        if (network == null) {
            showErrorText(getString(R.string.error_network))
            return
        }

        runTask(getString(R.string.msg_joining)) {
            val ids = readIds()
            val publicKey = DeviceKey.publicKeyBase64()
            val config = ZeroTierBridge.joinNew(network)
            main.post { textStatus.text = getString(R.string.msg_registering) }
            val api = ApiClient(this, prefs)
            val result = api.register(
                username,
                password,
                ids,
                prefs.deviceName,
                publicKey,
                config,
            )
            prefs.saveConfig(config)
            storeAccount(
                session = result.optString("session"),
                fallbackUsername = username,
                account = result.optJSONObject("account"),
                device = result.optJSONObject("device"),
                config = config,
            )
            post {
                editPassword.text.clear()
                setBusy(false)
                refreshStatus()
                toast(getString(R.string.msg_saved))
            }
        }
    }

    private fun login() {
        if (!applyPairingFields(toastOnSuccess = false)) return
        val username = editUsername.text.toString().trim()
        val password = editPassword.text.toString()
        if (username.length !in 2..32) {
            showErrorText(getString(R.string.error_username))
            return
        }
        if (password.length < 8) {
            showErrorText(getString(R.string.error_password))
            return
        }
        val network = ZtConfig.parseNetworkId(editNetwork.text.toString().trim())

        runTask(getString(R.string.msg_looking_up)) {
            val ids = readIds()
            val publicKey = DeviceKey.publicKeyBase64()
            val api = ApiClient(this, prefs)
            val result = api.login(username, password, ids, publicKey)
            when (result.optString("status")) {
                "registered" -> {
                    val config = ZtConfig.fromApi(result.getJSONObject("zerotier"))
                    ZeroTierBridge.restore(config)
                    storeAccount(
                        session = result.optString("session"),
                        fallbackUsername = username,
                        account = result.optJSONObject("account"),
                        device = result.optJSONObject("device"),
                        config = config,
                    )
                }
                "device_unregistered" -> {
                    if (network == null) throw ApiException("no_network")
                    val config = ZeroTierBridge.joinNew(network)
                    val session = result.optString("session")
                    val added = api.addDevice(
                        session,
                        ids,
                        prefs.deviceName,
                        publicKey,
                        config,
                    )
                    storeAccount(
                        session = session,
                        fallbackUsername = username,
                        account = added.optJSONObject("account"),
                        device = added.optJSONObject("device"),
                        config = config,
                    )
                }
                "device_limit_reached" -> throw ApiException("device_limit_reached")
                else -> throw ApiException("unexpected")
            }
            post {
                editPassword.text.clear()
                setBusy(false)
                refreshStatus()
                toast(getString(R.string.msg_saved))
            }
        }
    }

    private fun storeAccount(
        session: String,
        fallbackUsername: String,
        account: JSONObject?,
        device: JSONObject?,
        config: ZtConfig,
    ) {
        prefs.saveConfig(config)
        prefs.saveSession(
            session,
            account?.optString("username")?.takeIf { it.isNotBlank() } ?: fallbackUsername,
            account?.optInt("device_count", prefs.deviceCount) ?: prefs.deviceCount,
            account?.optInt("max_devices", prefs.maxDevices) ?: prefs.maxDevices,
            device?.optString("id")?.takeIf { it.isNotBlank() } ?: prefs.deviceId,
        )
        prefs.lastStatus = "online"
        JoinScheduler.schedule(this)
    }

    private fun logout() {
        val session = prefs.session
        runTask(getString(R.string.msg_looking_up)) {
            if (session.isNotBlank()) {
                runCatching { ApiClient(this, prefs).logout(session) }
            }
            prefs.clearAccountAndConfig()
            JoinScheduler.cancel(this)
            post {
                setBusy(false)
                refreshStatus()
                toast(getString(R.string.msg_logged_out))
            }
        }
    }

    private fun confirmDeleteDevice() {
        AlertDialog.Builder(this)
            .setTitle(R.string.delete_confirm_title)
            .setMessage(R.string.delete_confirm_message)
            .setNegativeButton(R.string.btn_cancel, null)
            .setPositiveButton(R.string.btn_delete) { _, _ -> deleteDevice() }
            .show()
    }

    private fun deleteDevice() {
        val session = prefs.session
        val deviceId = prefs.deviceId
        if (deviceId.isBlank()) {
            showErrorText(getString(R.string.error_generic, "device id"))
            return
        }
        if (session.isBlank()) {
            showErrorText(getString(R.string.error_credentials))
            return
        }
        runTask(getString(R.string.msg_looking_up)) {
            ApiClient(this, prefs).deleteDevice(session, deviceId)
            prefs.clearAccountAndConfig()
            JoinScheduler.cancel(this)
            post {
                setBusy(false)
                refreshStatus()
                toast(getString(R.string.msg_device_deleted))
            }
        }
    }

    private fun openWebPage() {
        if (!prefs.hasPairing) {
            showErrorText(getString(R.string.error_no_server))
            return
        }
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(prefs.serverUrl)))
        }.onFailure {
            showErrorText(getString(R.string.error_generic, it.message.orEmpty()))
        }
    }

    private fun pastePairing() {
        val clipboard = getSystemService(ClipboardManager::class.java)
        val text = clipboard?.primaryClip?.takeIf { it.itemCount > 0 }
            ?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
        if (text.isBlank()) {
            showErrorText(getString(R.string.msg_clipboard_empty))
            return
        }
        val pairing = Pairing.parse(text)
        if (pairing == null) {
            showErrorText(getString(R.string.pairing_invalid))
            return
        }
        editPairing.setText(text.trim())
        editServer.setText(pairing.serverUrl)
        editFingerprint.setText(pairing.fingerprint)
        textAuthError.text = ""
    }

    private fun applyPairingFields(toastOnSuccess: Boolean): Boolean {
        return try {
            val server = Prefs.normalizeServerUrl(editServer.text.toString())
            val fingerprint = Prefs.normalizeFingerprint(editFingerprint.text.toString())
            val previous = prefs.serverUrl
            prefs.savePairing(server, fingerprint, editDevice.text.toString())
            if (previous.isNotBlank() && previous != server) {
                prefs.clearAccountAndConfig()
                JoinScheduler.cancel(this)
            }
            JoinScheduler.schedule(this)
            refreshStatus()
            if (toastOnSuccess) toast(getString(R.string.pairing_saved))
            true
        } catch (failure: Exception) {
            showErrorText(
                if (failure.message?.contains("fingerprint", ignoreCase = true) == true) {
                    getString(R.string.error_fingerprint)
                } else {
                    getString(R.string.error_server)
                },
            )
            false
        }
    }

    private fun runTask(message: String, work: () -> Unit) {
        if (busy) return
        setBusy(true, message)
        textAuthError.text = ""
        worker.execute {
            try {
                work()
            } catch (failure: Exception) {
                main.post {
                    setBusy(false)
                    showError(failure)
                }
            }
        }
    }

    private fun setBusy(value: Boolean, message: String? = null) {
        busy = value
        if (message != null) textStatus.text = message
        val enabled = !value
        listOf(
            btnJoin,
            btnRefresh,
            btnSavePairing,
            btnPastePairing,
            btnRegister,
            btnLogin,
            btnWeb,
            btnLogout,
            btnDeleteDevice,
        ).forEach { it.isEnabled = enabled }
        switchAutoJoin.isEnabled = enabled
        editPairing.isEnabled = enabled
        editServer.isEnabled = enabled
        editFingerprint.isEnabled = enabled
        editDevice.isEnabled = enabled
        editUsername.isEnabled = enabled
        editPassword.isEnabled = enabled
        editNetwork.isEnabled = enabled
    }

    private fun readIds(): DeviceIds.Ids {
        if (!hasPhonePermission()) throw DeviceIdsException("permission")
        return DeviceIds.read(this)
    }

    private fun hasPhonePermission(): Boolean = DeviceIds.hasPermission(this)

    private fun showError(failure: Throwable) {
        showErrorText(friendly(failure))
    }

    private fun showErrorText(message: String) {
        textAuthError.text = message
        Toast.makeText(this, message, Toast.LENGTH_LONG).show()
    }

    private fun friendly(failure: Throwable): String = when (failure) {
        is DeviceIdsException -> if (failure.message == "permission") {
            getString(R.string.error_permission)
        } else {
            getString(R.string.error_ids)
        }
        is ApiException -> when (failure.code) {
            "reauth_required" -> getString(R.string.error_reauth)
            "unregistered" -> getString(R.string.error_unregistered)
            "no_network" -> getString(R.string.error_no_network)
            "no_server" -> getString(R.string.error_no_server)
            "tls_mismatch" -> getString(R.string.error_tls)
            "invalid_credentials", "unauthorized" -> getString(R.string.error_credentials)
            "device_conflict" -> getString(R.string.error_device_conflict)
            "account_exists" -> getString(R.string.error_account_exists)
            "device_limit_reached" -> getString(R.string.error_device_limit)
            "bad_envelope", "too_large" -> getString(R.string.error_bad_envelope)
            else -> if (failure.code.startsWith("http_")) {
                getString(R.string.error_http, failure.code.removePrefix("http_").toIntOrNull() ?: 0)
            } else {
                getString(R.string.error_generic, failure.code)
            }
        }
        is ZeroTierException -> when {
            failure.message == "service" -> getString(R.string.error_service)
            else -> getString(R.string.error_generic, failure.message.orEmpty())
        }
        is SecurityException -> getString(R.string.error_bad_signature)
        is SSLException -> getString(R.string.error_tls)
        is CertificateException -> getString(R.string.error_tls)
        is IllegalArgumentException -> when (failure.message) {
            "network" -> getString(R.string.error_network)
            "fingerprint" -> getString(R.string.error_fingerprint)
            "bad_envelope" -> getString(R.string.error_bad_envelope)
            else -> getString(R.string.error_generic, failure.message.orEmpty())
        }
        is java.io.IOException -> getString(R.string.error_network_io, failure.message.orEmpty())
        else -> getString(R.string.error_generic, failure.message ?: failure.javaClass.simpleName)
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun post(block: () -> Unit) {
        main.post(block)
    }

    companion object {
        private const val REQUEST_PHONE_STATE = 1001
    }
}
