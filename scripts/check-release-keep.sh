#!/usr/bin/env bash
# 用法：bash scripts/check-release-keep.sh [mapping.txt] [app-release.apk]
set -euo pipefail

MAPPING="${1:-app/build/outputs/mapping/release/mapping.txt}"
APK="${2:-app/build/outputs/apk/release/app-release.apk}"
for file in "$MAPPING" "$APK"; do
    if [[ ! -s "$file" ]]; then
        echo "FAIL: 制品不存在或为空：$file（先执行 ./gradlew :app:assembleRelease）" >&2
        exit 1
    fi
done

find_dexdump() {
    if [[ -n "${DEXDUMP:-}" ]]; then
        command -v "$DEXDUMP"
        return
    fi
    local sdk="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}}" tool
    while IFS= read -r tool; do
        if [[ -x "$tool" ]]; then
            printf '%s\n' "$tool"
            return
        fi
    done < <(printf '%s\n' "$sdk"/build-tools/*/dexdump | sort -Vr)
    command -v dexdump
}

if ! dexdump=$(find_dexdump); then
    echo 'FAIL: 未找到 dexdump；请安装 Android SDK Build-Tools 并设置 ANDROID_HOME 或 DEXDUMP' >&2
    exit 1
fi

SYMBOLS=$(cat <<'EOF'
com.google.mlkit.vision.barcode.internal.BarcodeRegistrar|getComponents|()Ljava/util/List;|PUBLIC
com.google.mlkit.vision.common.internal.VisionCommonRegistrar|getComponents|()Ljava/util/List;|PUBLIC
com.google.mlkit.common.internal.CommonComponentRegistrar|getComponents|()Ljava/util/List;|PUBLIC
com.miaowmiaow.core.database.AppDatabase_Impl
com.miaowmiaow.security.SecurityNative|installAntiPtrace|()I|NATIVE
com.miaowmiaow.security.SecurityNative|readTracerPid|()I|NATIVE
com.miaowmiaow.security.SecurityNative|countAnonymousExecSegments|()I|NATIVE
com.miaowmiaow.security.SecurityNative|findFridaInMaps|()I|NATIVE
com.miaowmiaow.security.SecurityNative|findRootInMaps|()I|NATIVE
com.miaowmiaow.security.SecurityNative|findFridaThreads|()I|NATIVE
com.miaowmiaow.security.SecurityNative|findFridaFiles|()I|NATIVE
com.miaowmiaow.security.SecurityNative|findRootFiles|()I|NATIVE
com.miaowmiaow.security.SecurityNative|verifyLibcTextCrc|()I|NATIVE
com.miaowmiaow.security.SecurityNative|verifySelfSoTextCrc|(Ljava/lang/String;)I|NATIVE
com.miaowmiaow.security.SecurityNative|verifySelfSoDataCrc|(Ljava/lang/String;)I|NATIVE
com.miaowmiaow.security.SecurityNative|killSelf|()V|NATIVE
com.miaowmiaow.security.SecurityNative|hardenProcess|()I|NATIVE
com.miaowmiaow.security.SecurityNative|countPltHooks|()I|NATIVE
com.miaowmiaow.security.SecurityNative|verifyApkSignature|()I|NATIVE
com.miaowmiaow.security.SecurityNative|hasExpectedSignaturePin|()Z|NATIVE
EOF
)

export SYMBOLS
# R8 mapping 不是完整符号表；缺失条目不能当作裁剪证据。已记录的类重命名仍直接拦截。
awk '
    BEGIN {
        n = split(ENVIRON["SYMBOLS"], specs, "\n")
        for (i = 1; i <= n; i++) {
            split(specs[i], spec, "[|]")
            expected[spec[1]] = 1
        }
    }
    $2 == "->" && $1 in expected && $3 != $1 ":" {
        print "FAIL: 类在 R8 mapping 中被重命名：" $1 " -> " $3
        failed = 1
    }
    END { exit failed }
' "$MAPPING"

# 以 APK 中实际声明的 owning class、方法名、DEX 签名及访问标记为准。
"$dexdump" -n "$APK" | awk '
    BEGIN {
        quote = sprintf("%c", 39)
        n = split(ENVIRON["SYMBOLS"], specs, "\n")
        for (i = 1; i <= n; i++) {
            split(specs[i], spec, "[|]")
            classes[spec[1]] = 1
            if (spec[2] != "") flags[spec[1], spec[2], spec[3]] = spec[4]
        }
    }
    function quoted_value(line, parts) {
        split(line, parts, quote)
        return parts[2]
    }
    /^[[:space:]]+Class descriptor[[:space:]]*:/ {
        cls = quoted_value($0)
        cls = substr(cls, 2, length(cls) - 2)
        gsub(/\//, ".", cls)
        if (cls in classes) seen_class[cls] = 1
        in_methods = 0
        next
    }
    !(cls in classes) { next }
    /^[[:space:]]+(Direct|Virtual) methods[[:space:]]*-/ { in_methods = 1; next }
    /^[[:space:]]+(Static|Instance) fields[[:space:]]*-/ { in_methods = 0; next }
    in_methods && /^[[:space:]]+#[0-9]+[[:space:]]*:/ { name = ""; signature = ""; next }
    in_methods && /^[[:space:]]+name[[:space:]]*:/ { name = quoted_value($0); next }
    in_methods && /^[[:space:]]+type[[:space:]]*:/ { signature = quoted_value($0); next }
    in_methods && /^[[:space:]]+access[[:space:]]*:/ {
        key = cls SUBSEP name SUBSEP signature
        if (key in flags && $0 ~ ("[( ]" flags[key] "[ )]")) seen_method[key] = 1
    }
    END {
        for (cls in classes) {
            if (cls in seen_class) continue
            print "FAIL: APK DEX 缺少类：" cls
            failed = 1
        }
        for (i = 1; i <= n; i++) {
            split(specs[i], spec, "[|]")
            if (spec[2] == "" || !(spec[1] in seen_class) || (spec[1], spec[2], spec[3]) in seen_method) continue
            print "FAIL: APK DEX 缺少符合要求的方法：" spec[1] "." spec[2] spec[3] "（" spec[4] "）"
            failed = 1
        }
        exit failed
    }
'
echo 'PASS: APK DEX 中关键类和方法的名称、签名及标记符合要求'
