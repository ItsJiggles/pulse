#!/usr/bin/env bash
set -euo pipefail

if [ $# -lt 1 ]; then
  echo "Usage: $0 <input.apk> [output.apk] [activity-smali-path]"
  echo "Example: $0 target.apk target_pulse.apk"
  exit 1
fi

INPUT_APK="$(realpath "$1")"
BASE_NAME="$(basename "$INPUT_APK" .apk)"
OUTPUT_APK="${2:-"$(dirname "$INPUT_APK")/${BASE_NAME}_pulse.apk"}"
ACTIVITY_SMALI_REL="${3:-}"

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"
BUILD_TOOLS="$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -n 1)"
PLATFORM_JAR="$(ls "$ANDROID_HOME"/platforms/android-*/android.jar | sort -V | tail -n 1)"

WORK_DIR="$(mktemp -d -t pulse_inject_XXXXXX)"
trap 'rm -rf "$WORK_DIR"' EXIT

echo "==> Using build-tools: $BUILD_TOOLS"
echo "==> Using platform:    $PLATFORM_JAR"

# 1. Compile PulseOverlay.java -> classes.dex
mkdir -p "$WORK_DIR/classes" "$WORK_DIR/dex"
echo "==> Compiling PulseOverlay.java..."
javac --release 11 \
  -cp "$PLATFORM_JAR" \
  -d "$WORK_DIR/classes" \
  "$SCRIPT_DIR/src/cfd/teddynunyah/pulse/overlay/PulseOverlay.java"

"$BUILD_TOOLS/d8" \
  --lib "$PLATFORM_JAR" \
  --min-api 26 \
  --output "$WORK_DIR/dex" \
  "$WORK_DIR"/classes/cfd/teddynunyah/pulse/overlay/*.class

# 2. Decode target APK
echo "==> Decoding $INPUT_APK..."
apktool d -f -o "$WORK_DIR/apk" "$INPUT_APK"

# 3. Patch AndroidManifest.xml (add VIBRATE + optional usb.host)
python3 - "$WORK_DIR/apk/AndroidManifest.xml" "$ACTIVITY_SMALI_REL" <<'EOF'
import sys, xml.etree.ElementTree as ET

manifest_path = sys.argv[1]
with open(manifest_path, "r", encoding="utf-8") as f:
    text = f.read()

additions = []
if "android.permission.VIBRATE" not in text:
    additions.append('    <uses-permission android:name="android.permission.VIBRATE"/>')
if "android.hardware.usb.host" not in text:
    additions.append('    <uses-feature android:name="android.hardware.usb.host" android:required="false"/>')

if additions:
    marker = "<application"
    idx = text.find(marker)
    if idx == -1:
        raise RuntimeError("Could not find <application tag in AndroidManifest.xml")
    text = text[:idx] + "\n".join(additions) + "\n    " + text[idx:]
    with open(manifest_path, "w", encoding="utf-8") as f:
        f.write(text)
    print("Patched AndroidManifest.xml")
EOF

# 4. Find launcher Activity smali if not provided
if [ -z "$ACTIVITY_SMALI_REL" ]; then
  ACTIVITY_CLASS="$(python3 - "$WORK_DIR/apk/AndroidManifest.xml" <<'EOF'
import sys, xml.etree.ElementTree as ET
ns = {"a": "http://schemas.android.com/apk/res/android"}
tree = ET.parse(sys.argv[1])
root = tree.getroot()
pkg = root.attrib.get("package", "")
for act in root.findall("./application/activity"):
    for intent in act.findall("./intent-filter"):
        actions = [a.attrib.get(f"{{{ns['a']}}}name") for a in intent.findall("./action")]
        cats = [c.attrib.get(f"{{{ns['a']}}}name") for c in intent.findall("./category")]
        if "android.intent.action.MAIN" in actions and "android.intent.category.LAUNCHER" in cats:
            name = act.attrib.get(f"{{{ns['a']}}}name", "")
            if name.startswith("."):
                name = pkg + name
            elif "." not in name:
                name = pkg + "." + name
            print(name)
            sys.exit(0)
sys.exit(1)
EOF
)"
  ACTIVITY_SMALI_REL="$(echo "$ACTIVITY_CLASS" | tr '.' '/').smali"
  echo "==> Detected launcher activity: $ACTIVITY_CLASS"
fi

ACTIVITY_SMALI="$(find "$WORK_DIR/apk" -maxdepth 6 -path "*/smali*/$ACTIVITY_SMALI_REL" | head -n 1)"
if [ -z "$ACTIVITY_SMALI" ] || [ ! -f "$ACTIVITY_SMALI" ]; then
  echo "ERROR: Could not locate smali file for $ACTIVITY_SMALI_REL"
  exit 1
fi
echo "==> Patching $ACTIVITY_SMALI..."

# 5. Hook onCreate / onDestroy in the Activity smali
python3 - "$ACTIVITY_SMALI" <<'EOF'
import re, sys

path = sys.argv[1]
with open(path, "r", encoding="utf-8") as f:
    s = f.read()

if "PulseOverlay;->attach" in s:
    print("Already hooked.")
    sys.exit(0)

m_super = re.search(r"^\.super\s+(L[^;]+;)", s, re.MULTILINE)
if not m_super:
    raise RuntimeError("Could not find .super directive in activity smali")
super_cls = m_super.group(1)

if re.search(r"\.method\s+.*?\bonCreate\(Landroid/os/Bundle;\)V", s):
    s = re.sub(
        r"(\.method\s+.*?\bonCreate\(Landroid/os/Bundle;\)V.*?)(\n\s*return-void)",
        r"\1\n    invoke-static {p0}, Lcfd/teddynunyah/pulse/overlay/PulseOverlay;->attach(Landroid/app/Activity;)V\2",
        s,
        count=1,
        flags=re.DOTALL,
    )
else:
    s += f"""
.method public onCreate(Landroid/os/Bundle;)V
    .locals 0

    invoke-super {{p0, p1}}, {super_cls}->onCreate(Landroid/os/Bundle;)V

    invoke-static {{p0}}, Lcfd/teddynunyah/pulse/overlay/PulseOverlay;->attach(Landroid/app/Activity;)V

    return-void
.end method
"""

if re.search(r"\.method\s+.*?\bonDestroy\(\)V", s):
    s = re.sub(
        r"(\.method\s+.*?\bonDestroy\(\)V\s*\n\s*\.locals\s+\d+\s*\n)",
        r"\1    invoke-static {p0}, Lcfd/teddynunyah/pulse/overlay/PulseOverlay;->detach(Landroid/app/Activity;)V\n",
        s,
        count=1,
    )
else:
    s += f"""
.method public onDestroy()V
    .locals 0

    invoke-static {{p0}}, Lcfd/teddynunyah/pulse/overlay/PulseOverlay;->detach(Landroid/app/Activity;)V

    invoke-super {{p0}}, {super_cls}->onDestroy()V

    return-void
.end method
"""

with open(path, "w", encoding="utf-8") as f:
    f.write(s)
print("Hooked onCreate/onDestroy.")
EOF

# 6. Rebuild APK
echo "==> Rebuilding APK..."
apktool b -o "$WORK_DIR/unsigned.apk" "$WORK_DIR/apk"

# 7. Inject compiled PulseOverlay DEX as the next classesN.dex
python3 - "$WORK_DIR/unsigned.apk" "$WORK_DIR/dex/classes.dex" <<'EOF'
import re, sys, zipfile
apk_path, dex_path = sys.argv[1], sys.argv[2]
with zipfile.ZipFile(apk_path, "a", compression=zipfile.ZIP_DEFLATED) as z:
    nums = [1]
    for name in z.namelist():
        m = re.fullmatch(r"classes(\d*)\.dex", name)
        if m:
            nums.append(int(m.group(1)) if m.group(1) else 1)
    next_name = f"classes{max(nums) + 1}.dex"
    z.write(dex_path, next_name)
    print(f"Injected {next_name}")
EOF

# 8. Align & Sign
echo "==> Aligning & signing..."
"$BUILD_TOOLS/zipalign" -p -f 4 "$WORK_DIR/unsigned.apk" "$WORK_DIR/aligned.apk"

KEYSTORE="$HOME/.android/debug.keystore"
if [ ! -f "$KEYSTORE" ]; then
  KEYSTORE="$WORK_DIR/debug.keystore"
  keytool -genkey -v -keystore "$KEYSTORE" -storepass android \
    -alias androiddebugkey -keypass android -keyalg RSA -keysize 2048 \
    -validity 10000 -dname "CN=Android Debug,O=Android,C=US"
fi

"$BUILD_TOOLS/apksigner" sign \
  --ks "$KEYSTORE" \
  --ks-pass pass:android \
  --key-pass pass:android \
  --out "$OUTPUT_APK" \
  "$WORK_DIR/aligned.apk"

echo "==> Done! Output: $OUTPUT_APK"
