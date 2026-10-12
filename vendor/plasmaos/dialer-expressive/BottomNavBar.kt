/*
 * AuroraOS: Material 3 Expressive floating glass bottom bar for Dialer.
 * 原版语义逐位复刻：selectTab 必回调监听器、注册不立即回调、任意 tab 可挂角标、
 * showVoicemail 隐藏时回落 SPEED_DIAL。OldMainActivityPeer 零改动。
 */
package com.android.dialer.main.impl.bottomnav

import com.android.dialer.R

import android.content.Context
import android.content.SharedPreferences
import android.util.AttributeSet
import android.widget.FrameLayout
import androidx.annotation.IntDef
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

class BottomNavBar(context: Context, attrs: AttributeSet?) : FrameLayout(context, attrs) {

    companion object {
        const val KEY_BLUR = "glass_blur"
        const val KEY_TRANSPARENCY = "glass_transparency"
        const val KEY_BRIGHTNESS = "glass_brightness"
        const val KEY_MONET = "glass_monet"
    }

    @Retention(AnnotationRetention.SOURCE)
    @IntDef(TabIndex.NONE, TabIndex.SPEED_DIAL, TabIndex.CALL_LOG, TabIndex.CONTACTS, TabIndex.VOICEMAIL)
    annotation class TabIndex {
        companion object {
            const val NONE = -1
            const val SPEED_DIAL = 0
            const val CALL_LOG = 1
            const val CONTACTS = 2
            const val VOICEMAIL = 3
        }
    }

    interface OnBottomNavTabSelectedListener {
        fun onSpeedDialSelected()
        fun onCallLogSelected()
        fun onContactsSelected()
        fun onVoicemailSelected()
    }

    private val listeners = ArrayList<OnBottomNavTabSelectedListener>()
    private val prefs: SharedPreferences =
        androidx.preference.PreferenceManager.getDefaultSharedPreferences(context)

    private var currentTab by mutableIntStateOf(TabIndex.SPEED_DIAL)
    private var voicemailShown by mutableStateOf(false)
    private var badgeSpeedDial by mutableIntStateOf(0)
    private var badgeCallLog by mutableIntStateOf(0)
    private var badgeContacts by mutableIntStateOf(0)
    private var badgeVoicemail by mutableIntStateOf(0)

    // 玻璃四参数（设置 > 显示选项 里的滑杆实时调节，语义同音乐）
    private var cfgBlur by mutableIntStateOf(prefs.getInt(KEY_BLUR, 28))
    private var cfgTransparency by mutableIntStateOf(prefs.getInt(KEY_TRANSPARENCY, 40))
    private var cfgBrightness by mutableIntStateOf(prefs.getInt(KEY_BRIGHTNESS, 5))
    private var cfgMonet by mutableIntStateOf(prefs.getInt(KEY_MONET, 65))

