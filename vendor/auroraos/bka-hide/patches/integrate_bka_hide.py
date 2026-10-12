#!/usr/bin/env python3
"""Integrate Neotric-OS BKA-style hide (no libc environment hide).

Copies PropImitation / Keybox / HideDeveloper utils and patches hooks.
MARKER: AuroraOS: bka hide
"""
from __future__ import annotations

import shutil
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[3]
VENDOR = Path(__file__).resolve().parents[1]
SOURCE = Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / "source"
FB = SOURCE / "frameworks/base"
MARKER = "AuroraOS: bka hide"


def ensure_once(path: Path, needle: str, insert: str, anchor: str, after: bool = True) -> None:
    text = path.read_text(encoding="utf-8")
    if needle in text:
        print(f"[bka-hide] {path.name}: already has {needle!r}")
        return
    if anchor not in text:
        raise SystemExit(f"[bka-hide] anchor missing in {path}: {anchor!r}")
    if after:
        text = text.replace(anchor, anchor + insert, 1)
    else:
        text = text.replace(anchor, insert + anchor, 1)
    path.write_text(text, encoding="utf-8")
    print(f"[bka-hide] patched {path.relative_to(SOURCE)}")


def copy_utils() -> None:
    util_dst = FB / "core/java/com/android/internal/util"
    shutil.copy2(VENDOR / "frameworks/PropImitationHooks.java", util_dst / "PropImitationHooks.java")
    aurora_dst = util_dst / "plasmaos"
    aurora_dst.mkdir(parents=True, exist_ok=True)
    for name in (
        "HideDeveloperStatusUtils.java",
        "IKeyboxProvider.java",
        "KeyProviderManager.java",
        "KeyboxImitationHooks.java",
        "KeyboxUtils.java",
    ):
        shutil.copy2(VENDOR / "frameworks/plasmaos" / name, aurora_dst / name)
    print("[bka-hide] copied framework utils")


def ensure_vboot_secure_constants(text: str) -> tuple[str, bool]:
    """Neotric KeyboxImitationHooks needs VBOOT_KEY / VBOOT_HASH (easy to miss after partial apply)."""
    if "VBOOT_KEY" in text and "VBOOT_HASH" in text:
        return text, False
    block = '''
        /**
         * Store vboot key for keybox leaf attestation.
         * @hide
         */
        @Readable
        public static final String VBOOT_KEY = "vboot_key";

        /**
         * Store vboot hash for keybox leaf attestation.
         * @hide
         */
        @Readable
        public static final String VBOOT_HASH = "vboot_hash";

'''
    for anchor in (
        '        public static final String GMS_CERT_CHAIN = "gms_cert_chain";\n',
        '        public static final String KEYBOX_DATA = "keybox_data";\n',
    ):
        if anchor in text:
            return text.replace(anchor, anchor + block, 1), True
    raise SystemExit("[bka-hide] cannot insert VBOOT_KEY/HASH (GMS_CERT_CHAIN/KEYBOX_DATA missing)")


