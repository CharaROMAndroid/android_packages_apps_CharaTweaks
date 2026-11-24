/*
 * SPDX-FileCopyrightText: 2026 CharaROM
 * SPDX-License-Identifier: Apache-2.0
 */
package com.crdroid.settings.fragments.lockscreen

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.graphics.ColorUtils
import androidx.preference.ListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.SeekBarPreference
import com.android.settings.R
import com.android.systemui.plugins.keyguard.ui.clocks.ClockAxisStyle
import com.android.systemui.plugins.keyguard.ui.clocks.ClockPickerConfig
import com.android.systemui.shared.clocks.ClockRegistry
import java.io.Closeable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Hosts the Wallpaper & style clock controls alongside CharaTweaks' custom clocks.
 *
 * Uses ClockRegistry rather than maintaining another JSON writer or a hardcoded clock list.
 * Plugin loading, user-scoped storage, metadata and font presets match ThemePicker.
 */
class PickerClockPreferences(private val fragment: PreferenceFragmentCompat) : Closeable {
    private val context = fragment.requireContext()
    private val resolver = context.contentResolver
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val provider = PickerClockRegistryProvider(
        context, scope, Dispatchers.Main.immediate, Dispatchers.IO)
    private val registry = provider.get()
    private val face = requireNotNull(fragment.findPreference<Preference>("picker_clock_face"))
    private val presets = requireNotNull(fragment.findPreference<ListPreference>("picker_clock_presets"))
    private val color = requireNotNull(fragment.findPreference<ListPreference>("picker_clock_color"))
    private val tone = requireNotNull(fragment.findPreference<SeekBarPreference>("picker_clock_tone"))
    private var dialog: AlertDialog? = null
    private var closed = false
    private var presetStyles: List<ClockAxisStyle> = emptyList()
    private var pendingWrite = false

