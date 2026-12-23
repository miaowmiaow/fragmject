// ELF / maps 解析辅助（自 sec_integrity.cpp 拆出，逻辑不变）。

#include "sec_common.h"
#include "sec_elf.h"

bool getElfSection(ElfW(Shdr) *out, const char *elfPath, const char *sectionName) {
    FILE *fp = fopen(elfPath, "rb");
    if (fp == nullptr) {
        return false;
    }

    // 取文件大小，并把读指针复位到开头。
    if (fseek(fp, 0, SEEK_END) != 0) {
        fclose(fp);
        return false;
    }
    const long size = ftell(fp);
    if (size <= 0 || fseek(fp, 0, SEEK_SET) != 0) {
        fclose(fp);
        return false;
    }

    std::vector<std::uint8_t> data(static_cast<std::size_t>(size));
    const std::size_t read = fread(data.data(), 1, data.size(), fp);
    fclose(fp);
    // 读到的字节数必须与文件大小一致，且至少能容纳一个 ELF header。
    if (read != data.size() || data.size() < sizeof(ElfW(Ehdr))) {
        return false;
    }

    const auto *ehdr = reinterpret_cast<const ElfW(Ehdr) *>(data.data());
    // ELF magic 校验：拒绝非 ELF 文件，避免把任意文件当 so 解析。
    if (std::memcmp(ehdr->e_ident, ELFMAG, SELFMAG) != 0) {
        return false;
    }
    // section table 必须存在，且 string table 索引必须在合法范围内。
    if (ehdr->e_shoff == 0 || ehdr->e_shnum == 0 || ehdr->e_shstrndx >= ehdr->e_shnum) {
        return false;
    }
    // 节表条目大小必须与当前 ELF class 一致，否则后续按 Shdr 步进会错位/越界
    if (ehdr->e_shentsize != sizeof(ElfW(Shdr))) {
        return false;
    }
    // 以防溢出的方式校验节表范围：e_shoff + e_shnum * sizeof(Shdr) <= fileSize
    const std::uint64_t fileSize = data.size();
    const std::uint64_t shOff = ehdr->e_shoff;
    const std::uint64_t shNum = ehdr->e_shnum;
    const std::uint64_t shEntSize = ehdr->e_shentsize;
    if (shOff > fileSize || shNum > (fileSize - shOff) / shEntSize) {
        return false;
    }

    const auto *shdr = reinterpret_cast<const ElfW(Shdr) *>(data.data() + ehdr->e_shoff);
    // e_shstrndx 指向「存放 section 名字的字符串表」这一节的 header。
    const auto *shstr = shdr + ehdr->e_shstrndx;
    if (shstr->sh_offset > fileSize || shstr->sh_size > fileSize - shstr->sh_offset) {
        return false;
    }

    const char *shstrData = reinterpret_cast<const char *>(data.data() + shstr->sh_offset);
    const auto shstrSize = static_cast<std::size_t>(shstr->sh_size);
    const std::size_t wantedLen = std::strlen(sectionName);
    // 遍历 section table，按名字精确匹配（有界比较，避免 sh_name 越界读）。
    for (int i = 0; i < ehdr->e_shnum; ++i) {
        const std::uint64_t nameOffset = shdr[i].sh_name;
        if (nameOffset >= shstrSize) {
            continue;
        }
        const char *name = shstrData + nameOffset;
        const std::size_t maxLen = shstrSize - static_cast<std::size_t>(nameOffset);
        if (maxLen > wantedLen && std::strncmp(name, sectionName, wantedLen) == 0 &&
            name[wantedLen] == '\0') {
            *out = shdr[i];
            return true;
        }
        // 名字长度恰等于目标长度时也允许（无尾随字符场景）
        if (maxLen == wantedLen && std::strncmp(name, sectionName, wantedLen) == 0) {
            *out = shdr[i];
            return true;
        }
    }
    return false;
}

std::string findSoPath(const std::string &baseName) {
    FILE *fp = fopen(lit::kProcSelfMaps.str().c_str(), "r");
    if (fp == nullptr) {
        return {};
    }

    char line[512];
    std::string result;
    while (fgets(line, sizeof(line), fp) != nullptr) {
        // 路径是每行最后一个空格之后的部分；没有空格说明这行没有路径（匿名段）。
        char *lastSpace = std::strrchr(line, ' ');
        if (lastSpace == nullptr) {
            continue;
        }

        std::string path(lastSpace + 1);
        // 去掉行尾的 \n / \r。
        while (!path.empty() && (path.back() == '\n' || path.back() == '\r')) {
            path.pop_back();
        }
        if (path.empty()) {
            continue;
        }

        // 比较 basename，避免把 /apex/.../libc.so 与 /system/.../libc.so 混淆。
        const std::size_t slash = path.find_last_of('/');
        const std::string base = (slash == std::string::npos) ? path : path.substr(slash + 1);
        if (base == baseName) {
            result = path;
            break;
        }
    }
    fclose(fp);
    return result;
}

bool isCodeRegionWritable(const void *codeAddr) {
    const auto addr = reinterpret_cast<std::uintptr_t>(codeAddr);
    FILE *fp = fopen(lit::kProcSelfMaps.str().c_str(), "r");
    if (fp == nullptr) {
        return false;
    }
    char line[1024];
    bool writable = false;
    while (fgets(line, sizeof(line), fp) != nullptr) {
        // 手工拆 "start-end perms"：maps 格式固定，避免 sscanf 无法报告整数转换错误。
        const char *cursor = line;
        char *numEnd = nullptr;
        const unsigned long start = std::strtoul(cursor, &numEnd, 16);
        if (numEnd == cursor || *numEnd != '-') {
            continue;
        }
        cursor = numEnd + 1;
        const unsigned long end = std::strtoul(cursor, &numEnd, 16);
        if (numEnd == cursor) {
            continue;
        }
        cursor = numEnd;
        while (*cursor == ' ' || *cursor == '\t') {
            ++cursor;
        }
        char perms[8] = {0};
        std::size_t permLen = 0;
        while (permLen < sizeof(perms) - 1 && *cursor != '\0' && *cursor != ' ' &&
               *cursor != '\t' && *cursor != '\n') {
            perms[permLen++] = *cursor++;
        }
        if (permLen == 0) {
            continue;
        }
        if (addr < start || addr >= end) {
            continue;
        }
        // perms[1] == 'w' 且 perms[2] == 'x'：可写可执行，正常 ELF 不会出现
        writable = (perms[1] == 'w' && perms[2] == 'x');
        break;
    }
    fclose(fp);
    return writable;
}
