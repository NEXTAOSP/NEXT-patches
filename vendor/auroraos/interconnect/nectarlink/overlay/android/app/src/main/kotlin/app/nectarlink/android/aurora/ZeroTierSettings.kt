// SPDX-License-Identifier: GPL-3.0-or-later
package app.nectarlink.android.aurora

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.nectarlink.android.R
import app.nectarlink.android.ui.pairing.QrScanner
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import java.nio.charset.StandardCharsets
import java.util.Locale
import java.util.concurrent.Executors

@Composable
fun ZeroTierSettingsCard() {
    val context = LocalContext.current
    val prefs = remember {
        context.getSharedPreferences(ZeroTierSession.PREFERENCES, android.content.Context.MODE_PRIVATE)
    }
    var networkId by remember { mutableStateOf(prefs.getString(ZeroTierSession.NETWORK, "") ?: "") }
    var autoConnect by remember { mutableStateOf(prefs.getBoolean(ZeroTierSession.AUTO_CONNECT, false)) }
    var passphrasePrompt by remember { mutableStateOf<Boolean?>(null) }
    var passphrase by remember { mutableStateOf("") }
    var shareToken by remember { mutableStateOf<String?>(null) }
    var importOpen by remember { mutableStateOf(false) }
    var importText by remember { mutableStateOf("") }
    var scanning by remember { mutableStateOf(false) }
    val worker = remember { Executors.newSingleThreadExecutor() }
    val main = remember { Handler(Looper.getMainLooper()) }

    fun notice(message: String) {
        main.post { Toast.makeText(context, message, Toast.LENGTH_LONG).show() }
    }

    fun importShare(raw: String) {
        worker.execute {
            try {
                val share = ZeroTierShareToken.decode(raw)
                val bytes = share.identity.toByteArray(StandardCharsets.US_ASCII)
                try {
                    prefs.edit()
                        .putString(ZeroTierSession.NETWORK, share.networkId)
                        .putBoolean(ZeroTierSession.AUTO_CONNECT, true)
                        .commit()
                    ZeroTierSession.restoreNode(bytes, ZeroTierSession.parseNetworkId(share.networkId), true)
                } finally {
                    bytes.fill(0)
                }
                main.post {
                    networkId = share.networkId
                    autoConnect = true
                    importOpen = false
                    scanning = false
                    importText = ""
                    notice(context.getString(R.string.aurora_zt_imported, share.nodeId()))
                }
            } catch (failure: Exception) {
                notice(failure.message ?: failure.javaClass.simpleName)
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.aurora_zt_title))
        Text(stringResource(R.string.aurora_zt_summary))
        Text(ZeroTierSession.statusLabel(context))
        OutlinedTextField(
            value = networkId,
            onValueChange = { networkId = it.filter { ch -> ch.isLetterOrDigit() }.take(16) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            label = { Text(stringResource(R.string.aurora_zt_network_id)) },
        )
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.aurora_zt_auto_connect))
            Switch(
                checked = autoConnect,
                onCheckedChange = {
                    autoConnect = it
                    prefs.edit().putBoolean(ZeroTierSession.AUTO_CONNECT, it)
                        .putString(ZeroTierSession.NETWORK, networkId.lowercase(Locale.ROOT))
                        .apply()
                    if (it) worker.execute { ZeroTierSession.start(context) }
                    else worker.execute { ZeroTierSession.stop() }
                },
            )
        }
        TextButton(onClick = {
            val id = ZeroTierSession.parseNetworkId(networkId)
            if (id == 0L) {
                notice(context.getString(R.string.aurora_zt_need_network))
            } else {
                prefs.edit().putString(ZeroTierSession.NETWORK, networkId.lowercase(Locale.ROOT)).apply()
                worker.execute { ZeroTierSession.start(context) }
            }
        }) { Text(stringResource(R.string.aurora_zt_join)) }
        TextButton(onClick = { worker.execute { ZeroTierSession.stop() } }) {
            Text(stringResource(R.string.aurora_zt_disconnect))
        }
        TextButton(onClick = {
            worker.execute {
                try {
                    val service = ZeroTierSession.find()
                        ?: throw IllegalStateException(context.getString(R.string.aurora_zt_status_missing))
                    val identity = service.readIdentity()?.toString(Charsets.US_ASCII)?.trim().orEmpty()
                    val network = prefs.getString(ZeroTierSession.NETWORK, "") ?: networkId
                    val token = ZeroTierShareToken.encode(network, identity)
                    main.post { shareToken = token }
                } catch (failure: Exception) {
                    notice(failure.message ?: context.getString(R.string.aurora_zt_need_bound))
                }
            }
        }) { Text(stringResource(R.string.aurora_zt_share)) }
        TextButton(onClick = { importOpen = true }) {
            Text(stringResource(R.string.aurora_zt_import))
        }
        if (android.os.Process.myUid() / 100000 == 0) {
            TextButton(onClick = { passphrasePrompt = true }) {
                Text(stringResource(R.string.aurora_zt_save))
            }
            TextButton(onClick = { passphrasePrompt = false }) {
                Text(stringResource(R.string.aurora_zt_restore))
            }
        }
    }

    shareToken?.let { token ->
        AlertDialog(
            onDismissRequest = { shareToken = null },
            title = { Text(stringResource(R.string.aurora_zt_share_title)) },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                ) {
                    Text(stringResource(R.string.aurora_zt_share_note))
                    Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
                        ShareQr(token, Modifier.size(200.dp))
                    }
                    OutlinedTextField(
                        value = token,
                        onValueChange = {},
                        readOnly = true,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.aurora_zt_share_text)) },
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val clipboard = context.getSystemService(ClipboardManager::class.java)
                    clipboard.setPrimaryClip(
                        ClipData.newPlainText(context.getString(R.string.aurora_zt_share_text), token),
                    )
                    notice(context.getString(R.string.aurora_zt_copied))
                }) { Text(stringResource(R.string.aurora_zt_copy)) }
            },
            dismissButton = {
                TextButton(onClick = { shareToken = null }) {
                    Text(stringResource(R.string.aurora_zt_cancel))
                }
            },
        )
    }

    if (importOpen) {
        AlertDialog(
            onDismissRequest = {
                importOpen = false
                scanning = false
            },
            title = { Text(stringResource(R.string.aurora_zt_import_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.aurora_zt_import_note))
                    if (scanning) {
                        QrScanner(
                            onLink = { importShare(it) },
                            modifier = Modifier.fillMaxWidth().height(240.dp),
                            prefix = ZeroTierShareToken.PREFIX + ":",
                        )
                    } else {
                        OutlinedTextField(
                            value = importText,
                            onValueChange = { importText = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text(stringResource(R.string.aurora_zt_share_text)) },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { importShare(importText) }) {
                    Text(stringResource(R.string.aurora_zt_import))
                }
            },
            dismissButton = {
                TextButton(onClick = { scanning = !scanning }) {
                    Text(
                        stringResource(
                            if (scanning) R.string.aurora_zt_paste else R.string.aurora_zt_scan,
                        ),
                    )
                }
            },
        )
    }

    passphrasePrompt?.let { save ->
        AlertDialog(
            onDismissRequest = { passphrasePrompt = null },
            title = {
                Text(
                    stringResource(
                        if (save) R.string.aurora_zt_save_title else R.string.aurora_zt_restore_title,
                    ),
                )
            },
            text = {
                OutlinedTextField(
                    value = passphrase,
                    onValueChange = { passphrase = it },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    label = { Text(stringResource(R.string.aurora_zt_passphrase)) },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (passphrase.length < 12) {
                        notice(context.getString(R.string.aurora_zt_need_passphrase))
                        return@TextButton
                    }
                    val secret = passphrase.toCharArray()
                    passphrase = ""
                    val prompt = passphrasePrompt
                    passphrasePrompt = null
                    worker.execute {
                        try {
                            val network = prefs.getString(ZeroTierSession.NETWORK, "") ?: ""
                            if (prompt == true) {
                                val service = ZeroTierSession.find()
                                val identity = service?.readIdentity()?.toString(Charsets.US_ASCII)?.trim().orEmpty()
                                DeviceIdentityArchive.save(context, secret, identity, network)
                                notice(context.getString(R.string.aurora_zt_saved))
                            } else {
                                DeviceIdentityArchive.restore(context, secret)
                                notice(context.getString(R.string.aurora_zt_restored))
                            }
                        } catch (failure: Exception) {
                            notice(failure.message ?: failure.javaClass.simpleName)
                        } finally {
                            secret.fill('\u0000')
                        }
                    }
                }) { Text(stringResource(R.string.aurora_zt_ok)) }
            },
            dismissButton = {
                TextButton(onClick = { passphrasePrompt = null }) {
                    Text(stringResource(R.string.aurora_zt_cancel))
                }
            },
        )
    }
}

@Composable
private fun ShareQr(text: String, modifier: Modifier) {
    val matrix = remember(text) {
        runCatching {
            QRCodeWriter().encode(
                text,
                BarcodeFormat.QR_CODE,
                0,
                0,
                mapOf(EncodeHintType.MARGIN to 0),
            )
        }.getOrNull()
    } ?: return
    Canvas(modifier) {
        val cell = size.minDimension / matrix.width
        for (y in 0 until matrix.height) {
            for (x in 0 until matrix.width) {
                if (matrix.get(x, y)) {
                    drawRect(
                        Color.Black,
                        topLeft = Offset(x * cell, y * cell),
                        size = Size(cell, cell),
                    )
                }
            }
        }
    }
}
