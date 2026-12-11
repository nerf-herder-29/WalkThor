/*
 * WalkThor companion for The Legend of Zelda: Breath of the Wild (Switch, version 1.6.0).
 *
 * Step 1, "hello": once the game is running, this opens a connection to WalkThor on the same
 * device (127.0.0.1, port 47290) and says hello, then sends a heartbeat every second. It reads
 * nothing from the game and changes nothing in it. If WalkThor isn't listening, it quietly tries
 * again every few seconds.
 *
 * Built with exlaunch (https://github.com/shadowninja108/exlaunch); see companion/README.md.
 */
#include "lib.hpp"

/* The game's own network functions, looked up when the mod loads. Declared weak so that if the
 * game doesn't have one, it's simply null (and the mod does nothing) instead of failing to load. */
struct sockaddr;
namespace nn::socket {
    __attribute__((weak, visibility("default"))) Result Initialize(void* pool, u64 poolSize, u64 allocPoolSize, s32 concurrencyLimit);
    __attribute__((weak, visibility("default"))) s32 Socket(s32 domain, s32 type, s32 protocol);
    __attribute__((weak, visibility("default"))) s32 Connect(s32 fd, const sockaddr* addr, u32 addrLen);
    __attribute__((weak, visibility("default"))) s64 Send(s32 fd, const void* buf, u64 len, s32 flags);
    __attribute__((weak, visibility("default"))) s32 Close(s32 fd);
}

extern "C" void nnMain();

namespace {
    constexpr u16 kPort = 47290;

    /* The Switch's socket address layout (BSD style, with a length byte first). */
    struct SockAddrIn {
        u8 len;
        u8 family;
        u16 port;
        u32 addr;
        u8 zero[8];
    };

    alignas(0x1000) u8 g_socketPool[0x100000];
    alignas(0x1000) u8 g_stack[0x8000];
    nn::os::ThreadType g_thread;

    u16 Swap16(u16 v) { return static_cast<u16>((v << 8) | (v >> 8)); }

    s64 SendText(s32 fd, const char* text) {
        u64 n = 0;
        while (text[n] != 0) n++;
        return nn::socket::Send(fd, text, n, 0);
    }

    /* Writes "PING <n>\n" into buf. */
    void PingLine(char* buf, u64 n) {
        const char* head = "PING ";
        int i = 0;
        while (head[i]) { buf[i] = head[i]; i++; }
        char digits[24];
        int d = 0;
        do { digits[d++] = static_cast<char>('0' + n % 10); n /= 10; } while (n > 0);
        while (d > 0) buf[i++] = digits[--d];
        buf[i++] = '\n';
        buf[i] = 0;
    }

    void Run(void*) {
        /* Let the game get going first. */
        nn::os::SleepThread(nn::TimeSpan::FromSeconds(10));
        if (!nn::socket::Initialize || !nn::socket::Socket || !nn::socket::Connect || !nn::socket::Send || !nn::socket::Close) return;
        /* If the game already set up its network, this fails harmlessly and the rest still works. */
        nn::socket::Initialize(g_socketPool, sizeof(g_socketPool), 0x20000, 4);

        SockAddrIn to{};
        to.len = sizeof(SockAddrIn);
        to.family = 2;                 /* AF_INET */
        to.port = Swap16(kPort);
        to.addr = 0x0100007f;          /* 127.0.0.1, in network order */

        u64 beat = 0;
        while (true) {
            s32 fd = nn::socket::Socket(2, 1, 0); /* AF_INET, SOCK_STREAM */
            if (fd >= 0 && nn::socket::Connect(fd, reinterpret_cast<const sockaddr*>(&to), sizeof(to)) == 0) {
                if (SendText(fd, "HELLO botw 1.6.0 walkthor-companion 1\n") > 0) {
                    char line[48];
                    while (true) {
                        nn::os::SleepThread(nn::TimeSpan::FromSeconds(1));
                        PingLine(line, ++beat);
                        if (SendText(fd, line) <= 0) break;
                    }
                }
            }
            if (fd >= 0) nn::socket::Close(fd);
            nn::os::SleepThread(nn::TimeSpan::FromSeconds(3));
        }
    }
}

/* The game's main: our thread starts just before it, then the game carries on as normal. */
HOOK_DEFINE_TRAMPOLINE(MainHook) {
    static void Callback() {
        if (nn::os::CreateThread(&g_thread, Run, nullptr, g_stack, sizeof(g_stack), 16) == 0) {
            nn::os::StartThread(&g_thread);
        }
        Orig();
    }
};

extern "C" void exl_main(void* x0, void* x1) {
    exl::hook::Initialize();
    MainHook::InstallAtFuncPtr(nnMain);
}

extern "C" NORETURN void exl_exception_entry() {
    EXL_ABORT("Default exception handler called!");
}
