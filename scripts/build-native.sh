#!/usr/bin/env bash
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
WG_QUIC_DIR="${REPO_ROOT}/third_party/wg-quic"
BRIDGE_SRC="${REPO_ROOT}/native-bridge"
STAGED_DIR="${WG_QUIC_DIR}/cmd/wg-quic-android-jni"
JNILIBS_OUT="${REPO_ROOT}/app/src/main/jniLibs"
API_LEVEL="${API_LEVEL:-26}"
ABIS="${ABIS:-arm64-v8a armeabi-v7a x86_64}"

if ! command -v go >/dev/null 2>&1; then
  echo "Error: Go 1.25+ is required on PATH." >&2
  exit 1
fi

if [[ ! -f "${WG_QUIC_DIR}/go.mod" ]]; then
  echo "Error: third_party/wg-quic submodule missing. Run: git submodule update --init --recursive" >&2
  exit 1
fi

NDK_DIR="${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:-}}"
if [[ -z "${NDK_DIR}" ]]; then
  SDK_DIR="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
  if [[ -n "${SDK_DIR}" && -d "${SDK_DIR}/ndk" ]]; then
    NDK_DIR="$(ls -1d "${SDK_DIR}/ndk"/* | sort -V | tail -n 1)"
  fi
fi
if [[ -z "${NDK_DIR}" || ! -d "${NDK_DIR}" ]]; then
  echo "Error: Android NDK not found. Set ANDROID_NDK_HOME or install NDK via sdkmanager." >&2
  exit 1
fi

HOST_OS="$(uname -s)"
case "${HOST_OS}" in
  Linux)  HOST_TAG="linux-x86_64" ;;
  Darwin) HOST_TAG="darwin-x86_64" ;;
  *)      echo "Unsupported host OS: ${HOST_OS}" >&2; exit 1 ;;
esac

TOOLCHAIN_BIN="${NDK_DIR}/toolchains/llvm/prebuilt/${HOST_TAG}/bin"
if [[ ! -d "${TOOLCHAIN_BIN}" ]]; then
  echo "Error: NDK LLVM toolchain not found at ${TOOLCHAIN_BIN}" >&2
  exit 1
fi

cleanup() {
  rm -rf "${STAGED_DIR}"
}
trap cleanup EXIT

rm -rf "${STAGED_DIR}"
mkdir -p "${STAGED_DIR}"
cp "${BRIDGE_SRC}/android_bridge.go" "${BRIDGE_SRC}/jni_shim.c" "${BRIDGE_SRC}/jni_shim.h" "${STAGED_DIR}/"

UPSTREAM_VERSION="dev"
if [[ -f "${WG_QUIC_DIR}/VERSION" ]]; then
  UPSTREAM_VERSION="$(tr -d '[:space:]' < "${WG_QUIC_DIR}/VERSION")"
fi
BRIDGE_VERSION="wg-quic-android/${UPSTREAM_VERSION}-bridge"

echo "Using Go:      $(go version)"
echo "Using NDK:     ${NDK_DIR}"
echo "Core Version:  ${UPSTREAM_VERSION}"

cd "${WG_QUIC_DIR}"
for abi in ${ABIS}; do
  case "${abi}" in
    arm64-v8a)
      GOARCH=arm64
      GOARM=""
      CC="${TOOLCHAIN_BIN}/aarch64-linux-android${API_LEVEL}-clang"
      ;;
    armeabi-v7a)
      GOARCH=arm
      GOARM=7
      CC="${TOOLCHAIN_BIN}/armv7a-linux-androideabi${API_LEVEL}-clang"
      ;;
    x86_64)
      GOARCH=amd64
      GOARM=""
      CC="${TOOLCHAIN_BIN}/x86_64-linux-android${API_LEVEL}-clang"
      ;;
    *)
      echo "Unsupported ABI: ${abi}" >&2
      exit 1
      ;;
  esac

  OUT_DIR="${JNILIBS_OUT}/${abi}"
  mkdir -p "${OUT_DIR}"
  echo "Building libwgquic.so for ${abi} (GOARCH=${GOARCH})..."

  CGO_ENABLED=1 \
  GOOS=android \
  GOARCH="${GOARCH}" \
  GOARM="${GOARM}" \
  CC="${CC}" \
  CGO_LDFLAGS="-Wl,-z,max-page-size=16384" \
    go build -buildmode=c-shared -trimpath -ldflags="-s -w -X main.bridgeVersion=${BRIDGE_VERSION}" \
      -o "${OUT_DIR}/libwgquic.so" ./cmd/wg-quic-android-jni

  rm -f "${OUT_DIR}/libwgquic.h"
done

echo "Native build completed successfully."
