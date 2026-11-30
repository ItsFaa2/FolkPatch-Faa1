#include <jni.h>
#include <fcntl.h>
#include <unistd.h>
#include <stdlib.h>
#include <string.h>
#include <signal.h>
#include <errno.h>
#include <termios.h>
#include <sys/ioctl.h>
#include <sys/wait.h>
#include <vector>
#include <string>

static void set_nonblock_cloexec(int fd) {
    int flags = fcntl(fd, F_GETFD, 0);
    if (flags >= 0) fcntl(fd, F_SETFD, flags | FD_CLOEXEC);
}

extern "C" JNIEXPORT jintArray JNICALL
Java_me_bmax_apatch_util_NativePtyBridge_createSubprocess(
        JNIEnv *env,
        jobject /* thiz */,
        jstring jCmd,
        jobjectArray jArgs,
        jobjectArray jEnvVars,
        jstring jCwd,
        jint rows,
        jint cols) {

    const char *cmd = env->GetStringUTFChars(jCmd, nullptr);
    const char *cwd = jCwd ? env->GetStringUTFChars(jCwd, nullptr) : nullptr;

    jsize argc = jArgs ? env->GetArrayLength(jArgs) : 0;
    std::vector<std::string> argStrings;
    std::vector<char *> argv;
    for (jsize i = 0; i < argc; ++i) {
        auto jArg = (jstring) env->GetObjectArrayElement(jArgs, i);
        const char *s = env->GetStringUTFChars(jArg, nullptr);
        argStrings.emplace_back(s);
        env->ReleaseStringUTFChars(jArg, s);
        env->DeleteLocalRef(jArg);
    }
    for (auto &s : argStrings) {
        argv.push_back(const_cast<char *>(s.c_str()));
    }
    argv.push_back(nullptr);

    jsize envc = jEnvVars ? env->GetArrayLength(jEnvVars) : 0;
    std::vector<std::string> envStrings;
    for (jsize i = 0; i < envc; ++i) {
        auto jEnv = (jstring) env->GetObjectArrayElement(jEnvVars, i);
        const char *s = env->GetStringUTFChars(jEnv, nullptr);
        envStrings.emplace_back(s);
        env->ReleaseStringUTFChars(jEnv, s);
        env->DeleteLocalRef(jEnv);
    }

    int ptm = open("/dev/ptmx", O_RDWR | O_NOCTTY);
    if (ptm < 0) {
        env->ReleaseStringUTFChars(jCmd, cmd);
        if (cwd) env->ReleaseStringUTFChars(jCwd, cwd);
        return nullptr;
    }
    set_nonblock_cloexec(ptm);

    if (grantpt(ptm) != 0 || unlockpt(ptm) != 0) {
        close(ptm);
        env->ReleaseStringUTFChars(jCmd, cmd);
        if (cwd) env->ReleaseStringUTFChars(jCwd, cwd);
        return nullptr;
    }

    char ptsName[64];
    if (ptsname_r(ptm, ptsName, sizeof(ptsName)) != 0) {
        close(ptm);
        env->ReleaseStringUTFChars(jCmd, cmd);
        if (cwd) env->ReleaseStringUTFChars(jCwd, cwd);
        return nullptr;
    }

    struct winsize ws{};
    ws.ws_row = static_cast<unsigned short>(rows > 0 ? rows : 24);
    ws.ws_col = static_cast<unsigned short>(cols > 0 ? cols : 80);
    ioctl(ptm, TIOCSWINSZ, &ws);

    pid_t pid = fork();
    if (pid < 0) {
        close(ptm);
        env->ReleaseStringUTFChars(jCmd, cmd);
        if (cwd) env->ReleaseStringUTFChars(jCwd, cwd);
        return nullptr;
    }

    if (pid == 0) {
        close(ptm);
        setsid();

        int pts = open(ptsName, O_RDWR);
        if (pts < 0) _exit(127);

        ioctl(pts, TIOCSCTTY, 0);

        struct termios tios{};
        if (tcgetattr(pts, &tios) == 0) {
            tios.c_iflag |= ICRNL | IUTF8;
            tios.c_oflag |= OPOST | ONLCR;
            tios.c_lflag |= ICANON | ECHO | ECHOE | ECHOK | ISIG | IEXTEN;
            tios.c_cc[VERASE] = 0x7f;
            tcsetattr(pts, TCSANOW, &tios);
        }

        dup2(pts, STDIN_FILENO);
        dup2(pts, STDOUT_FILENO);
        dup2(pts, STDERR_FILENO);
        if (pts > STDERR_FILENO) close(pts);

        for (int sig = 1; sig < NSIG; ++sig) {
            signal(sig, SIG_DFL);
        }

        for (const auto &kv : envStrings) {
            putenv(const_cast<char *>(kv.c_str()));
        }

        if (cwd && cwd[0] != '\0') {
            chdir(cwd);
        }

        execvp(cmd, argv.data());
        _exit(127);
    }

    env->ReleaseStringUTFChars(jCmd, cmd);
    if (cwd) env->ReleaseStringUTFChars(jCwd, cwd);

    jintArray res = env->NewIntArray(2);
    jint pair[2] = { ptm, static_cast<jint>(pid) };
    env->SetIntArrayRegion(res, 0, 2, pair);
    return res;
}

extern "C" JNIEXPORT void JNICALL
Java_me_bmax_apatch_util_NativePtyBridge_setPtyWindowSize(
        JNIEnv *, jobject, jint fd, jint rows, jint cols) {
    if (fd < 0) return;
    struct winsize ws{};
    ws.ws_row = static_cast<unsigned short>(rows > 0 ? rows : 24);
    ws.ws_col = static_cast<unsigned short>(cols > 0 ? cols : 80);
    ioctl(fd, TIOCSWINSZ, &ws);
}

extern "C" JNIEXPORT jint JNICALL
Java_me_bmax_apatch_util_NativePtyBridge_waitFor(
        JNIEnv *, jobject, jint pid) {
    if (pid <= 0) return -1;
    int status = 0;
    if (waitpid(pid, &status, 0) < 0) return -1;
    if (WIFEXITED(status)) return WEXITSTATUS(status);
    if (WIFSIGNALED(status)) return 128 + WTERMSIG(status);
    return -1;
}

extern "C" JNIEXPORT void JNICALL
Java_me_bmax_apatch_util_NativePtyBridge_hangupProcessGroup(
        JNIEnv *, jobject, jint pid) {
    if (pid > 0) {
        kill(-pid, SIGHUP);
        kill(pid, SIGHUP);
    }
}

extern "C" JNIEXPORT void JNICALL
Java_me_bmax_apatch_util_NativePtyBridge_closeFd(
        JNIEnv *, jobject, jint fd) {
    if (fd >= 0) close(fd);
}
