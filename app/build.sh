#!/bin/sh
# 原生版打包：aapt2 编译资源 → 链接 → javac → d8 → 签名
# 用法: ./build.sh [versionName] [versionCode]
set -e
VN="${1:-4.0}"
VC="${2:-40}"
BT=/opt/android-sdk/build-tools/34.0.0
PLAT=/opt/android-sdk/platforms/android-34/android.jar
# Signing passphrase is never stored in the repository: export KS_PASS before building.
: "${KS_PASS:?KS_PASS is not set - export KS_PASS=your-passphrase}"
cd "$(dirname "$0")"

sed -i "s/android:versionCode=\"[0-9]*\"/android:versionCode=\"$VC\"/; s/android:versionName=\"[0-9.]*\"/android:versionName=\"$VN\"/" AndroidManifest.xml

rm -rf out && mkdir -p out/compiled out/classes out/dex

$BT/aapt2 compile --dir res -o out/compiled/res.zip
$BT/aapt2 link -o out/base.apk -I $PLAT --manifest AndroidManifest.xml -R out/compiled/res.zip \
  --auto-add-overlay --min-sdk-version 26 --target-sdk-version 34

javac -encoding UTF-8 -source 8 -target 8 -bootclasspath $PLAT -d out/classes \
  $(find src -name '*.java')

$BT/d8 --lib $PLAT --min-api 26 --output out/dex $(find out/classes -name '*.class')

cp out/base.apk out/u.apk
python3 - <<'PY'
import zipfile
z = zipfile.ZipFile('out/u.apk', 'a', zipfile.ZIP_DEFLATED)
z.write('out/dex/classes.dex', 'classes.dex')
z.close()
PY

python3 - <<'PYASSET'
import zipfile, os
if os.path.isdir('assets'):
    z = zipfile.ZipFile('out/u.apk', 'a', zipfile.ZIP_DEFLATED)
    for root, dirs, files in os.walk('assets'):
        for f in files:
            fp = os.path.join(root, f)
            z.write(fp, 'assets/' + os.path.relpath(fp, 'assets'))
    z.close()
    print('assets injected')
PYASSET

$BT/zipalign -f -p 4 out/u.apk out/a.apk
KS_FILE="${KS_FILE:-release.keystore}"
KS_ALIAS="${KS_ALIAS:-release}"
$BT/apksigner sign --ks "$KS_FILE" --ks-pass env:KS_PASS --key-pass env:KS_PASS \
  --ks-key-alias "$KS_ALIAS" --out ../dotmatrix-native-$VN.apk out/a.apk

$BT/apksigner verify ../dotmatrix-native-$VN.apk >/dev/null
echo "OK ../dotmatrix-native-$VN.apk $(stat -c%s ../dotmatrix-native-$VN.apk) bytes v$VN ($VC)"