    private val colorIds = context.resources.getStringArray(R.array.picker_clock_color_ids)
    private val colorNames = context.resources.obtainTypedArray(R.array.picker_clock_color_names).let { a ->
        try { Array(a.length()) { a.getString(it) ?: "" } } finally { a.recycle() }
    }
    private val colors = context.resources.obtainTypedArray(R.array.picker_clock_colors).let { a ->
        try { IntArray(a.length()) { a.getColor(it, 0) } } finally { a.recycle() }
    }
    private val minimumTones = context.resources.obtainTypedArray(R.array.picker_clock_color_tone_min).let { a ->
        try { IntArray(a.length()) { a.getInt(it, 0) } } finally { a.recycle() }
    }
    private val maximumTones = context.resources.obtainTypedArray(R.array.picker_clock_color_tone_max).let { a ->
        try { IntArray(a.length()) { a.getInt(it, 100) } } finally { a.recycle() }
    }
    private val listener = object : ClockRegistry.ClockChangeListener {
        override fun onCurrentClockChanged() = refresh()
        override fun onAvailableClocksChanged() = refresh()
    }
    private val customClockObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            (fragment as? CustomClockPreview)?.syncWithAppliedClock()
            refresh()
        }
    }

    init {
        color.entries = arrayOf(context.getString(R.string.picker_clock_default_color)) + colorNames
        color.entryValues = arrayOf(DEFAULT_COLOR) + colorIds
        face.setOnPreferenceClickListener { showFaces(); true }
        presets.setOnPreferenceChangeListener { _, value ->
            val style = value.toString().toIntOrNull()?.let { presetStyles.getOrNull(it) }
            if (style == null) false else {
                mutate { old -> old.copy(axes = style).apply { metadata = old.metadata } }
                true
            }
        }
        color.setOnPreferenceChangeListener { _, value ->
            setColor(value.toString(), DEFAULT_TONE)
            true
        }
        tone.setOnPreferenceChangeListener { _, value ->
            setColor(color.value ?: DEFAULT_COLOR, value as Int)
            true
        }
        registry.registerClockChangeListener(listener)
        resolver.registerContentObserver(
            Settings.Secure.getUriFor(Settings.Secure.LOCK_SCREEN_CUSTOM_CLOCK_STYLE),
            false, customClockObserver)
        refresh()
    }

    fun refresh() {
        if (closed) return
        val config = registry.getClockPickerConfig(registry.activeClockId)
        val custom = Settings.Secure.getInt(
            resolver, Settings.Secure.LOCK_SCREEN_CUSTOM_CLOCK_STYLE, 0) != 0
        face.isEnabled = registry.settings != null || config != null
        face.summary = when {
            custom -> context.getString(R.string.picker_clock_current_custom)
            config != null -> config.name
            else -> context.getString(R.string.picker_clock_face_loading)
        }
        val metadata = registry.settings?.metadata
        val colorId = metadata?.optString(COLOR_ID)?.takeIf { it.isNotEmpty() && it != "null" }
            ?: DEFAULT_COLOR
        color.value = colorId
        color.summary = color.entry ?: context.getString(R.string.picker_clock_default_color)
        tone.value = (metadata?.optInt(COLOR_TONE, DEFAULT_TONE) ?: DEFAULT_TONE).coerceIn(0, 100)
        color.isEnabled = !custom && config != null && !pendingWrite
        tone.isEnabled = color.isEnabled && config?.isReactiveToTone == true && colorId != DEFAULT_COLOR

        val labels = mutableListOf<String>()
        val styles = mutableListOf<ClockAxisStyle>()
        config?.presetConfig?.groups?.forEachIndexed { groupIndex, group ->
            group.presets.forEachIndexed { index, style ->
                labels.add(context.getString(R.string.picker_clock_preset, groupIndex + 1, index + 1))
                styles.add(style)
            }
        }
        presetStyles = styles
        presets.entries = labels.toTypedArray()
        presets.entryValues = Array(styles.size) { it.toString() }
        val currentStyle = config?.presetConfig?.current?.style
        presets.value = styles.indexOfFirst { it == currentStyle }.takeIf { it >= 0 }?.toString()
        presets.summary = presets.entry
        presets.isVisible = styles.isNotEmpty()
        presets.isEnabled = !custom && !pendingWrite
        face.isEnabled = face.isEnabled && !pendingWrite
    }

    private fun showFaces() {
        val configs = registry.getClocks().mapNotNull { registry.getClockPickerConfig(it.clockId) }
        if (configs.isEmpty()) {
            face.summary = context.getString(R.string.picker_clock_unavailable)
            return
        }
        // Keep each plugin's own thumbnail and accessible description; no substitute clock artwork.
        val adapter = object : ArrayAdapter<ClockPickerConfig>(
            context, android.R.layout.simple_list_item_single_choice, configs) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val view = super.getView(position, convertView, parent) as TextView
                val config = configs[position]
                view.text = config.name
                view.contentDescription = config.description
                val size = (64 * context.resources.displayMetrics.density).toInt()
                val thumbnail = config.thumbnail.constantState?.newDrawable()?.mutate()
                    ?: config.thumbnail
                thumbnail.setBounds(0, 0, size, size)
                view.setCompoundDrawablesRelative(thumbnail, null, null, null)
                view.compoundDrawablePadding = (16 * context.resources.displayMetrics.density).toInt()
                return view
            }
        }
        val custom = Settings.Secure.getInt(
            resolver, Settings.Secure.LOCK_SCREEN_CUSTOM_CLOCK_STYLE, 0) != 0
        dialog = AlertDialog.Builder(context)
            .setTitle(R.string.picker_clock_face)
            .setSingleChoiceItems(adapter,
                if (custom) -1 else configs.indexOfFirst { it.id == registry.activeClockId }) { dlg, which ->
                val clockId = configs[which].id
                mutate(systemClock = true) { old ->
                    old.copy(clockId = clockId).apply { metadata = old.metadata }
                }
                dlg.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .create()
            .also { it.setOnDismissListener { dialog = null }; it.show() }
    }

    private fun setColor(id: String, progress: Int) {
        val index = colorIds.indexOf(id)
        // Unknown IDs may come from another picker version. Do not silently overwrite them.
        if (id != DEFAULT_COLOR && index < 0) return
        val seed = if (index < 0) null else {
            val lab = DoubleArray(3)
            ColorUtils.colorToLAB(colors[index], lab)
            val luminance = minimumTones[index] +
                progress.toDouble() * (maximumTones[index] - minimumTones[index]) / 100
            ColorUtils.LABToColor(luminance, lab[1], lab[2])
        }
        mutate { old ->
            old.copy(seedColor = seed).apply {
                metadata = old.metadata
                    .put(COLOR_ID, id)
                    .put(COLOR_TONE, progress)
            }
        }
    }

    private fun mutate(systemClock: Boolean = false, update: (com.android.systemui.plugins.keyguard.ui.clocks.ClockSettings) ->
        com.android.systemui.plugins.keyguard.ui.clocks.ClockSettings) {
        if (pendingWrite || closed) return
        pendingWrite = true
        refresh()
        scope.launch {
            try {
                registry.mutateSetting(update)
                if (systemClock) ClockUtils.applyClockStyle(context, 0)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Could not apply clock settings", e)
            } finally {
                pendingWrite = false
                refresh()
            }
        }
    }

    override fun close() {
        closed = true
        dialog?.dismiss()
        dialog = null
        registry.unregisterClockChangeListener(listener)
        resolver.unregisterContentObserver(customClockObserver)
        provider.close()
        scope.cancel()
    }

    companion object {
        private const val TAG = "PickerClockPreferences"
        private const val DEFAULT_COLOR = "DEFAULT"
        private const val DEFAULT_TONE = 75
        private const val COLOR_ID = "metadataSelectedColorId"
        private const val COLOR_TONE = "metadataColorToneProgress"
    }
}
