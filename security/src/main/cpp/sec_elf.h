#pragma once

#include "sec_common.h"

// ELF / maps 解析辅助（自 sec_integrity.cpp 拆出，受单文件 500 行守卫约束）。

/**
 * 从磁盘 ELF 中读取指定 section 的 header。
 *
 * 为什么手写 ELF 解析而不是调用 dl_iterate_phdr / 系统 API：
 * - 我们需要的是「磁盘文件里 .text 的偏移与大小」，用于和内存内容做逐字节比较；
 *   dl_iterate_phdr 只给运行时段信息，拿不到文件偏移；
 * - 自己解析 section table 只依赖 <elf.h>，不引入额外依赖，32/64 位通吃。
 *
 * 实现要点：
 * - 整个 ELF 读入内存后再解析，避免多次 seek；
 * - 所有偏移都做边界检查，防止损坏/恶意的 so 导致越界读崩溃；
 * - 只读 section header，不执行、不加载任何代码。
 *
 * @param out         输出参数：命中的 section header。
 * @param elfPath     磁盘上的 ELF 路径（如 /system/lib64/libc.so）。
 * @param sectionName 目标 section 名（如 ".text"）。
 * @return 找到并成功写入 [out] 时返回 true。
 */
bool getElfSection(ElfW(Shdr) *out, const char *elfPath, const char *sectionName);

/**
 * 在 /proc/self/maps 中按 basename 反查 so 的完整路径。
 *
 * 使用场景：`dladdr` 返回的 `dli_fname` 绝大多数情况下是绝对路径，
 * 但在少数环境（如某些加载器/虚拟化方案）下可能是相对路径或空串，
 * 此时需要从 maps 里找出该 so 的真实磁盘路径，才能打开文件做 CRC 比对。
 *
 * 实现：逐行取「最后一个空格之后」的内容作为路径，再比较 basename。
 * maps 行格式形如：
 *   7f...-7f... r-xp 00000000 fd:00 1234 /system/lib64/libc.so
 *
 * @return 找到时返回完整路径；否则返回空串（调用方据此跳过 CRC 校验，不误杀）。
 */
std::string findSoPath(const std::string &baseName);

/**
 * 代码段所在映射是否「可写 + 可执行」。
 *
 * 为什么按**地址**判断而不是按文件名匹配 /proc/self/maps：
 * Android 10+ 默认 `extractNativeLibs=false`，so 直接从 APK 内 mmap，
 * maps 里的路径是 `.../base.apk`，根本不含 `libappsecurity.so` —— 按文件名匹配会永远失败
 * （实测：rwx 探针把页改成 rwx，按文件名的版本一次都没检出）。
 *
 * 现在的做法：用本文件内函数地址反查它落在 maps 的哪个区间，再看该区间的权限。
 * 这样无论 so 是解压到磁盘还是从 APK mmap，都能正确判定。
 *
 * @param codeAddr 自身代码段的某个地址（内部链接函数即可）
 * @return true=该映射同时具备 w 与 x
 */
bool isCodeRegionWritable(const void *codeAddr);
