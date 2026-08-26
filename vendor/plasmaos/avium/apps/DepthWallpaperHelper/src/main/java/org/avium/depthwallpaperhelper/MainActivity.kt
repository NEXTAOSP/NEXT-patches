package org.avium.depthwallpaperhelper

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Button
import android.widget.Toast
import java.io.File
import java.io.FileOutputStream

class MainActivity : Activity() {

    private var pendingTarget: File? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        findViewById<Button>(R.id.btn_wallpaper).setOnClickListener {
            pendingTarget = File(DATA_DIR, WALLPAPER_NAME)
            openPicker()
        }
        findViewById<Button>(R.id.btn_mask).setOnClickListener {
            pendingTarget = File(DATA_DIR, MASK_NAME)
            openPicker()
        }
        findViewById<Button>(R.id.btn_reset).setOnClickListener {
            copySystemDefault(DEFAULT_WALLPAPER_SYSTEM, File(DATA_DIR, WALLPAPER_NAME))
            copySystemDefault(DEFAULT_MASK_SYSTEM, File(DATA_DIR, MASK_NAME))
            notifySystemUi()
            toast(R.string.saved)
        }
    }

    private fun openPicker() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
        }
        startActivityForResult(intent, REQUEST_PICK)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PICK || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        val target = pendingTarget ?: return
        try {
            contentResolver.openInputStream(uri)?.use { input ->
                File(DATA_DIR).mkdirs()
                FileOutputStream(target).use { output -> input.copyTo(output) }
            }
            notifySystemUi()
            toast(R.string.saved)
        } catch (e: Exception) {
            toast(R.string.failed)
        }
    }

    private fun copySystemDefault(srcPath: String, dst: File) {
        File(DATA_DIR).mkdirs()
        File(srcPath).inputStream().use { input ->
            FileOutputStream(dst).use { output -> input.copyTo(output) }
        }
    }

    private fun notifySystemUi() {
        sendBroadcast(
            Intent(ACTION_SETTINGS_CHANGED).addFlags(Intent.FLAG_RECEIVER_INCLUDE_BACKGROUND)
        )
    }

    private fun toast(resId: Int) {
        Toast.makeText(this, resId, Toast.LENGTH_SHORT).show()
    }

    companion object {
        private const val REQUEST_PICK = 1
        private const val DATA_DIR = "/data/system/avium"
        private const val WALLPAPER_NAME = "wallpaper"
        private const val MASK_NAME = "mask"
        private const val DEFAULT_WALLPAPER_SYSTEM = "/system_ext/media/wallpaper/wallpaper"
        private const val DEFAULT_MASK_SYSTEM = "/system_ext/media/wallpaper/mask"
        private const val ACTION_SETTINGS_CHANGED = "org.avium.systemui.lockscreen.SETTINGS_CHANGED"
    }
}
