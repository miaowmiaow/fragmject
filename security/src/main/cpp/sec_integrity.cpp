// 完整性校验：so 段 CRC、libc 代码段 CRC（自 security.cpp 拆出，逻辑不变）。

#include "sec_common.h"
#include "sec_elf.h"
#include "sec_jni.h"

namespace {


/**
 * 比对「磁盘 vs 内存」指定 section 的 CRC32。
 *
 * 从 `jniVerifySelfSoTextCrc` 抽出来，让 `.text` 与 `.rodata` 共用同一套逻辑：
 * - `.text`：发现 inline hook / 代码 patch；
 * - `.rodata`：发现常量表（特征串、白名单）被改写。
 *
 * @return 0=一致；1=不一致；-1=无法校验（文件/段缺失、自身基址拿不到）。
 */
int verifySectionCrc(const std::string &soPath, const std::string &sectionName, bool checkExecPerms) {
    // 用本文件内的 crc32Update 反查「自身 so」的加载基址。
    // 该函数在匿名 namespace 中（内部链接），但地址仍然有效，dladdr 能解析出所属 so。
    Dl_info info{};
    if (dladdr(reinterpret_cast<const void *>(&crc32Update), &info) == 0 ||
        info.dli_fbase == nullptr) {
        return -1;
    }

    ElfW(Shdr) section{};
    if (!getElfSection(&section, soPath.c_str(), sectionName.c_str()) ||
        section.sh_size == 0 || section.sh_addr == 0) {
        return -1;
    }

    FILE *fp = fopen(soPath.c_str(), "rb");
    if (fp == nullptr) {
        return -1;
    }
    // 先以防溢出的方式校验节数据落在文件范围内，再 fseek / 分配内存
    if (fseek(fp, 0, SEEK_END) != 0) {
        fclose(fp);
        return -1;
    }
    const long fileEnd = ftell(fp);
    if (fileEnd < 0 ||
        static_cast<std::uint64_t>(section.sh_offset) > static_cast<std::uint64_t>(fileEnd) ||
        static_cast<std::uint64_t>(section.sh_size) >
            static_cast<std::uint64_t>(fileEnd) - static_cast<std::uint64_t>(section.sh_offset)) {
        fclose(fp);
        return -1;
    }
    if (fseek(fp, static_cast<long>(section.sh_offset), SEEK_SET) != 0) {
        fclose(fp);
        return -1;
    }
    std::vector<std::uint8_t> fileBuf(section.sh_size);
    const std::size_t read = fread(fileBuf.data(), 1, fileBuf.size(), fp);
    fclose(fp);
    if (read != fileBuf.size()) {
        return -1;
    }

    const auto *memBase = reinterpret_cast<const std::uint8_t *>(info.dli_fbase) + section.sh_addr;

#ifdef SELF_RWX_PROBE
    // 仅测试构建（-PselfRwxProbe=true）：把 section 首页改成 RWX 且**不恢复**，
    // 用于验证「可写+可执行映射」这条检测分支（不修改任何字节，因此逐页 CRC 仍应通过）。
    static bool rwxProbeDone = false;
    if (!rwxProbeDone) {
        rwxProbeDone = true;
        const long ps = sysconf(_SC_PAGESIZE);
        if (ps > 0) {
            auto pageStart = reinterpret_cast<std::uintptr_t>(memBase) &
                             ~static_cast<std::uintptr_t>(ps - 1);
            if (mprotect(reinterpret_cast<void *>(pageStart),
                         static_cast<std::size_t>(ps),
                         PROT_READ | PROT_WRITE | PROT_EXEC) == 0) {
                SEC_LOGW("self rwx probe: %s first page set to rwx", sectionName.c_str());
            }
        }
    }
#endif

#ifdef SELF_TAMPER_PROBE
    // 仅测试构建（-PselfTamperProbe=true）：模拟一次 inline hook ——
    // 把 section 最后一页改成可写、翻转最后 1 字节、再恢复成可执行。
    // 用于验证「逐页 CRC 能定位到哪一页被改」，生产构建不包含这段代码。
    static bool probeDone = false;
    if (!probeDone) {
        probeDone = true;
        const long pageSize = sysconf(_SC_PAGESIZE);
        if (pageSize > 0) {
            auto pageStart = reinterpret_cast<std::uintptr_t>(memBase + section.sh_size - 1) &
                             ~static_cast<std::uintptr_t>(pageSize - 1);
            if (mprotect(reinterpret_cast<void *>(pageStart),
                         static_cast<std::size_t>(pageSize),
                         PROT_READ | PROT_WRITE | PROT_EXEC) == 0) {
                *const_cast<std::uint8_t *>(memBase + section.sh_size - 1) ^= 0xFF;
                mprotect(reinterpret_cast<void *>(pageStart),
                         static_cast<std::size_t>(pageSize),
                         PROT_READ | PROT_EXEC);
                SEC_LOGW("self tamper probe: flipped last byte of %s", sectionName.c_str());
            }
        }
    }
#endif

    const long pageSize = sysconf(_SC_PAGESIZE);
    const std::size_t step = pageSize > 0 ? static_cast<std::size_t>(pageSize) : 4096U;

    std::size_t offset = 0;
    std::size_t mismatched = 0;
    std::size_t firstMismatch = 0;
    bool hasFirst = false;
    while (offset < section.sh_size) {
        const std::size_t len = std::min(step, static_cast<std::size_t>(section.sh_size) - offset);
        const std::uint32_t fileCrc = crc32Update(0, fileBuf.data() + offset, len);
        const std::uint32_t memCrc = crc32Update(0, memBase + offset, len);
        if (fileCrc != memCrc) {
            ++mismatched;
            if (!hasFirst) {
                hasFirst = true;
                firstMismatch = offset;
            }
        }
        offset += len;
    }

    const std::size_t pages = (static_cast<std::size_t>(section.sh_size) + step - 1) / step;
    SEC_LOGD("self so %s pages=%zu mismatched=%zu first=0x%zx",
             sectionName.c_str(), pages, mismatched,
             hasFirst ? firstMismatch : static_cast<std::size_t>(0));

    if (mismatched > 0) {
        return 1;
    }

    if (checkExecPerms && isCodeRegionWritable(memBase)) {
        SEC_LOGW("self so %s has writable+executable mapping", sectionName.c_str());
        return 1;
    }
    return 0;
}


}  // namespace