    private val prefsListener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            when (key) {
                KEY_BLUR -> cfgBlur = prefs.getInt(KEY_BLUR, 28)
                KEY_TRANSPARENCY -> cfgTransparency = prefs.getInt(KEY_TRANSPARENCY, 40)
                KEY_BRIGHTNESS -> cfgBrightness = prefs.getInt(KEY_BRIGHTNESS, 5)
                KEY_MONET -> cfgMonet = prefs.getInt(KEY_MONET, 65)
            }
        }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        prefs.registerOnSharedPreferenceChangeListener(prefsListener)
    }

    override fun onDetachedFromWindow() {
        prefs.unregisterOnSharedPreferenceChangeListener(prefsListener)
        super.onDetachedFromWindow()
    }

    override fun onFinishInflate() {
        super.onFinishInflate()
        // 布局 XML 里还带着旧版 4 个 tab include，清掉换成 Compose 实现
        removeAllViews()
        // 底衬：对身后内容实时模糊（快照方案；RenderEffect 模糊不了"背后"）
        // 容器高度由布局固定（64dp），子层直接铺满；
        // wrap_content 下 Compose 测量会撑满可用空间导致全屏 bug，勿改回
        addView(
            AuroraBlurView(context),
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT),
        )
        val compose = ComposeView(context)
        addView(compose, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        compose.setContent { AuroraBarUi() }
    }

    fun selectTab(@TabIndex tab: Int) {
        currentTab = when (tab) {
            TabIndex.SPEED_DIAL, TabIndex.CALL_LOG, TabIndex.CONTACTS, TabIndex.VOICEMAIL -> tab
            else -> throw IllegalStateException("Invalid tab: $tab")
        }
        for (l in listeners) notifyListener(l, currentTab)
    }

    fun showVoicemail(showTab: Boolean) {
        val wasVisible = voicemailShown
        voicemailShown = showTab
        if (wasVisible && !showTab && currentTab == TabIndex.VOICEMAIL) {
            selectTab(TabIndex.SPEED_DIAL)
        }
    }

    fun setNotificationCount(@TabIndex tab: Int, count: Int) {
        when (tab) {
            TabIndex.SPEED_DIAL -> badgeSpeedDial = count
            TabIndex.CALL_LOG -> badgeCallLog = count
            TabIndex.CONTACTS -> badgeContacts = count
            TabIndex.VOICEMAIL -> badgeVoicemail = count
            else -> throw IllegalStateException("Invalid tab: $tab")
        }
    }

    fun addOnTabSelectedListener(listener: OnBottomNavTabSelectedListener) {
        listeners.add(listener)
    }

    private fun notifyListener(l: OnBottomNavTabSelectedListener, tab: Int) {
        when (tab) {
            TabIndex.SPEED_DIAL -> l.onSpeedDialSelected()
            TabIndex.CALL_LOG -> l.onCallLogSelected()
            TabIndex.CONTACTS -> l.onContactsSelected()
            TabIndex.VOICEMAIL -> l.onVoicemailSelected()
        }
    }

    fun getSelectedTab(): Int = currentTab

    // ---------- Compose UI ----------

    @Composable
    private fun AuroraBarUi() {
        val surface = MaterialTheme.colorScheme.surface
        val scrim = blend(surface, MaterialTheme.colorScheme.primary, cfgMonet / 100f)
            .copy(alpha = ((100 - cfgTransparency) / 100f * 0.55f + 0.15f).coerceIn(0f, 1f))
        val bright = (cfgBrightness / 100f).coerceIn(-0.5f, 0.5f)
        val scrimFinal =
            if (bright >= 0) blend(scrim, Color.White, bright) else blend(scrim, Color.Black, -bright)

        Surface(
            modifier = Modifier.fillMaxSize(),
            shape = RoundedCornerShape(32.dp),
            color = scrimFinal,
            shadowElevation = if (cfgBlur > 0) 0.dp else 6.dp,
            tonalElevation = 1.dp,
        ) {
            Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        ) {
                BarItem(R.string.tab_title_speed_dial,
                    R.drawable.quantum_ic_star_vd_theme_24, TabIndex.SPEED_DIAL, badgeSpeedDial)
                BarItem(R.string.tab_title_call_history,
                    R.drawable.quantum_ic_access_time_vd_theme_24, TabIndex.CALL_LOG, badgeCallLog)
                BarItem(R.string.tab_all_contacts,
                    R.drawable.quantum_ic_people_outline_vd_theme_24, TabIndex.CONTACTS, badgeContacts)
                if (voicemailShown) {
                    BarItem(R.string.tab_title_voicemail,
                        R.drawable.quantum_ic_voicemail_vd_theme_24, TabIndex.VOICEMAIL, badgeVoicemail)
                }
            }
        }
    }

    private fun blend(a: Color, b: Color, t: Float): Color = Color(
        red = a.red + (b.red - a.red) * t,
        green = a.green + (b.green - a.green) * t,
        blue = a.blue + (b.blue - a.blue) * t,
        alpha = a.alpha,
    )

    @Composable
    private fun androidx.compose.foundation.layout.RowScope.BarItem(
        labelRes: Int,
        iconRes: Int,
        @TabIndex tab: Int,
        badge: Int,
    ) {
        val selected = currentTab == tab
        val tint by animateColorAsState(
            if (selected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurfaceVariant,
            label = "tint",
        )
        val scale by animateFloatAsState(
            targetValue = if (selected) 1.15f else 1f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMediumLow,
            ),
            label = "scale",
        )
        val pill by animateColorAsState(
            if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.9f)
            else Color.Transparent,
            label = "pill",
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) { selectTab(tab) },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .height(34.dp)
                    .background(pill, RoundedCornerShape(17.dp)),
                contentAlignment = Alignment.Center,
            ) {
                BadgedBox(badge = { if (badge > 0) Badge { Text(badge.toString()) } }) {
                    Icon(
                        painterResource(iconRes),
                        contentDescription = stringResource(labelRes),
                        tint = tint,
                        modifier = Modifier.size(24.dp).scale(scale),
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                stringResource(labelRes),
                style = MaterialTheme.typography.labelMedium,
                color = tint,
                maxLines = 1,
            )
        }
    }
}
