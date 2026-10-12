#!/usr/bin/env python3
"""Patch Lineage/Voltage SetupWizard: Welcome ADB-root checkbox + strings."""
from __future__ import annotations

import re
import sys
from pathlib import Path

MARKER = "AuroraOS: sukisu adb root welcome"


def patch_welcome_layout(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        return
    # Insert checkbox after accessibility button block
    needle = 'android:text="@string/accessibility_settings" />'
    insert = f'''android:text="@string/accessibility_settings" />

                    <!-- {MARKER} -->
                    <LinearLayout
                        android:id="@+id/aurora_adb_root_row"
                        android:layout_width="match_parent"
                        android:layout_height="wrap_content"
                        android:orientation="horizontal"
                        android:gravity="center_vertical"
                        android:paddingTop="12dp"
                        android:paddingBottom="4dp">
                        <CheckBox
                            android:id="@+id/aurora_adb_root_checkbox"
                            android:layout_width="wrap_content"
                            android:layout_height="wrap_content"
                            android:checked="true" />
                        <TextView
                            android:layout_width="0dp"
                            android:layout_height="wrap_content"
                            android:layout_weight="1"
                            android:paddingStart="8dp"
                            android:text="@string/aurora_suw_adb_root_checkbox"
                            android:textAppearance="?android:attr/textAppearanceMedium" />
                    </LinearLayout>
'''
    if needle not in text:
        raise SystemExit(f"welcome layout anchor missing: {path}")
    path.write_text(text.replace(needle, insert, 1), encoding="utf-8")
    print(f"[sukisu-suw] patched layout {path}")


def patch_welcome_java(path: Path) -> None:
    text = path.read_text(encoding="utf-8")
    if MARKER in text:
        return
    if "import android.widget.CheckBox;" not in text:
        text = text.replace(
            "import android.widget.Button;",
            "import android.widget.Button;\nimport android.widget.CheckBox;\n"
            "import android.provider.Settings;\nimport android.os.SystemProperties;",
        )
    # Hook onNextPressed / start button — override or wrap start click
    if "onNextPressed()" in text and "aurora_adb_root_checkbox" not in text:
        # Add method before onBackPressed
        method = f'''
    // {MARKER}
    private void persistAuroraOsAdbRootFromWelcome() {{
        CheckBox box = findViewById(R.id.aurora_adb_root_checkbox);
        boolean enabled = box == null || box.isChecked();
        Settings.Global.putInt(getContentResolver(), "aurora_adb_root", enabled ? 1 : 0);
        try {{
            SystemProperties.set("persist.plasma.adb_root", enabled ? "1" : "0");
        }} catch (Exception ignored) {{
        }}
    }}

'''
        text = text.replace(
            "    @Override\n    public void onBackPressed() {",
            method + "    @Override\n    public void onBackPressed() {",
        )
        text = text.replace(
            "startButton.setOnClickListener(view -> onNextPressed());",
            "startButton.setOnClickListener(view -> {\n"
            "            persistAuroraOsAdbRootFromWelcome();\n"
            "            onNextPressed();\n"
            "        });",
        )
    path.write_text(text, encoding="utf-8")
    print(f"[sukisu-suw] patched java {path}")


def merge_strings(dst: Path, src_block_file: Path) -> None:
    if not dst.exists():
        return
    chunk = src_block_file.read_text(encoding="utf-8")
    m = re.search(
        r"<!-- AuroraOS root BEGIN -->(.*)<!-- AuroraOS root END -->",
        chunk,
        re.S,
    )
    if not m:
        return
    block = m.group(0)
    text = dst.read_text(encoding="utf-8")
    if "aurora_suw_adb_root_checkbox" in text:
        text = re.sub(
            r"<!-- AuroraOS root BEGIN -->.*?<!-- AuroraOS root END -->",
            block,
            text,
            flags=re.S,
        )
    else:
        text = text.replace("</resources>", block + "\n</resources>")
    dst.write_text(text, encoding="utf-8")
    print(f"[sukisu-suw] strings {dst}")


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit("usage: patch_setupwizard.py <SetupWizard_dir>")
    suw = Path(sys.argv[1])
    vendor = Path(__file__).resolve().parent.parent
    layout = suw / "res/layout/welcome_activity.xml"
    if layout.exists():
        patch_welcome_layout(layout)
    # tablet/tv layouts optional
    for alt in (
        suw / "res/layout-sw600dp/welcome_activity.xml",
        suw / "res/layout-television/welcome_activity.xml",
    ):
        if alt.exists() and "accessibility_settings" in alt.read_text(encoding="utf-8"):
            try:
                patch_welcome_layout(alt)
            except SystemExit:
                pass
    java = suw / "src/org/lineageos/setupwizard/WelcomeActivity.java"
    if java.exists():
        patch_welcome_java(java)
    merge_strings(
        suw / "res/values/strings.xml",
        vendor / "settings/res/values/aurora_root_strings.xml",
    )
    zh = suw / "res/values-zh-rCN/strings.xml"
    if zh.exists():
        merge_strings(zh, vendor / "settings/res/values-zh-rCN/aurora_root_strings.xml")
    elif (suw / "res/values-zh-rCN").exists():
        # create minimal zh overlay file
        zh.write_text(
            (vendor / "settings/res/values-zh-rCN/aurora_root_strings.xml").read_text(
                encoding="utf-8"
            ),
            encoding="utf-8",
        )


if __name__ == "__main__":
    main()