/**
 * 校验 libc `.text`：磁盘文件内容与内存映射内容的 CRC32 必须一致。
 *
 * ============================ 检测原理 ============================
 * Frida 等工具的 inline hook 会在目标函数开头写入跳转指令（trampoline），
 * 这会 **修改内存中的代码页**，但磁盘上的 so 文件保持不变。于是：
 *   磁盘 .text 的 CRC  ≠  内存 .text 的 CRC
 * 一旦不一致，即可判定代码段被改写。
 *
 * ============================ 实现步骤 ============================
 * 1. 用 `dladdr(&fopen)` 反查 libc 的加载基址（dli_fbase）与路径（dli_fname）；
 * 2. 从磁盘 ELF 解析 `.text` 的 sh_offset（文件偏移）、sh_addr（虚拟地址）、sh_size；
 * 3. 读取磁盘 `.text` 内容；
 * 4. 计算内存地址 = dli_fbase + sh_addr，直接读取内存 `.text`；
 * 5. 两份内容分别做 CRC32，比较是否一致。
 *
 * ============================ 为什么选 libc ============================
 * libc 是 Frida 最常 hook 的目标（open/read/fopen 等），且每个进程都加载、
 * 路径稳定、改动它最容易暴露异常。相比之下 hook 壳自身 so 的范围更窄。
 *
 * ============================ 局限 ============================
 * - 只覆盖 libc；不校验壳自身、ART 或其它 so；
 * - 若 hook 不修改 .text（例如 PLT/GOT hook、Java 层 hook），本检测无效；
 * - CRC32 非密码学哈希，理论上可碰撞；实际对抗中更常见的是直接 patch 检测点；
 * - 直接读内存依赖 .text 可读（正常为 r-x）；若被改成不可读会触发 SIGSEGV，
 *   从「阻断」角度看结果等价，但不友好，故只作为兜底。
 *
 * @return 0=一致（通过）；1=不一致（疑似 inline hook）；-1=无法校验（跳过，不误杀）。
 */
