import pathlib, shutil, tempfile, unittest
from setup_android import setup

ROOT = pathlib.Path(__file__).resolve().parent.parent

class SetupTest(unittest.TestCase):
    def test_wires_template_once(self):
        tmp = pathlib.Path(tempfile.mkdtemp())
        main = tmp / "android/app/src/main"
        (main / "kotlin/com/example/app").mkdir(parents=True)
        (tmp / "android/settings.gradle.kts").write_text("include(\":app\")\n")
        (tmp / "android/app/build.gradle.kts").write_text("plugins {}\n")
        (main / "AndroidManifest.xml").write_text("<manifest>\n    <application/>\n</manifest>\n")
        (main / "kotlin/com/example/app/MainActivity.kt").write_text("package com.example.app\n")
        shutil.copytree(ROOT / "native/app-glue", tmp / "native/app-glue")
        setup(tmp); setup(tmp)
        self.assertEqual((tmp / "android/settings.gradle.kts").read_text().count('include(":vision")'), 1)
        self.assertEqual((main / "AndroidManifest.xml").read_text().count("permission.CAMERA"), 1)
        glue = (main / "kotlin/com/example/app/PoseEngineChannel.kt").read_text()
        self.assertTrue(glue.startswith("package com.example.app\n"))

if __name__ == "__main__":
    unittest.main()