def patch_settings_secure() -> None:
    path = FB / "core/java/android/provider/Settings.java"
    text = path.read_text(encoding="utf-8")
    if "HIDE_DEVELOPER_STATUS" in text and "PIF_DATA" in text and "KEYBOX_DATA" in text:
        print("[bka-hide] Settings.Secure constants already present")
    else:
        # Import
        if "HideDeveloperStatusUtils" not in text:
            ensure_once(
                path,
                "HideDeveloperStatusUtils",
                "import com.android.internal.util.auroraos.HideDeveloperStatusUtils;\n",
                "import com.android.internal.util.Preconditions;\n",
                after=False,
            )
            text = path.read_text(encoding="utf-8")
        snippet = '''
        /**
         * Comma-separated packages for which ADB/dev Settings reads return 0.
         * @hide
         */
        @Readable
        public static final String HIDE_DEVELOPER_STATUS = "hide_developer_status";

        /**
         * User-provided Play Integrity props JSON.
         * @hide
         */
        @Readable
        public static final String PIF_DATA = "pif_data";

        /**
         * Fetched Play Integrity props JSON.
         * @hide
         */
        @Readable
        public static final String FETCHED_PIF = "fetched_pif";

        /**
         * User-imported keybox XML for attestation spoofing.
         * @hide
         */
        @Readable
        public static final String KEYBOX_DATA = "keybox_data";

        /**
         * Allow GMS cert chain when keybox present (0/1).
         * @hide
         */
        public static final String GMS_CERT_CHAIN = "gms_cert_chain";

'''
        if "HIDE_DEVELOPER_STATUS" not in text:
            anchor = '        public static final String HIDE_APPLIST = "hide_applist";\n'
            if anchor not in text:
                raise SystemExit("[bka-hide] HIDE_APPLIST anchor missing in Settings.java")
            text = text.replace(anchor, anchor + snippet, 1)
            path.write_text(text, encoding="utf-8")
            print("[bka-hide] Settings.Secure constants added")

    text = path.read_text(encoding="utf-8")
    text, vboot_added = ensure_vboot_secure_constants(text)
    if vboot_added:
        path.write_text(text, encoding="utf-8")
        print("[bka-hide] Settings.Secure VBOOT_KEY/VBOOT_HASH added")
    else:
        print("[bka-hide] Settings.Secure VBOOT_KEY/VBOOT_HASH already present")

    # Hook getInt in Global / System / Secure — Neotric patches many; hook Global+Secure getInt(cr,name,def)
    text = path.read_text(encoding="utf-8")
    hook = (
        "            // "
        + MARKER
        + "\n"
        + "            if (HideDeveloperStatusUtils.shouldHideDevStatus(cr, cr.getPackageName(), name)) {\n"
        + "                return 0;\n"
        + "            }\n"
    )
    # Only patch Secure.getInt / Global.getInt with default — find first occurrences carefully
    import re

    def inject_getint(block_class: str) -> None:
        nonlocal text
        # Match "public static int getInt(ContentResolver cr, String name, int def)" inside nested class is hard;
        # inject after method signature line for Global and Secure.
        pattern = (
            r"(public static int getInt\(ContentResolver cr, String name, int def\) \{\n)"
        )
        matches = list(re.finditer(pattern, text))
        if not matches:
            print(f"[bka-hide] WARN: no getInt(cr,name,def) in Settings.java")
            return
        # Patch up to 3 occurrences (Global/System/Secure) that lack marker nearby
        count = 0
        out = []
        last = 0
        for m in matches:
            if count >= 3:
                break
            start = m.end()
            window = text[start : start + 180]
            if "HideDeveloperStatusUtils.shouldHideDevStatus" in window:
                continue
            out.append(text[last:start])
            out.append(hook)
            last = start
            count += 1
        out.append(text[last:])
        text = "".join(out)
        print(f"[bka-hide] injected HideDeveloper into {count} Settings.getInt sites")

    if "HideDeveloperStatusUtils.shouldHideDevStatus" not in text:
        inject_getint("all")
        path.write_text(text, encoding="utf-8")
    else:
        print("[bka-hide] Settings.getInt hide hooks already present")


def patch_validators() -> None:
    path = (
        FB
        / "packages/SettingsProvider/src/android/provider/settings/validators/SecureSettingsValidators.java"
    )
    text = path.read_text(encoding="utf-8")
    inserts = [
        ("HIDE_DEVELOPER_STATUS", "        VALIDATORS.put(Secure.HIDE_DEVELOPER_STATUS, ANY_STRING_VALIDATOR);\n"),
        ("PIF_DATA", "        VALIDATORS.put(Secure.PIF_DATA, ANY_STRING_VALIDATOR);\n"),
        ("FETCHED_PIF", "        VALIDATORS.put(Secure.FETCHED_PIF, ANY_STRING_VALIDATOR);\n"),
        ("KEYBOX_DATA", "        VALIDATORS.put(Secure.KEYBOX_DATA, ANY_STRING_VALIDATOR);\n"),
        ("GMS_CERT_CHAIN", "        VALIDATORS.put(Secure.GMS_CERT_CHAIN, BOOLEAN_VALIDATOR);\n"),
        ("VBOOT_KEY", "        VALIDATORS.put(Secure.VBOOT_KEY, ANY_STRING_VALIDATOR);\n"),
        ("VBOOT_HASH", "        VALIDATORS.put(Secure.VBOOT_HASH, ANY_STRING_VALIDATOR);\n"),
    ]
    changed = False
    for key, line in inserts:
        if key in text and f"Secure.{key}" in text and "VALIDATORS.put(Secure." + key in text:
            continue
        if f"VALIDATORS.put(Secure.{key}" in text:
            continue
        anchor = "        VALIDATORS.put(Secure.HIDE_APPLIST, ANY_STRING_VALIDATOR);\n"
        if anchor not in text:
            raise SystemExit("[bka-hide] HIDE_APPLIST validator anchor missing")
        text = text.replace(anchor, anchor + line, 1)
        changed = True
    if changed:
        path.write_text(text, encoding="utf-8")
        print("[bka-hide] SecureSettingsValidators updated")
    else:
        print("[bka-hide] SecureSettingsValidators already OK")


