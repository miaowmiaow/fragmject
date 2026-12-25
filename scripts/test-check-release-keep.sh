#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
TMP_DIR=$(mktemp -d)
trap 'rm -rf -- "$TMP_DIR"' EXIT

export DEXDUMP="$TMP_DIR/dexdump"
printf '%s\n' '#!/usr/bin/env bash' '[[ "$1" == -n ]] || exit 2' 'cat "$2"' > "$DEXDUMP"
chmod +x "$DEXDUMP"

BARCODE=com.google.mlkit.vision.barcode.internal.BarcodeRegistrar
ROOM=com.miaowmiaow.core.database.AppDatabase_Impl
BRIDGE=com.miaowmiaow.security.SecurityNative
REGISTRARS=( "$BARCODE" com.google.mlkit.vision.common.internal.VisionCommonRegistrar com.google.mlkit.common.internal.CommonComponentRegistrar )

# 和真实 R8 产物一样：JNI 桥有类映射，但未改名的 native 方法没有成员行。
{
    for cls in "${REGISTRARS[@]}" "$ROOM" "$BRIDGE"; do
        printf '%s -> %s:\n' "$cls" "$cls"
    done
} > "$TMP_DIR/mapping.txt"

emit_class() {
    printf "  Class descriptor  : 'L%s;'\n" "${1//.//}"
}

emit_method() {
    printf "    #0              : (in L%s;)\n      name          : '%s'\n      type          : '%s'\n      access        : %s\n" \
        "${cls//.//}" "$1" "$2" "$3"
}

{
    for cls in "${REGISTRARS[@]}"; do
        emit_class "$cls"
        printf '  Virtual methods   -\n'
        emit_method getComponents '()Ljava/util/List;' '0x0011 (PUBLIC FINAL)'
    done
    emit_class "$ROOM"
    printf "Opened 'classes2.dex'\n"
    cls="$BRIDGE"
    emit_class "$cls"
    printf '  Virtual methods   -\n'
    for name in installAntiPtrace readTracerPid countAnonymousExecSegments findFridaInMaps findRootInMaps \
        findFridaThreads findFridaFiles findRootFiles verifyLibcTextCrc hardenProcess countPltHooks verifyApkSignature; do
        emit_method "$name" '()I' '0x0101 (PUBLIC NATIVE)'
    done
    emit_method verifySelfSoTextCrc '(Ljava/lang/String;)I' '0x0101 (PUBLIC NATIVE)'
    emit_method verifySelfSoDataCrc '(Ljava/lang/String;)I' '0x0101 (PUBLIC NATIVE)'
    emit_method hasExpectedSignaturePin '()Z' '0x0101 (PUBLIC NATIVE)'
    emit_method killSelf '()V' '0x0101 (PUBLIC NATIVE)'
} > "$TMP_DIR/valid.apk"

bash "$SCRIPT_DIR/check-release-keep.sh" "$TMP_DIR/mapping.txt" "$TMP_DIR/valid.apk"

assert_rejected() {
    local mapping="$1" apk="$2" expected="$3" output
    if output=$(bash "$SCRIPT_DIR/check-release-keep.sh" "$mapping" "$apk" 2>&1); then
        printf '预期拒绝 %s / %s，实际通过\n' "${mapping##*/}" "${apk##*/}" >&2
        return 1
    fi
    if [[ "$output" != *"$expected"* ]]; then
        printf '预期错误：%s\n实际输出：%s\n' "$expected" "$output" >&2
        return 1
    fi
}

MAPPING="$TMP_DIR/mapping.txt"
VALID="$TMP_DIR/valid.apk"
awk '/name.*readTracerPid/ {next} {print}' "$VALID" > "$TMP_DIR/missing.apk"
assert_rejected "$MAPPING" "$TMP_DIR/missing.apk" '缺少符合要求的方法：com.miaowmiaow.security.SecurityNative.readTracerPid()I'

sed 's/getComponents/fakegetComponents/' "$VALID" > "$TMP_DIR/renamed.apk"
assert_rejected "$MAPPING" "$TMP_DIR/renamed.apk" 'BarcodeRegistrar.getComponents()Ljava/util/List;'

awk '/name.*readTracerPid/{wrong=1} wrong && /type/{sub(/\(\)I/,"(I)I"); wrong=0} {print}' "$VALID" > "$TMP_DIR/overload.apk"
assert_rejected "$MAPPING" "$TMP_DIR/overload.apk" 'SecurityNative.readTracerPid()I'

sed 's/(PUBLIC NATIVE)/(PUBLIC)/' "$VALID" > "$TMP_DIR/not-native.apk"
assert_rejected "$MAPPING" "$TMP_DIR/not-native.apk" 'SecurityNative.readTracerPid()I（NATIVE）'

sed '/Class descriptor.*AppDatabase_Impl/d' "$VALID" > "$TMP_DIR/missing-room.apk"
assert_rejected "$MAPPING" "$TMP_DIR/missing-room.apk" 'APK DEX 缺少类：com.miaowmiaow.core.database.AppDatabase_Impl'

awk -v cls="$ROOM" '$1==cls {print cls " -> obfuscated.Database:"; next} {print}' "$MAPPING" > "$TMP_DIR/renamed-mapping.txt"
assert_rejected "$TMP_DIR/renamed-mapping.txt" "$VALID" '类在 R8 mapping 中被重命名：com.miaowmiaow.core.database.AppDatabase_Impl'

printf 'PASS: release APK 符号校验正反例\n'
