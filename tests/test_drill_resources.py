"""Keep Drill's custom row ahead of themed AndroidX layout defaults."""
from pathlib import Path
import unittest
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
ANDROID = "{http://schemas.android.com/apk/res/android}"
SETTINGS = "{http://schemas.android.com/apk/res/com.android.settings}"


class DrillResourcesTest(unittest.TestCase):
    def test_custom_layout_overrides_androidx_theme_default(self):
        screen = ET.parse(ROOT / "res/xml/drill.xml").getroot()
        row, = list(screen)
        self.assertEqual("cr_drill", row.get(ANDROID + "key"))
        # AndroidX reads Preference_layout before Preference_android_layout.
        self.assertEqual("@layout/drill", row.get(SETTINGS + "layout"))
        self.assertEqual("false", row.get(ANDROID + "selectable"))

    def test_custom_layout_contains_accessible_image(self):
        layout = ET.parse(ROOT / "res/layout/drill.xml").getroot()
        image, = list(layout)
        self.assertEqual("ImageView", image.tag)
        self.assertEqual("@drawable/ic_drill_pic", image.get(ANDROID + "src"))
        self.assertEqual("@string/drill_image_description",
                         image.get(ANDROID + "contentDescription"))
        self.assertEqual("wrap_content", layout.get(ANDROID + "layout_height"))


if __name__ == "__main__":
    unittest.main()
