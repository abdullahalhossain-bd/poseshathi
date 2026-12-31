#!/usr/bin/env python3
"""Wires native/ into the Android project that `flutter create` generates. Safe to run twice."""
import pathlib, re, shutil, sys

MARK = "// posesathi"
MODULES = ["contract", "coach", "pipeline", "vision", "camera"]

def append(path, block):
    text = path.read_text()
    if MARK not in text:
        path.write_text(text.rstrip("\n") + f"\n\n{MARK}\n{block}")

def setup(root):
    android = root / "android"
    settings, app = android / "settings.gradle.kts", android / "app" / "build.gradle.kts"
    manifest = android / "app" / "src" / "main" / "AndroidManifest.xml"
    for f in (settings, app, manifest):
        if not f.is_file():
            sys.exit(f"missing {f}; run `flutter create --platforms=android ...` first (see README)")

    found = list((android / "app" / "src" / "main").rglob("MainActivity.kt"))
    if len(found) != 1:
        sys.exit(f"expected one MainActivity.kt, found {len(found)}")
    package = next(l.split()[1] for l in found[0].read_text().splitlines() if l.startswith("package "))

    # `flutter create` on a project that already has an android/ folder doesn't always
    # rewrite every file — it can leave app/build.gradle.kts with a stale namespace and
    # applicationId from an earlier run (different --org/--project-name) while still
    # regenerating MainActivity.kt with the new package. Mismatched namespace/applicationId
    # vs. the actual MainActivity.kt package is a real crash this project hit once
    # (ClassNotFoundException on launch, old package name), so fix both unconditionally to
    # match the MainActivity.kt we actually found, rather than trusting they're already right.
    gradle_text = app.read_text()
    fixed_text = re.sub(r'(namespace\s*=\s*)"[^"]*"', rf'\1"{package}"', gradle_text)
    fixed_text = re.sub(r'(applicationId\s*=\s*)"[^"]*"', rf'\1"{package}"', fixed_text)
    if fixed_text != gradle_text:
        print(f"fixed namespace/applicationId in {app} to match {package}")
    app.write_text(fixed_text)

    append(settings, "".join(
        f'include(":{m}")\nproject(":{m}").projectDir = file("../native/{m}")\n' for m in MODULES))
    deps = "".join(f'    implementation(project(":{m}"))\n' for m in MODULES)
    append(app, f"""android {{
    compileSdk = 36
    defaultConfig {{ minSdk = 24 }}
    androidResources {{ noCompress += "task" }}
}}

dependencies {{
{deps}}}
""")

    # The Flutter template asks for -Xmx8G plus 4G metaspace, which can crash the Gradle
    # daemon on a PC without that much free memory. Replace it with a smaller limit.
    props = android / "gradle.properties"
    if props.is_file():
        props.write_text(re.sub(
            r"(?m)^org\.gradle\.jvmargs=.*$",
            "org.gradle.jvmargs=-Xmx2G -XX:MaxMetaspaceSize=1G -XX:ReservedCodeCacheSize=256m "
            "-XX:+HeapDumpOnOutOfMemoryError",
            props.read_text()))

    text = manifest.read_text()
    if "android.permission.CAMERA" not in text:
        permissions = ('<uses-permission android:name="android.permission.CAMERA" />\n    '
                       '<uses-permission android:name="android.permission.WRITE_EXTERNAL_STORAGE" '
                       'android:maxSdkVersion="28" />\n    <application')
        manifest.write_text(text.replace("<application", permissions, 1))

    # The offline model manager downloads over the network. Flutter only adds this
    # permission to debug builds, so a release build needs it here.
    text = manifest.read_text()
    if "android.permission.INTERNET" not in text:
        manifest.write_text(text.replace(
            "<application", '<uses-permission android:name="android.permission.INTERNET" />\n    <application', 1))

    text = manifest.read_text()
    if "TTS_SERVICE" not in text:
        manifest.write_text(text.replace("<application", '<queries><intent><action android:name="android.intent.action.TTS_SERVICE" /></intent></queries>\n    <application', 1))

    for name in ("MainActivity.kt", "PoseEngineChannel.kt", "CameraChannel.kt", "TiltSensor.kt"):
        source = (root / "native" / "app-glue" / name).read_text()
        source = source.replace("package com.posesathi.app\n", f"package {package}\n")
        (found[0].parent / name).write_text(source)
    sample = root / "test" / "widget_test.dart"
    if sample.is_file() and "MyApp" in sample.read_text():
        sample.unlink()  # template test for the counter app
    print("android project wired")

if __name__ == "__main__":
    setup(pathlib.Path(sys.argv[1] if len(sys.argv) > 1 else ".").resolve())