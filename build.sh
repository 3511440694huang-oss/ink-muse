#!/bin/bash
# 墨思 (ink-muse) 构建脚本 —— 在 DSH 手机版 Debian/glibc 运行时里跑（linux_bash / linux_session）。
#
# 关键约束（2026-12 实测）：
#   * x86_64 的 aapt2 必须放在 guest 内部路径（/root、/tmp）才会被 box64 转译执行；
#     放 /storage 会被 noexec 拒绝。这里用 /root/a2-882/aapt2。
#   * JDK 21 + Gradle 8.11.1 + AGP 8.8.2 + Kotlin 2.0.21，堆压到 1536m 以免被系统回收。
#   * Kotlin 编译走 in-process，少一个常驻进程（本机内存紧张）。
#   * 同一项目禁止并发 Gradle；多智能体协作时只由 lead 构建。
#
# 用法：bash build.sh [gradle 任务，默认 :app:assembleRelease]
#       bash build.sh :app:compileReleaseKotlin
#       bash build.sh :app:testDebugUnitTest
set -u
PROJ="$(cd "$(dirname "$0")" && pwd)"
LOG="${LOG:-/root/muse-build.log}"

export JAVA_HOME="${JAVA_HOME:-/usr/lib/jvm/java-21-openjdk-arm64}"
export ANDROID_HOME="${ANDROID_HOME:-/storage/emulated/0/WORK/02-工具链/android-sdk}"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export GRADLE_USER_HOME="${GRADLE_USER_HOME:-/storage/emulated/0/WORK/02-工具链/android-user-home}"
export TMPDIR="${TMPDIR:-/tmp}"
export GRADLE_OPTS="${GRADLE_OPTS:--Xmx1536m -Dfile.encoding=UTF-8}"
GRADLE_BIN="${GRADLE_BIN:-/storage/emulated/0/WORK/02-工具链/toolchain/gradle-8.11.1/bin/gradle}"

AAPT2="${AAPT2_OVERRIDE:-/root/a2-882/aapt2}"
if [ ! -x "$AAPT2" ]; then
  echo "找不到可执行的 aapt2：$AAPT2" >&2
  exit 1
fi

TASK="${1:-:app:assembleRelease}"
[ $# -gt 0 ] && shift
cd "$PROJ" || exit 1

bash "$GRADLE_BIN" "$TASK" \
  -Pandroid.aapt2FromMavenOverride="$AAPT2" \
  -Pkotlin.compiler.execution.strategy=in-process \
  -Dorg.gradle.jvmargs="-Xmx1536m -Dfile.encoding=UTF-8" \
  --no-daemon --console=plain "$@" 2>&1 | tee "$LOG"
RC=${PIPESTATUS[0]}
echo "== 退出码：$RC（日志：$LOG）"
exit "$RC"