jint jniVerifyLibcTextCrc(JNIEnv *, jobject) {
    // 用 libc 里的 fopen 反查所属模块，得到 libc 基址与路径。
    Dl_info info{};
    if (dladdr(reinterpret_cast<const void *>(&fopen), &info) == 0 || info.dli_fbase == nullptr) {
        return -1;
    }

    // dladdr 一般返回绝对路径；若为相对路径则回退到 maps 反查。
    const std::string libcName = lit::kLibcSo.str();
    std::string libcPath;
    if (info.dli_fname != nullptr) {
        if (info.dli_fname[0] == '/') {
            libcPath.assign(info.dli_fname);
        } else {
            libcPath = findSoPath(libcName);
        }
    }
    if (libcPath.empty()) {
        libcPath = findSoPath(libcName);
    }
    if (libcPath.empty()) {
        return -1;
    }

    // 从磁盘 ELF 取 .text 的 offset/addr/size。
    const std::string textName = lit::kTextSection.str();
    ElfW(Shdr) textSection{};
    if (!getElfSection(&textSection, libcPath.c_str(), textName.c_str()) ||
        textSection.sh_size == 0 || textSection.sh_addr == 0) {
        return -1;
    }

    // 读取磁盘上的 .text 内容。
    FILE *fp = fopen(libcPath.c_str(), "rb");
    if (fp == nullptr) {
        return -1;
    }
    if (fseek(fp, static_cast<long>(textSection.sh_offset), SEEK_SET) != 0) {
        fclose(fp);
        return -1;
    }

    std::vector<std::uint8_t> fileBuf(textSection.sh_size);
    const std::size_t read = fread(fileBuf.data(), 1, fileBuf.size(), fp);
    fclose(fp);
    if (read != fileBuf.size()) {
        return -1;
    }

    // libc 的 .text 为 r-x，直接读取是安全的；若被 hook 改写权限导致崩溃，本身也等价于阻断。
    const auto *memBase =
            reinterpret_cast<const std::uint8_t *>(info.dli_fbase) + textSection.sh_addr;
    const std::uint32_t fileCrc = crc32Update(0, fileBuf.data(), fileBuf.size());
    const std::uint32_t memCrc = crc32Update(0, memBase, textSection.sh_size);
    SEC_LOGD("libc .text crc file=%08x mem=%08x size=%zu",
             fileCrc, memCrc, static_cast<std::size_t>(textSection.sh_size));

    return fileCrc == memCrc ? 0 : 1;
}


/**
 * 校验「自身 so」的 .text：磁盘文件内容与内存映射内容的 CRC32 必须一致。
 *
 * ============================ 为什么要单独校验自身 so ============================
 * nativeVerifyLibcTextCrc 只能发现「libc 被 inline hook」；但攻击者也可能直接
 * 改写 libappsecurity.so 自身的 .text（例如把 detectReason 的关键分支
 * patch 成空操作），这类攻击不会碰 libc，libc CRC 检测不到。
 * 因此需要把「安全组件自身」也纳入完整性校验。
 *
 * ============================ 磁盘内容从哪来 ============================
 * so 打包在 APK 的 `lib/<abi>/libappsecurity.so` 中，native 无法直接
 * fopen APK 内的 zip 条目；因此由 Kotlin 侧：
 *   1. 用 ZipFile 从 APK 解压该条目到应用私有目录（带缓存）；
 *   2. 把解压后的文件路径传进来。
 * 本函数再用 getElfSection 从解压文件里取 .text，与内存 .text 比对。
 *
 * ============================ 为什么只比 .text ============================
 * 内存中的 so 不是完整文件的连续副本（.bss 不映射、段间有对齐填充、可能重定位），
 * 直接比整个文件不可行；而 .text 是位置无关代码，正常情况下内存内容与文件一致，
 * 是最适合做「磁盘 vs 内存」比对的段。
 *
 * ============================ 局限 ============================
 * - 只覆盖 .text；对 .data/.got 的改写无效（PLT/GOT hook 需另做校验）；
 * - 若 Kotlin 侧解压失败/缓存异常，返回 -1（上层跳过，不误杀）；
 * - 攻击者若同时 patch 本函数与其调用方，仍可绕过（用户态检测的共性局限）。
 *
 * @param selfSoPath Kotlin 侧从 APK 解压出的自身 so 文件路径。
 * @return 0=一致；1=不一致（疑似自身代码被改写）；-1=无法校验。
 */
jint jniVerifySelfSoTextCrc(JNIEnv *env, jobject, jstring selfSoPath) {
    if (selfSoPath == nullptr) {
        return -1;
    }
    const char *rawPath = env->GetStringUTFChars(selfSoPath, nullptr);
    if (rawPath == nullptr) {
        return -1;
    }
    const std::string soPath(rawPath);
    env->ReleaseStringUTFChars(selfSoPath, rawPath);
    if (soPath.empty()) {
        return -1;
    }
    return verifySectionCrc(soPath, lit::kTextSection.str(), true);
}


/**
 * 校验自身 so 的 `.rodata`（H3 新增）。
 *
 * 为什么补这一段：常量表（特征串、白名单、阈值）都在 .rodata 里，
 * 只校验 .text 的话，攻击者改常量表即可让检测「合法地」失效。
 *
 * @param selfSoPath Kotlin 侧从 APK 解压出的自身 so 文件路径。
 * @return 0=一致；1=不一致（常量表被改写）；-1=无法校验（跳过，不误杀）。
 */
jint jniVerifySelfSoDataCrc(JNIEnv *env, jobject, jstring selfSoPath) {
    if (selfSoPath == nullptr) {
        return -1;
    }
    const char *rawPath = env->GetStringUTFChars(selfSoPath, nullptr);
    if (rawPath == nullptr) {
        return -1;
    }
    const std::string soPath(rawPath);
    env->ReleaseStringUTFChars(selfSoPath, rawPath);
    if (soPath.empty()) {
        return -1;
    }
    return verifySectionCrc(soPath, lit::kRodataSection.str(), false);
}