def patch_instrumentation() -> None:
    path = FB / "core/java/android/app/Instrumentation.java"
    text = path.read_text(encoding="utf-8")
    if "PropImitationHooks.setProps" in text:
        print("[bka-hide] Instrumentation already hooked")
        return
    if "import com.android.internal.util.PropImitationHooks;" not in text:
        text = text.replace(
            "import android.util.Log;\n",
            "import android.util.Log;\n\nimport com.android.internal.util.PropImitationHooks;\n",
            1,
        )
    # After app.attach(context); in newApplication methods
    needle = "        app.attach(context);\n        return app;"
    repl = (
        "        app.attach(context);\n"
        "        // "
        + MARKER
        + "\n"
        + "        PropImitationHooks.setProps(context);\n"
        + "        return app;"
    )
    if needle not in text:
        raise SystemExit("[bka-hide] Instrumentation attach anchor missing")
    text = text.replace(needle, repl)
    path.write_text(text, encoding="utf-8")
    print("[bka-hide] Instrumentation PropImitationHooks.setProps")


def patch_keystore() -> None:
    ks = FB / "keystore/java/android/security/KeyStore2.java"
    text = ks.read_text(encoding="utf-8")
    if "KeyboxImitationHooks.onGetKeyEntry" not in text:
        if "import com.android.internal.util.auroraos.KeyboxImitationHooks;" not in text:
            text = text.replace(
                "import android.util.Log;\n",
                "import android.util.Log;\n\nimport com.android.internal.util.auroraos.KeyboxImitationHooks;\n",
                1,
            )
        old = (
            "        return handleRemoteExceptionWithRetry((service) -> service.getKeyEntry(descriptor));"
        )
        new = (
            "        // "
            + MARKER
            + "\n"
            + "        return KeyboxImitationHooks.onGetKeyEntry(\n"
            + "                handleRemoteExceptionWithRetry((service) -> service.getKeyEntry(descriptor)));"
        )
        if old not in text:
            raise SystemExit("[bka-hide] KeyStore2 getKeyEntry anchor missing")
        text = text.replace(old, new, 1)
        ks.write_text(text, encoding="utf-8")
        print("[bka-hide] KeyStore2 KeyboxImitationHooks")
    else:
        print("[bka-hide] KeyStore2 already hooked")

    spi = FB / "keystore/java/android/security/keystore2/AndroidKeyStoreSpi.java"
    text = spi.read_text(encoding="utf-8")
    if "PropImitationHooks.onEngineGetCertificateChain" not in text:
        if "import com.android.internal.util.PropImitationHooks;" not in text:
            text = text.replace(
                "import com.android.internal.annotations.VisibleForTesting;\n",
                "import com.android.internal.annotations.VisibleForTesting;\n"
                "import com.android.internal.util.PropImitationHooks;\n",
                1,
            )
        old = "    public Certificate[] engineGetCertificateChain(String alias) {\n"
        new = (
            old
            + "        // "
            + MARKER
            + "\n"
            + "        PropImitationHooks.onEngineGetCertificateChain();\n"
        )
        if old not in text:
            raise SystemExit("[bka-hide] AndroidKeyStoreSpi engineGetCertificateChain missing")
        text = text.replace(old, new, 1)
        spi.write_text(text, encoding="utf-8")
        print("[bka-hide] AndroidKeyStoreSpi PropImitationHooks")
    else:
        print("[bka-hide] AndroidKeyStoreSpi already hooked")


def patch_framework_res_defaults() -> None:
    """Ensure config_* symbols exist (empty defaults) in frameworks res."""
    strings = FB / "core/res/res/values/config.xml"
    # Prefer overlay package; also inject empty defaults into frameworks if missing.
    arrays = FB / "core/res/res/values/arrays.xml"
    # Use symbols.xml / config via overlay only — create product overlay instead.
    print("[bka-hide] framework res defaults via CertifiedPropsOverlay product package")


def install_stub_rom_hide() -> None:
    stub = VENDOR / "bionic/custom_rom_hide.cpp"
    dst = SOURCE / "bionic/libc/bionic/custom_rom_hide.cpp"
    if not stub.is_file():
        raise SystemExit(f"[bka-hide] stub missing: {stub}")
    shutil.copy2(stub, dst)
    print("[bka-hide] installed custom_rom_hide stub (env hide off)")


def main() -> None:
    if not FB.is_dir():
        raise SystemExit(f"[bka-hide] frameworks/base missing under {SOURCE}")
    install_stub_rom_hide()
    copy_utils()
    patch_settings_secure()
    patch_validators()
    patch_instrumentation()
    patch_keystore()
    patch_framework_res_defaults()
    print("[bka-hide] integrate done")


if __name__ == "__main__":
    main()
