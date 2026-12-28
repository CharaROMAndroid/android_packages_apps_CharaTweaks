"""Host-side resource checks, run with python3 -m unittest discover -s tests."""
from pathlib import Path
import unittest
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
ANDROID = "{http://schemas.android.com/apk/res/android}"


class NavigationGroupsTest(unittest.TestCase):
    def resource(self, name):
        return ET.parse(ROOT / "res" / "xml" / name).getroot()

    def test_ui_groups_keep_existing_destinations(self):
        screen = self.resource("crdroid_settings_ui.xml")
        expected = {
            "ct_ambient_group": {"doze_fragment", "pulse_on_new_tracks",
                                 "edge_light_settings"},
            "ct_appearance_group": {"shade_color_style", "gradient_settings",
                                    "android.theme.customization.fonts",
                                    "system_emoji", "monet_engine",
                                    "icon_pack", "android.theme.customization.navbar",
                                    "settings_icon"},
            "ct_animation_group": {"boot_animation", "charging_animation",
                                   "charging_animation_style"},
            "ct_display_group": {"display_cutout_force_fullscreen_settings",
                                 "screen_off_animation", "smart_pixels"},
        }
        groups = {n.get(ANDROID + "key"): n for n in screen}
        self.assertEqual(set(expected), set(groups))
        for key, children in expected.items():
            self.assertEqual(children, {n.get(ANDROID + "key") for n in groups[key]})
            self.assertTrue(groups[key].get(ANDROID + "title"))

    def test_notification_groups_keep_existing_gated_sections(self):
        screen = self.resource("crdroid_settings_notifications.xml")
        groups = {n.get(ANDROID + "key"): n for n in screen}
        self.assertEqual({"ct_notification_behaviour_group", "heads_up",
                          "light_brightness"}, set(groups))
        self.assertEqual(6, len(groups["ct_notification_behaviour_group"]))
        for pref in groups["heads_up"]:
            if pref.get(ANDROID + "key") != "heads_up_notifications_enabled":
                self.assertEqual("heads_up_notifications_enabled",
                                 pref.get(ANDROID + "dependency"))

    def test_keys_and_dependencies_remain_unambiguous(self):
        for name in ("crdroid_settings_ui.xml", "crdroid_settings_notifications.xml"):
            root = self.resource(name)
            keys = [n.get(ANDROID + "key") for n in root.iter()
                    if n.get(ANDROID + "key")]
            self.assertEqual(len(keys), len(set(keys)), name)
            for n in root.iter():
                dep = n.get(ANDROID + "dependency")
                if dep:
                    self.assertIn(dep, keys, name)


if __name__ == "__main__":
    unittest.main()
