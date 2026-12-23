# 安全防护 native 层构建脚本。
#
# 只产出一个很小的 so（libappsecurity.so），职责是：
#   - 读取 /proc 做 TracerPid、匿名可执行段、Frida maps 特征检测；
#   - 计算 libc .text 的磁盘/内存 CRC32 并比对；
#   - 提供 native SIGKILL 入口。
#
# 版本说明：cmake_minimum_required 与 app/build.gradle.kts 中声明的
# externalNativeBuild.cmake.version 保持一致（本机安装的是 3.22.1）。

cmake_minimum_required(VERSION 3.22.1)

project(appsecurity LANGUAGES CXX)

# SHARED：JNI 需要以动态库形式被 System.loadLibrary 加载。
# 库名决定 Java 侧加载名：add_library(appsecurity ...) -> libappsecurity.so
# -> System.loadLibrary("appsecurity")
add_library(appsecurity SHARED
    security.cpp
    sec_integrity.cpp
    sec_elf.cpp
    sec_maps.cpp
    sec_scan.cpp
    sec_plt.cpp
    apk_signature.cpp
)

# 期望的 APK 签名证书 SHA-256（十六进制，逗号分隔多个，冒号与大小写不限）。
# 由 :security/build.gradle.kts 经 -DSEC_EXPECTED_SIG_SHA256=... 传入，编译进 so，不进入 dex。
# 为空时 native 签名校验返回「无法判定」，由 JVM 侧回退处理。
set(SEC_EXPECTED_SIG_SHA256 "" CACHE STRING "Expected APK signing cert SHA-256 list")

# 是否在 so 加载时自动启动签名守护。
#
# release 由 Gradle 显式传 ON，debug 显式传 OFF（见 security/build.gradle.kts）。
# 默认 ON：新增变体忘记配置时宁可多一层守护，也不要静默失去 native 侧保护。
option(SEC_AUTO_GUARD "Start the signature guard when the library is loaded" ON)
if(SEC_AUTO_GUARD)
    target_compile_definitions(appsecurity PRIVATE SEC_AUTO_GUARD=1)
endif()
file(WRITE "${CMAKE_CURRENT_BINARY_DIR}/expected_sig.h"
     "#pragma once\n#define SEC_EXPECTED_SIG_SHA256 \"${SEC_EXPECTED_SIG_SHA256}\"\n")
target_include_directories(appsecurity PRIVATE "${CMAKE_CURRENT_BINARY_DIR}")

# C++17 是硬性要求：security.cpp 里的 XorString 依赖类模板参数推导（CTAD），
# 即 `XorString("literal")` 能自动推导出 N。低于 C++17 会编译失败。
target_compile_features(appsecurity PRIVATE cxx_std_17)

# -O2：CRC32 与 maps 扫描在启动路径上执行，需要足够优化；
# -Wall：保留常用告警，便于尽早发现未使用变量/类型转换等问题；
# -fvisibility=hidden：动态注册后，jniXxx 实现函数不必出现在 .dynsym 里。
#   实测（2026-11-16，release so）：本库自身代码导出的符号只有 JNI_OnLoad（带 JNIEXPORT）。
#   .dynsym 中其余数百个导出符号是 C++ 运行时（_Z*、__cxa_*、std::*），来自 libc++ 静态链接，
#   不是本库的代码。若要收敛这部分，需单独评估 STL 链接方式，目前未处理。
# 拆分后每个翻译单元都包含公共混淆常量（sec_common.h），未被该单元用到的常量与内联函数属预期，
# 屏蔽对应告警以免淹没真正的问题。
target_compile_options(appsecurity PRIVATE -O2 -Wall -fvisibility=hidden
    -Wno-unused-const-variable -Wno-unused-function)


# log：__android_log_print 依赖 liblog。
# dl：dladdr 依赖 libdl（bionic 中单独成库）。
find_library(log-lib log)
target_link_libraries(appsecurity ${log-lib} dl)

# 测试用：编译进「自篡改探针」（模拟一次 inline hook），仅 -PselfTamperProbe=true 时开启。
# 生产构建不定义该宏，探针代码不进 so。
if(SELF_TAMPER_PROBE)
    target_compile_definitions(appsecurity PRIVATE SELF_TAMPER_PROBE)
endif()

# 测试用：把 .text 首页置为 RWX（不改内容），验证 rwx 映射检测分支
if(SELF_RWX_PROBE)
    target_compile_definitions(appsecurity PRIVATE SELF_RWX_PROBE)
endif()

# 测试用：改写一个 GOT 表项（模拟 GOT 劫持），验证 PLT 检测分支
if(SELF_GOT_PROBE)
    target_compile_definitions(appsecurity PRIVATE SELF_GOT_PROBE)
endif()
