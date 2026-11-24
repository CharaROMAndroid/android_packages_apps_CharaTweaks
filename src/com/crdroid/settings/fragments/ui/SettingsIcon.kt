/*
 * SPDX-FileCopyrightText: crDroid Android Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.crdroid.settings.fragments.ui

import android.content.Context
import android.os.Bundle
import android.os.UserHandle
import android.provider.Settings

import androidx.preference.Preference
import androidx.preference.ListPreference

import com.android.internal.logging.nano.MetricsProto
import com.android.settings.R
import com.android.settings.SettingsPreferenceFragment

class SettingsIcon : SettingsPreferenceFragment() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        addPreferencesFromResource(R.xml.settings_icons)
        val style = findPreference<ListPreference>("settings_icon_style")!!
        updateIconControls(style.value?.toIntOrNull() ?: 0)
        style.setOnPreferenceChangeListener { _, value ->
            updateIconControls((value as String).toIntOrNull() ?: 0)
            true
        }
    }

    override fun onResume() {
        super.onResume()
        updateIconControls(Settings.System.getIntForUser(
            requireContext().contentResolver,
            "settings_icon_style", 0, UserHandle.USER_CURRENT
        ))
    }

    private fun updateIconControls(style: Int) {
        // Match IconTinterUtils: accent-only modes ignore the palette, and
        // glyph-only modes have no background or outline to round.
        findPreference<Preference>("settings_icon_random_colors")?.isEnabled =
            style in 0..2 || style == 4 || style == 5
        findPreference<Preference>("settings_icon_corner_style")?.isEnabled = style in 0..4
    }

    override fun getMetricsCategory(): Int = MetricsProto.MetricsEvent.CRDROID_SETTINGS

    companion object {
        @JvmStatic
        fun reset(context: Context) {
            val resolver = context.contentResolver
            Settings.System.putIntForUser(resolver,
                    "settings_icon_style", 0, UserHandle.USER_CURRENT)
            Settings.System.putIntForUser(resolver,
                    "settings_icon_random_colors", 0, UserHandle.USER_CURRENT)
            Settings.System.putIntForUser(resolver,
                    "settings_icon_corner_style", 0, UserHandle.USER_CURRENT)
        }
    }
}
