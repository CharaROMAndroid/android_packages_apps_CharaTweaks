/*
 * Copyright (C) 2016-2025 crDroid Android Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.crdroid.settings.fragments.lockscreen;

import static android.view.CrossWindowBlurListeners.CROSS_WINDOW_BLUR_SUPPORTED;

import android.content.Context;
import android.content.ContentResolver;
import android.os.Bundle;
import android.os.UserHandle;
import android.provider.Settings;

import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.Preference.OnPreferenceChangeListener;
import androidx.preference.SwitchPreferenceCompat;

import com.android.internal.logging.nano.MetricsProto;
import com.android.settings.R;
import com.android.settings.SettingsPreferenceFragment;

public class MediaArtSettings extends SettingsPreferenceFragment {

    private Preference mBlurLevel;

    private void updateBlurVisibility(String filter) {
        if (mBlurLevel != null) {
            mBlurLevel.setVisible(CROSS_WINDOW_BLUR_SUPPORTED
                    && ("1".equals(filter) || "6".equals(filter)));
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        updateBlurVisibility(Integer.toString(Settings.System.getIntForUser(
                requireContext().getContentResolver(),
                Settings.System.LS_MEDIA_ART_FILTER, 0, UserHandle.USER_CURRENT)));
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        addPreferencesFromResource(R.xml.media_art_settings);
        mBlurLevel = findPreference("ls_media_art_blur_level");
        if (!CROSS_WINDOW_BLUR_SUPPORTED) {
            getPreferenceScreen().removePreference(findPreference("ls_media_art_blur_level"));
            ListPreference filter = findPreference("ls_media_art_filter");
            CharSequence[] entries = filter.getEntries();
            CharSequence[] values = filter.getEntryValues();
            java.util.ArrayList<CharSequence> supportedEntries = new java.util.ArrayList<>();
            java.util.ArrayList<CharSequence> supportedValues = new java.util.ArrayList<>();
            for (int i = 0; i < values.length; i++) {
                if (!"1".contentEquals(values[i]) && !"6".contentEquals(values[i])) {
                    supportedEntries.add(entries[i]);
                    supportedValues.add(values[i]);
                }
            }
            filter.setEntries(supportedEntries.toArray(new CharSequence[0]));
            filter.setEntryValues(supportedValues.toArray(new CharSequence[0]));
            if ("1".equals(filter.getValue()) || "6".equals(filter.getValue())) {
                filter.setValue("0");
            }
        }
        ListPreference filter = findPreference("ls_media_art_filter");
        updateBlurVisibility(filter.getValue());
        filter.setOnPreferenceChangeListener((preference, newValue) -> {
            updateBlurVisibility((String) newValue);
            return true;
        });
    }

    public static void reset(Context context) {
        ContentResolver resolver = context.getContentResolver();
        Settings.System.putIntForUser(resolver,
                Settings.System.LS_MEDIA_ART_ENABLED, 0, UserHandle.USER_CURRENT);
        Settings.System.putIntForUser(resolver,
                Settings.System.LS_MEDIA_ART_FILTER, 0, UserHandle.USER_CURRENT);
        Settings.System.putIntForUser(resolver,
                Settings.System.LS_MEDIA_ART_FADE_LEVEL, 40, UserHandle.USER_CURRENT);
        Settings.System.putIntForUser(resolver,
                Settings.System.LS_MEDIA_ART_BLUR_LEVEL, 200, UserHandle.USER_CURRENT);
        Settings.System.putIntForUser(resolver,
                Settings.System.AMBIENT_MEDIA_ART_ENABLED, 1, UserHandle.USER_CURRENT);
    }

    @Override
    public int getMetricsCategory() {
        return MetricsProto.MetricsEvent.CRDROID_SETTINGS;
    }
}
